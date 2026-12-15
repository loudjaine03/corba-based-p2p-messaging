package com.directtalk.network;

import com.directtalk.config.PeerConfig;
import com.directtalk.core.PeerNode;
import com.directtalk.core.PeerState;
import com.directtalk.core.PeerState.Presence;
import com.directtalk.crypto.E2eCrypto;
import com.directtalk.util.Json;
import com.directtalk.util.Threads;
import com.directtalk.util.Validator;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.net.StandardSocketOptions;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import org.bson.Document;

/**
 * LAN peer discovery with UDP multicast.
 *
 * Two threads:
 *   - "discovery-tx" (scheduled): every few seconds sends a HELLO packet
 *     to the multicast group containing our peerId, username, public key
 *     and CORBA IOR.
 *   - "discovery-rx": blocks on the socket and processes packets from
 *     other peers (validated, then added to the PeerRegistry).
 *
 * Loopback is enabled so several peers on the SAME computer also see each
 * other. On shutdown a BYE packet is sent.
 *
 * Discovery is only a hint: the peer's identity is verified later by the
 * CORBA handshake and by end-to-end encryption.
 */
public final class DiscoveryService {

    private static final Logger LOG = Logger.getLogger(DiscoveryService.class.getName());
    private static final int MAX_PACKET = 8192;

    private final PeerNode node;
    private final PeerConfig cfg;
    private MulticastSocket socket;
    private InetSocketAddress group;
    private NetworkInterface iface;
    private ScheduledExecutorService tx;
    private Thread rx;
    private volatile boolean running;

    public DiscoveryService(PeerNode node) {
        this.node = node;
        this.cfg = node.config();
    }

    public void start() throws Exception {
        InetAddress groupAddr = InetAddress.getByName(cfg.multicastGroup);
        group = new InetSocketAddress(groupAddr, cfg.multicastPort);

        socket = new MulticastSocket(null);
        socket.setReuseAddress(true); // several peers on one machine share the port
        socket.bind(new InetSocketAddress(cfg.multicastPort));
        socket.setTimeToLive(2);
        // Loopback ON: peers running on the same computer receive each other's packets.
        socket.setOption(StandardSocketOptions.IP_MULTICAST_LOOP, true);

        iface = chooseInterface();
        if (iface != null) socket.setNetworkInterface(iface);
        socket.joinGroup(group, iface); // null = default multicast interface
        running = true;
        LOG.info("Discovery on " + cfg.multicastGroup + ":" + cfg.multicastPort
            + (iface != null ? " via " + iface.getName() : ""));

        rx = Threads.named("discovery-rx", true).newThread(this::receiveLoop);
        rx.start();
        tx = Executors.newSingleThreadScheduledExecutor(Threads.named("discovery-tx", true));
        tx.scheduleAtFixedRate(() -> {
            announce("hello");
            expireSilentPeers();
        }, 0, cfg.discoveryIntervalMs, TimeUnit.MILLISECONDS);
    }

    private NetworkInterface chooseInterface() throws SocketException {
        if (cfg.multicastInterface != null) {
            NetworkInterface ni = NetworkInterface.getByName(cfg.multicastInterface);
            if (ni == null) throw new SocketException("No network interface named " + cfg.multicastInterface);
            return ni;
        }
        try {
            InetAddress host = InetAddress.getByName(cfg.host);
            if (!host.isLoopbackAddress()) return NetworkInterface.getByInetAddress(host);
        } catch (Exception ignored) {
            // let the OS choose
        }
        return null;
    }

    private void announce(String kind) {
        try {
            Document d = new Document("app", "directtalk").append("v", 1).append("t", kind)
                .append("peerId", node.identity().peerId)
                .append("username", node.identity().username)
                .append("publicKey", node.identity().publicKeyB64)
                .append("ior", node.selfIor())
                .append("ts", System.currentTimeMillis());
            byte[] data = Json.write(d).getBytes(StandardCharsets.UTF_8);
            socket.send(new DatagramPacket(data, data.length, group));
        } catch (Exception e) {
            if (running) LOG.warning("Discovery announce failed: " + e.getMessage());
        }
    }

    private void receiveLoop() {
        byte[] buf = new byte[MAX_PACKET];
        while (running) {
            try {
                DatagramPacket p = new DatagramPacket(buf, buf.length);
                socket.receive(p);
                handle(new String(p.getData(), p.getOffset(), p.getLength(), StandardCharsets.UTF_8));
            } catch (Exception e) {
                if (running) LOG.fine("Ignored discovery packet: " + e.getMessage());
            }
        }
    }

    /** Validates one packet. Anything malformed is silently dropped. */
    private void handle(String json) {
        Document d = Json.parse(json);
        if (!"directtalk".equals(d.getString("app"))) return;
        String peerId = Validator.peerId(d.getString("peerId"));
        if (peerId.equals(node.identity().peerId)) return; // our own packet (loopback)
        String username = Validator.username(d.getString("username"));
        String publicKey = d.getString("publicKey");
        if (!E2eCrypto.peerIdFor(publicKey).equals(peerId)) return; // forged id
        String kind = d.getString("t");

        if ("bye".equals(kind)) {
            node.registry().get(peerId).ifPresent(p -> node.registry().setPresence(p, Presence.OFFLINE));
            return;
        }
        String ior = Validator.ior(d.getString("ior"));
        PeerState p = node.registry().upsert(peerId, username, publicKey, ior);
        p.lastAnnounced = System.currentTimeMillis();
        if (p.presence != Presence.ONLINE) node.registry().markOnline(p);
    }

    /** A peer that stops announcing (crash, Wi-Fi lost) is marked offline. */
    private void expireSilentPeers() {
        long limit = System.currentTimeMillis() - 4L * cfg.discoveryIntervalMs;
        for (PeerState p : node.registry().all()) {
            if (p.presence == Presence.ONLINE && p.lastAnnounced > 0 && p.lastAnnounced < limit
                    && p.lastSeen < limit) {
                node.registry().setPresence(p, Presence.OFFLINE);
            }
        }
    }

    public void stop() {
        if (!running) return;
        announce("bye");
        running = false;
        Threads.shutdown(tx, 500);
        try {
            socket.leaveGroup(group, iface);
        } catch (Exception ignored) {
            // closing anyway
        }
        socket.close();
    }
}
