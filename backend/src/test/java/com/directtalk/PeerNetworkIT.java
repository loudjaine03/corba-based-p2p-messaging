package com.directtalk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import DirectTalkIDL.NotAuthorized;
import DirectTalkIDL.PeerService;
import DirectTalkIDL.WireMessage;
import com.directtalk.config.PeerConfig;
import com.directtalk.core.PeerNode;
import com.directtalk.core.PeerState;
import com.directtalk.storage.InMemoryStore;
import com.directtalk.storage.Models.Status;
import com.directtalk.storage.Models.StoredMessage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.bson.Document;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Starts three real peers in one JVM, each with its own ORB, store and key store, and checks discovery, CORBA messaging, concurrency, encryption at rest, and store-and-forward after a restart.
 */
class PeerNetworkIT {

    private final int mcastPort = 40000 + (int) (Math.random() * 20000);
    private final List<PeerNode> nodes = new ArrayList<>();
    private Path root;

    @BeforeEach
    void setUp() throws Exception {
        root = Files.createTempDirectory("directtalk-it");
    }

    @AfterEach
    void tearDown() {
        for (PeerNode n : nodes) n.shutdown();
    }

    private PeerConfig cfg(String name) {
        PeerConfig c = PeerConfig.fromArgs(new String[] {"--name", name, "--host", "127.0.0.1",
            "--storage", "memory", "--data-dir", root.resolve(name).toString(),
            "--multicast-port", String.valueOf(mcastPort), "--ui-port", "0"});
        c.argonMemoryKiB = 1024;
        c.argonIterations = 1;
        c.discoveryIntervalMs = 300;
        c.heartbeatIntervalMs = 700;
        c.rpcTimeoutMs = 3000;
        return c;
    }

    private PeerNode start(String name, InMemoryStore store, boolean register) throws Exception {
        PeerNode n = new PeerNode(cfg(name), store);
        if (register) n.register(name, "password123".toCharArray());
        else n.login(name, "password123".toCharArray());
        nodes.add(n);
        return n;
    }

    private static void await(String what, BooleanSupplier cond) throws InterruptedException {
        long end = System.currentTimeMillis() + 20_000;
        while (System.currentTimeMillis() < end) {
            if (cond.getAsBoolean()) return;
            Thread.sleep(50);
        }
        throw new AssertionError("Timed out waiting for: " + what);
    }

    private static boolean sees(PeerNode a, PeerNode b) {
        return a.registry().get(b.identity().peerId)
            .map(p -> p.presence == PeerState.Presence.ONLINE).orElse(false);
    }

    @Test
    void discoveryMessagingConcurrencyAndOfflineDelivery() throws Exception {
        InMemoryStore loudjaineStore = new InMemoryStore();
        InMemoryStore user1Store = new InMemoryStore();
        PeerNode loudjaine = start("loudjaine", loudjaineStore, true);
        PeerNode user1 = start("user1", user1Store, true);
        PeerNode user2 = start("user2", new InMemoryStore(), true);
        PeerNode[] all = {loudjaine, user1, user2};

        // 1. Discovery: everyone sees everyone (UDP multicast)
        await("discovery", () -> sees(loudjaine, user1) && sees(loudjaine, user2) && sees(user1, loudjaine)
            && sees(user1, user2) && sees(user2, loudjaine) && sees(user2, user1));

        // 2. Concurrency: every peer sends 20 messages to each other peer, all at once
        int perPair = 20;
        ExecutorService ex = Executors.newFixedThreadPool(6);
        CountDownLatch go = new CountDownLatch(1);
        for (PeerNode from : all) {
            for (PeerNode to : all) {
                if (from == to) continue;
                ex.execute(() -> {
                    try {
                        go.await();
                        for (int i = 0; i < perPair; i++) {
                            from.messaging().send(to.identity().peerId, from.identity().username + "->"
                                + to.identity().username + " #" + i);
                        }
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                });
            }
        }
        go.countDown();
        ex.shutdown();
        assertTrue(ex.awaitTermination(30, TimeUnit.SECONDS));

        for (PeerNode me : all) {
            for (PeerNode other : all) {
                if (me == other) continue;
                await(me.identity().username + " has all messages with " + other.identity().username,
                    () -> me.messaging().history(other.identity().peerId, 500).size() == 2 * perPair);
                List<Document> h = me.messaging().history(other.identity().peerId, 500);
                // Received messages from 'other' arrive in the order they were sent (per-peer lanes)
                int expected = 0;
                for (Document d : h) {
                    if (d.getString("direction").equals("IN")) {
                        assertEquals(other.identity().username + "->" + me.identity().username + " #" + expected,
                            d.getString("text"));
                        expected++;
                    }
                }
                assertEquals(perPair, expected);
            }
        }
        await("all outgoing delivered", () -> {
            for (PeerNode me : all) {
                for (PeerNode other : all) {
                    if (me != other && !me.store().pendingFor(other.identity().peerId).isEmpty()) return false;
                }
            }
            return true;
        });

        // 3. Encryption at rest: the store never contains the plaintext
        for (StoredMessage m : loudjaineStore.history(user1.identity().peerId, 500)) {
            assertTrue(!m.ciphertext.contains("loudjaine->user1"));
        }

        // 4. Tampering with stored ciphertext is detected
        StoredMessage victim = loudjaineStore.history(user1.identity().peerId, 1).get(0);
        byte[] ct = java.util.Base64.getDecoder().decode(victim.ciphertext);
        ct[0] ^= 1;
        victim.ciphertext = java.util.Base64.getEncoder().encodeToString(ct);
        List<Document> h = loudjaine.messaging().history(user1.identity().peerId, 1);
        assertEquals("[unreadable: integrity check failed]", h.get(0).getString("text"));

        // 5. Store-and-forward: User 1 goes offline, Loudjaine sends, User 1 comes back
        String user1Id = user1.identity().peerId;
        user1.shutdown();
        nodes.remove(user1);
        await("loudjaine sees user1 offline", () -> !sees(loudjaine, user1));
        Document queued = loudjaine.messaging().send(user1Id, "Are you there, User 1?");
        Thread.sleep(500);
        assertEquals(1, loudjaine.store().pendingFor(user1Id).size(), "message is queued while User 1 is offline");

        PeerNode user1Again = start("user1", user1Store, false); // same keys + same database = same identity
        assertEquals(user1Id, user1Again.identity().peerId);
        await("queued message delivered after reconnection",
            () -> loudjaine.store().pendingFor(user1Id).isEmpty());
        List<Document> user1History = user1Again.messaging().history(loudjaine.identity().peerId, 500);
        assertEquals("Are you there, User 1?", user1History.get(user1History.size() - 1).getString("text"));
        assertEquals(queued.getString("messageId"), user1History.get(user1History.size() - 1).getString("messageId"));
    }

    @Test
    void unknownSenderIsRejected() throws Exception {
        PeerNode loudjaine = start("loudjaine", new InMemoryStore(), true);
        PeerService stub = loudjaine.orb().resolve(loudjaine.selfIor());
        WireMessage forged = new WireMessage(UUID.randomUUID().toString(), "0123456789abcdef0123456789abcdef",
            loudjaine.identity().peerId, System.currentTimeMillis(), "AAAAAAAAAAAAAAAA", "AAAAAAAAAAAAAAAAAAAAAAAA");
        assertThrows(NotAuthorized.class, () -> stub.sendMessage(forged));
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        InMemoryStore store = new InMemoryStore();
        PeerNode loudjaine = start("loudjaine", store, true);
        loudjaine.shutdown();
        nodes.remove(loudjaine);
        PeerNode again = new PeerNode(cfg("loudjaine"), store);
        assertThrows(SecurityException.class, () -> again.login("loudjaine", "wrongpass1".toCharArray()));
        assertEquals(false, again.isUnlocked());
        assertTrue(store.account().isPresent());
        assertEquals(Status.values().length, 4);
    }
}
