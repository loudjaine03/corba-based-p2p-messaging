package com.directtalk.api;

import com.directtalk.core.PeerNode;
import com.directtalk.util.Json;
import com.directtalk.util.Threads;
import com.directtalk.util.Validator;
import com.directtalk.util.Validator.ValidationException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bson.Document;
import org.java_websocket.WebSocket;
import org.java_websocket.drafts.Draft;
import org.java_websocket.exceptions.InvalidDataException;
import org.java_websocket.framing.CloseFrame;
import org.java_websocket.handshake.ServerHandshakeBuilder;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;

/**
 * Local API between the browser UI and this peer service.
 *
 * Security (access control to the local peer):
 *   - listens on 127.0.0.1 only: other computers cannot connect;
 *   - checks the Origin header so a random web site open in the browser
 *     cannot talk to the peer (cross-site WebSocket hijacking);
 *   - every connection must authenticate with the user's password before
 *     any other command is accepted;
 *   - message size and command rate are limited, all input is validated.
 *
 * Protocol: JSON objects with a "type" field, and an optional "id" echoed in
 * the reply so the UI can match requests and responses.
 */
public final class WsApiServer extends WebSocketServer {

    private static final Logger LOG = Logger.getLogger(WsApiServer.class.getName());
    private static final int MAX_FRAME_CHARS = 64 * 1024;
    private static final int MAX_COMMANDS_PER_10S = 100;

    private final PeerNode node;
    private final Set<String> allowedOrigins;
    private final Map<WebSocket, Session> sessions = new ConcurrentHashMap<>();
    /** Commands can be slow (Argon2id, remote calls), so they run off the WebSocket thread. */
    private final ExecutorService workers = Executors.newFixedThreadPool(4, Threads.named("ws-cmd", true));
    private final Consumer<Document> broadcaster = this::broadcastToAuthenticated;

    private static final class Session {
        volatile boolean authenticated;
        long windowStart = System.currentTimeMillis();
        int commands;
    }

    public WsApiServer(PeerNode node, int port, Set<String> allowedOrigins) {
        super(new InetSocketAddress("127.0.0.1", port));
        this.node = node;
        this.allowedOrigins = allowedOrigins;
        setReuseAddr(true);
        node.events().subscribe(broadcaster);
    }

    @Override
    public void onStart() {
        LOG.info("WebSocket API listening on ws://127.0.0.1:" + getPort());
    }

    /** Refuses the HTTP upgrade itself when the page's Origin is not our own UI. */
    @Override
    public ServerHandshakeBuilder onWebsocketHandshakeReceivedAsServer(WebSocket conn, Draft draft,
            ClientHandshake request) throws InvalidDataException {
        String origin = request.getFieldValue("Origin");
        if (origin != null && !origin.isEmpty() && !allowedOrigins.contains(origin)) {
            LOG.warning("Rejected WebSocket from origin " + origin);
            throw new InvalidDataException(CloseFrame.POLICY_VALIDATION, "origin not allowed");
        }
        return super.onWebsocketHandshakeReceivedAsServer(conn, draft, request);
    }

    @Override
    public void onOpen(WebSocket conn, ClientHandshake hs) {
        sessions.put(conn, new Session());
        send(conn, new Document("type", "hello").append("status", node.statusDto()));
    }

    @Override
    public void onClose(WebSocket conn, int code, String reason, boolean remote) {
        sessions.remove(conn);
    }

    @Override
    public void onError(WebSocket conn, Exception ex) {
        LOG.log(Level.FINE, "WebSocket error", ex);
    }

    @Override
    public void onMessage(WebSocket conn, String raw) {
        Session s = sessions.get(conn);
        if (s == null) return;
        if (raw.length() > MAX_FRAME_CHARS) {
            conn.close(1009, "message too big");
            return;
        }
        if (!rateOk(s)) {
            send(conn, error(null, "Too many requests"));
            return;
        }
        workers.execute(() -> handle(conn, s, raw));
    }

    private boolean rateOk(Session s) {
        synchronized (s) {
            long now = System.currentTimeMillis();
            if (now - s.windowStart > 10_000) {
                s.windowStart = now;
                s.commands = 0;
            }
            return ++s.commands <= MAX_COMMANDS_PER_10S;
        }
    }

    private void handle(WebSocket conn, Session s, String raw) {
        Object id = null;
        try {
            Document req = Json.parse(raw);
            id = req.get("id");
            String type = Json.str(req, "type");
            if (type == null) throw new ValidationException("missing type");

            // ---- commands allowed before authentication
            switch (type) {
                case "status":
                    reply(conn, id, new Document("type", "status").append("status", node.statusDto()));
                    return;
                case "register": {
                    Document self = node.register(Json.str(req, "username"), password(req));
                    s.authenticated = true;
                    reply(conn, id, authOk(self));
                    return;
                }
                case "login": {
                    Document self = node.login(Json.str(req, "username"), password(req));
                    s.authenticated = true;
                    reply(conn, id, authOk(self));
                    return;
                }
                default:
                    break;
            }
            if (!s.authenticated) throw new SecurityException("Please log in first");

            // ---- authenticated commands
            switch (type) {
                case "peers":
                    reply(conn, id, new Document("type", "peers").append("peers", node.registry().dtoList()));
                    break;
                case "send": {
                    Document msg = node.messaging().send(Json.str(req, "peerId"), Json.str(req, "text"));
                    reply(conn, id, new Document("type", "sent").append("message", msg));
                    break;
                }
                case "history": {
                    String peerId = Json.str(req, "peerId");
                    int limit = Validator.limit(req.get("limit"), 100, 500);
                    List<Document> msgs = node.messaging().history(peerId, limit);
                    reply(conn, id, new Document("type", "history").append("peerId", peerId).append("messages", msgs));
                    break;
                }
                case "connectIor": {
                    Document peer = node.connectByIor(Json.str(req, "ior"));
                    reply(conn, id, new Document("type", "connected").append("peer", peer));
                    break;
                }
                case "self":
                    reply(conn, id, new Document("type", "self").append("self", node.selfDto()));
                    break;
                case "logout":
                    s.authenticated = false;
                    reply(conn, id, new Document("type", "loggedOut"));
                    break;
                default:
                    throw new ValidationException("Unknown command " + type);
            }
        } catch (ValidationException | SecurityException e) {
            reply(conn, id, error(id, e.getMessage()));
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Command failed", e);
            reply(conn, id, error(id, "Operation failed: " + e.getClass().getSimpleName()
                + (e.getMessage() != null ? " - " + e.getMessage() : "")));
        }
    }

    private Document authOk(Document self) {
        return new Document("type", "auth").append("ok", true).append("self", self)
            .append("peers", node.registry().dtoList());
    }

    private static char[] password(Document req) {
        String p = Json.str(req, "password");
        if (p == null) throw new ValidationException("missing password");
        return p.toCharArray();
    }

    private static Document error(Object id, String msg) {
        return new Document("type", "error").append("message", msg);
    }

    private void reply(WebSocket conn, Object id, Document d) {
        if (id != null) d.append("id", id);
        send(conn, d);
    }

    private void send(WebSocket conn, Document d) {
        if (conn.isOpen()) {
            try {
                conn.send(Json.write(d));
            } catch (RuntimeException ignored) {
                // connection closed meanwhile
            }
        }
    }

    private void broadcastToAuthenticated(Document event) {
        String json = Json.write(event);
        for (Map.Entry<WebSocket, Session> e : sessions.entrySet()) {
            if (e.getValue().authenticated && e.getKey().isOpen()) {
                try {
                    e.getKey().send(json);
                } catch (RuntimeException ignored) {
                    // closed meanwhile
                }
            }
        }
    }

    public void shutdown() {
        node.events().unsubscribe(broadcaster);
        Threads.shutdown(workers, 1000);
        try {
            stop(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
