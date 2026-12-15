package com.directtalk.core;

import DirectTalkIDL.InvalidMessage;
import DirectTalkIDL.NotAuthorized;
import DirectTalkIDL.PeerInfo;
import DirectTalkIDL.PeerService;
import DirectTalkIDL.WireMessage;
import com.directtalk.core.PeerState.Presence;
import com.directtalk.crypto.Aead;
import com.directtalk.crypto.E2eCrypto;
import com.directtalk.crypto.Identity;
import com.directtalk.storage.Models.Contact;
import com.directtalk.storage.Models.Direction;
import com.directtalk.storage.Models.Status;
import com.directtalk.storage.Models.StoredMessage;
import com.directtalk.storage.Store;
import com.directtalk.util.Threads;
import com.directtalk.util.Threads.SerialExecutor;
import com.directtalk.util.Validator;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;
import javax.crypto.SecretKey;
import org.bson.Document;

/**
 * Sending and receiving messages.
 *
 * SENDING (store-and-forward):
 *   1. The text is encrypted twice:
 *        - end-to-end, with the conversation key shared with the recipient (for the wire)
 *        - at rest, with our own data key (for MongoDB)
 *   2. The message is saved as PENDING, then a delivery task is queued on the
 *      recipient's "lane" (a SerialExecutor -> per-peer ordering).
 *   3. The lane worker calls the remote sendMessage() over CORBA with a timeout.
 *      Success -> DELIVERED. Failure -> stays PENDING and is retried with
 *      exponential back-off, and immediately when the peer comes back online.
 *
 * RECEIVING:
 *   Runs on the ORB's request thread: validate -> authorize -> decrypt ->
 *   re-encrypt for storage -> save (duplicates ignored) -> notify the UI
 *   asynchronously -> return the acknowledgement.
 */
public final class MessagingService {

    private static final Logger LOG = Logger.getLogger(MessagingService.class.getName());
    private static final int RECEIVE_BURST = 30;
    private static final long RECEIVE_WINDOW_MS = 10_000;

    private final PeerNode node;
    /** Workers that perform deliveries (shared by all lanes). */
    private final ExecutorService senderPool = Executors.newFixedThreadPool(4, Threads.named("sender", true));
    /** Threads that execute remote CORBA calls, so the caller can apply a timeout. */
    private final ExecutorService rpcPool = Executors.newCachedThreadPool(Threads.named("rpc", true));
    private final ScheduledExecutorService retryTimer =
        Executors.newSingleThreadScheduledExecutor(Threads.named("retry", true));

    private final ConcurrentHashMap<String, SerialExecutor> lanes = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicBoolean> flushQueued = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Integer> backoffStep = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, RateWindow> receiveRates = new ConcurrentHashMap<>();
    /** Last timestamp given to an outgoing message (see nextTimestamp). */
    private final AtomicLong lastTimestamp = new AtomicLong();

    public MessagingService(PeerNode node) {
        this.node = node;
    }

    // ------------------------------------------------------------------ sending

    /** Called by the UI. Returns the stored message as shown to the user. */
    public Document send(String peerId, String text) throws GeneralSecurityException {
        Validator.peerId(peerId);
        Validator.text(text);
        Identity me = node.identity();
        PeerState peer = node.registry().get(peerId)
            .orElseThrow(() -> new Validator.ValidationException("Unknown peer"));
        if (peer.publicKey == null) throw new Validator.ValidationException("Peer has no public key yet");

        String messageId = UUID.randomUUID().toString();
        long ts = nextTimestamp();
        byte[] plain = text.getBytes(StandardCharsets.UTF_8);

        // 1a. end-to-end encryption for the wire
        SecretKey conv = me.conversationKey(peerId, peer.publicKey);
        Aead.Sealed wire = Aead.encrypt(conv, plain, E2eCrypto.wireAad(messageId, me.peerId, peerId, ts));

        // 1b. encryption at rest for MongoDB
        StoredMessage m = new StoredMessage();
        m.messageId = messageId;
        m.peerId = peerId;
        m.senderId = me.peerId;
        m.recipientId = peerId;
        m.timestamp = ts;
        m.direction = Direction.OUT;
        m.status = Status.PENDING;
        sealAtRest(m, plain, me);
        m.wireNonce = b64(wire.nonce);
        m.wireCiphertext = b64(wire.ciphertextWithTag());

        // 2. persist, show, deliver
        node.store().insertMessage(m);
        Document dto = toDto(m, text);
        node.events().publish(new Document("type", "message").append("message", dto));
        flush(peerId);
        return dto;
    }

    /**
     * Strictly increasing timestamps for our outgoing messages, even when
     * several are created in the same millisecond by different threads.
     * Sorting by timestamp therefore always preserves our sending order.
     */
    private long nextTimestamp() {
        return lastTimestamp.updateAndGet(prev -> Math.max(prev + 1, System.currentTimeMillis()));
    }

    /** Queues one delivery pass for this peer (at most one queued at a time). */
    public void flush(String peerId) {
        AtomicBoolean queued = flushQueued.computeIfAbsent(peerId, k -> new AtomicBoolean());
        if (!queued.compareAndSet(false, true)) return;
        lane(peerId).execute(() -> {
            queued.set(false);
            deliverPending(peerId);
        });
    }

    private SerialExecutor lane(String peerId) {
        return lanes.computeIfAbsent(peerId, k -> new SerialExecutor(senderPool));
    }

    /** Runs on the peer's lane: delivers pending messages in order. */
    private void deliverPending(String peerId) {
        PeerState peer = node.registry().get(peerId).orElse(null);
        if (peer == null) return;
        List<StoredMessage> pending = node.store().pendingFor(peerId);
        if (pending.isEmpty()) return;
        String myId = node.identity().peerId;
        for (StoredMessage m : pending) {
            if (m.wireCiphertext == null) continue;
            WireMessage w = new WireMessage(m.messageId, myId, peerId, m.timestamp, m.wireNonce, m.wireCiphertext);
            try {
                PeerService stub = connect(peer);
                boolean ok = call(() -> stub.sendMessage(w));
                if (!ok) throw new IllegalStateException("not acknowledged");
                node.store().updateStatus(m.messageId, Status.DELIVERED, m.attempts + 1);
                node.registry().markOnline(peer);
                backoffStep.remove(peerId);
                node.events().publish(new Document("type", "status")
                    .append("messageId", m.messageId).append("peerId", peerId).append("status", "DELIVERED"));
                LOG.info("Delivered " + shortId(m.messageId) + " to " + peer.username);
            } catch (InvalidMessage | NotAuthorized e) {
                // The peer rejected it permanently: do not retry forever.
                String reason = e instanceof InvalidMessage ? ((InvalidMessage) e).reason : ((NotAuthorized) e).reason;
                LOG.warning("Peer " + peer.username + " rejected " + shortId(m.messageId) + ": " + reason);
                peer.resetConnection();
                node.store().updateStatus(m.messageId, Status.FAILED, m.attempts + 1);
                node.events().publish(new Document("type", "status")
                    .append("messageId", m.messageId).append("peerId", peerId).append("status", "FAILED")
                    .append("reason", reason));
            } catch (Exception e) {
                LOG.info("Peer " + peer.username + " unreachable (" + e.getClass().getSimpleName()
                    + "), message stays queued");
                node.store().updateStatus(m.messageId, Status.PENDING, m.attempts + 1);
                node.registry().setPresence(peer, Presence.OFFLINE);
                scheduleRetry(peerId);
                return; // keep order: stop at the first failure
            }
        }
    }

    private void scheduleRetry(String peerId) {
        int step = backoffStep.merge(peerId, 1, Integer::sum);
        long delay = Math.min(60_000L, 1000L << Math.min(step, 6)); // 2s, 4s, ... max 60s
        try {
            retryTimer.schedule(() -> flush(peerId), delay, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            // shutting down
        }
    }

    /**
     * Returns a ready stub for the peer, performing the CORBA handshake the
     * first time. Uses the peer's connectLock so two threads never handshake
     * twice, without blocking short registry updates during the remote call.
     */
    public PeerService connect(PeerState peer) throws Exception {
        synchronized (peer.connectLock) {
            if (peer.stub != null && peer.handshaken) return peer.stub;
            if (peer.ior == null) throw new IllegalStateException("no object reference for " + peer.username);
            PeerService stub = node.orb().resolve(peer.ior);
            PeerInfo theirs = call(() -> stub.handshake(node.selfInfo()));
            if (!theirs.peerId.equals(peer.peerId) || !theirs.publicKey.equals(peer.publicKey)) {
                throw new SecurityException("handshake answered by a different peer");
            }
            peer.stub = stub;
            peer.handshaken = true;
            node.rememberContact(peer);
            return stub;
        }
    }

    /** Executes a remote call with a timeout so a hung peer cannot block us. */
    public <T> T call(Callable<T> c) throws Exception {
        Future<T> f = rpcPool.submit(c);
        try {
            return f.get(node.config().rpcTimeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            f.cancel(true);
            throw e;
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            throw e;
        }
    }

    // ---------------------------------------------------------------- receiving

    /** Called by the CORBA servant on an ORB thread. */
    public boolean receive(WireMessage w) throws InvalidMessage, NotAuthorized {
        Identity me = node.identity();
        if (me == null) throw new NotAuthorized("peer is locked");

        // --- input validation
        Validator.messageId(w.messageId);
        Validator.peerId(w.senderId);
        Validator.peerId(w.recipientId);
        Validator.timestamp(w.timestamp);
        byte[] nonce = Validator.base64(w.nonce, Aead.NONCE_BYTES, Aead.NONCE_BYTES, "nonce");
        byte[] ct = Validator.base64(w.ciphertext, Aead.TAG_BYTES + 1,
            Validator.MAX_TEXT_CHARS * 4 + Aead.TAG_BYTES, "ciphertext");

        // --- access control
        if (!w.recipientId.equals(me.peerId)) throw new NotAuthorized("wrong recipient");
        Contact sender = node.store().contact(w.senderId).orElse(null);
        if (sender == null) throw new NotAuthorized("unknown sender, handshake first");
        if (sender.blocked) throw new NotAuthorized("blocked");
        if (!allowReceive(w.senderId)) throw new NotAuthorized("rate limit exceeded");

        // --- end-to-end decryption (also authenticates the sender)
        byte[] plain;
        try {
            SecretKey conv = me.conversationKey(w.senderId, sender.publicKey);
            plain = Aead.decrypt(conv, nonce, ct, E2eCrypto.wireAad(w.messageId, w.senderId, w.recipientId, w.timestamp));
        } catch (GeneralSecurityException e) {
            throw new InvalidMessage("decryption/authentication failed");
        }
        String text = new String(plain, StandardCharsets.UTF_8);
        Validator.text(text);

        // --- store encrypted at rest; duplicates (re-sent after a lost ack) are ignored
        StoredMessage m = new StoredMessage();
        m.messageId = w.messageId;
        m.peerId = w.senderId;
        m.senderId = w.senderId;
        m.recipientId = me.peerId;
        m.timestamp = w.timestamp;
        m.direction = Direction.IN;
        m.status = Status.RECEIVED;
        sealAtRest(m, plain, me);
        boolean isNew = node.store().insertMessage(m);

        node.registry().get(w.senderId).ifPresent(p -> node.registry().markOnline(p));
        if (isNew) {
            LOG.info("Received " + shortId(m.messageId) + " from " + sender.username);
            node.events().publish(new Document("type", "message").append("message", toDto(m, text)));
        }
        return true; // acknowledgement
    }

    /** Simple per-sender rate limiting (sliding window). */
    private boolean allowReceive(String senderId) {
        RateWindow rw = receiveRates.computeIfAbsent(senderId, k -> new RateWindow());
        synchronized (rw) {
            long now = System.currentTimeMillis();
            if (now - rw.start > RECEIVE_WINDOW_MS) {
                rw.start = now;
                rw.count = 0;
            }
            return ++rw.count <= RECEIVE_BURST;
        }
    }

    private static final class RateWindow {
        long start;
        int count;
    }

    // ------------------------------------------------------------------ history

    public List<Document> history(String peerId, int limit) {
        Validator.peerId(peerId);
        Identity me = node.identity();
        List<Document> out = new ArrayList<>();
        for (StoredMessage m : node.store().history(peerId, limit)) {
            String text;
            try {
                text = openAtRest(m, me);
            } catch (GeneralSecurityException | IllegalArgumentException e) {
                text = "[unreadable: integrity check failed]";
            }
            out.add(toDto(m, text));
        }
        return out;
    }

    // ------------------------------------------------------------ at-rest crypto

    /** AAD binds the ciphertext to its record: swapping ciphertexts between records is detected. */
    private static byte[] restAad(StoredMessage m) {
        return ("rest|" + m.messageId + "|" + m.peerId + "|" + m.senderId + "|" + m.timestamp)
            .getBytes(StandardCharsets.US_ASCII);
    }

    private static void sealAtRest(StoredMessage m, byte[] plain, Identity me) {
        Aead.Sealed s = Aead.encrypt(me.dataKey(), plain, restAad(m));
        m.nonce = b64(s.nonce);
        m.ciphertext = b64(s.ciphertext);
        m.tag = b64(s.tag);
    }

    private static String openAtRest(StoredMessage m, Identity me) throws GeneralSecurityException {
        Base64.Decoder d = Base64.getDecoder();
        byte[] plain = Aead.decrypt(me.dataKey(), d.decode(m.nonce), d.decode(m.ciphertext), d.decode(m.tag), restAad(m));
        return new String(plain, StandardCharsets.UTF_8);
    }

    private static Document toDto(StoredMessage m, String text) {
        return new Document("messageId", m.messageId)
            .append("peerId", m.peerId)
            .append("senderId", m.senderId)
            .append("direction", m.direction.name())
            .append("timestamp", m.timestamp)
            .append("status", m.status.name())
            .append("text", text);
    }

    private static String b64(byte[] b) {
        return Base64.getEncoder().encodeToString(b);
    }

    private static String shortId(String id) {
        return id.substring(0, 8);
    }

    public void shutdown() {
        Threads.shutdown(retryTimer, 500);
        Threads.shutdown(senderPool, 2000);
        Threads.shutdown(rpcPool, 1000);
    }
}
