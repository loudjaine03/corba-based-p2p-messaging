package com.directtalk.network;

import com.directtalk.core.PeerNode;
import com.directtalk.core.PeerState;
import com.directtalk.core.PeerState.Presence;
import com.directtalk.util.Threads;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * Periodically pings known peers over CORBA (in parallel) to keep their
 * online/offline status accurate. When a peer comes back online, its
 * queued messages are flushed automatically (see PeerRegistry.onCameOnline).
 */
public final class HeartbeatService {

    private static final Logger LOG = Logger.getLogger(HeartbeatService.class.getName());

    private final PeerNode node;
    private final ScheduledExecutorService timer =
        Executors.newSingleThreadScheduledExecutor(Threads.named("heartbeat", true));
    private final ExecutorService pingers = Executors.newFixedThreadPool(4, Threads.named("ping", true));

    public HeartbeatService(PeerNode node) {
        this.node = node;
    }

    public void start() {
        int every = node.config().heartbeatIntervalMs;
        timer.scheduleWithFixedDelay(this::round, every, every, TimeUnit.MILLISECONDS);
    }

    private void round() {
        for (PeerState p : node.registry().all()) {
            if (p.ior == null) continue;
            pingers.execute(() -> ping(p));
        }
    }

    private void ping(PeerState p) {
        try {
            if (p.stub == null) {
                synchronized (p) {
                    if (p.stub == null) p.stub = node.orb().resolve(p.ior);
                }
            }
            boolean ok = node.messaging().call(() -> p.stub.ping());
            if (ok) node.registry().markOnline(p);
        } catch (Exception e) {
            if (p.presence != Presence.OFFLINE) {
                LOG.fine("Ping to " + p.username + " failed: " + e);
                node.registry().setPresence(p, Presence.OFFLINE);
            }
        }
    }

    public void stop() {
        Threads.shutdown(timer, 500);
        Threads.shutdown(pingers, 1000);
    }
}
