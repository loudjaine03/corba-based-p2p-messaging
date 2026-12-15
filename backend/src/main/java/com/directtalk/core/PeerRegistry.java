package com.directtalk.core;

import com.directtalk.core.PeerState.Presence;
import com.directtalk.crypto.E2eCrypto;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Logger;
import org.bson.Document;

/**
 * Thread-safe table of every peer this node knows about, whether found by
 * discovery, by a manual IOR, or loaded from the contacts collection.
 */
public final class PeerRegistry {

    private static final Logger LOG = Logger.getLogger(PeerRegistry.class.getName());

    private final ConcurrentHashMap<String, PeerState> peers = new ConcurrentHashMap<>();
    private final EventBus events;
    /** Called (on the caller's thread) when a peer goes from not-online to ONLINE. */
    private volatile Consumer<PeerState> onCameOnline = p -> {};

    public PeerRegistry(EventBus events) {
        this.events = events;
    }

    public void setOnCameOnline(Consumer<PeerState> c) {
        this.onCameOnline = c;
    }

    public Optional<PeerState> get(String peerId) {
        return Optional.ofNullable(peers.get(peerId));
    }

    public Collection<PeerState> all() {
        return peers.values();
    }

    public List<Document> dtoList() {
        List<PeerState> list = new ArrayList<>(peers.values());
        list.sort(Comparator.comparing((PeerState p) -> p.presence != Presence.ONLINE)
            .thenComparing(p -> p.username == null ? "" : p.username.toLowerCase()));
        List<Document> out = new ArrayList<>();
        for (PeerState p : list) out.add(p.toDto());
        return out;
    }

    /**
     * Creates or updates a peer entry. The peerId must be derived from the
     * public key, otherwise the entry is rejected (prevents impersonation).
     */
    public PeerState upsert(String peerId, String username, String publicKey, String ior) {
        if (!E2eCrypto.peerIdFor(publicKey).equals(peerId)) {
            throw new IllegalArgumentException("peer id does not match public key");
        }
        PeerState p = peers.computeIfAbsent(peerId, PeerState::new);
        boolean changed;
        synchronized (p) {
            changed = p.username == null || !p.username.equals(username);
            p.username = username;
            p.publicKey = publicKey;
            if (ior != null && !ior.equals(p.ior)) {
                // The peer restarted (new object reference): drop the old proxy.
                p.ior = ior;
                p.stub = null;
                p.handshaken = false;
                changed = true;
            }
        }
        if (changed) publishUpdate(p);
        return p;
    }

    public void markOnline(PeerState p) {
        boolean cameOnline;
        synchronized (p) {
            cameOnline = p.presence != Presence.ONLINE;
            p.presence = Presence.ONLINE;
            p.lastSeen = System.currentTimeMillis();
        }
        if (cameOnline) {
            LOG.info("Peer " + p.username + " (" + E2eCrypto.fingerprint(p.peerId) + ") is ONLINE");
            publishUpdate(p);
            onCameOnline.accept(p);
        }
    }

    public void setPresence(PeerState p, Presence presence) {
        if (presence == Presence.ONLINE) {
            markOnline(p);
            return;
        }
        boolean changed;
        synchronized (p) {
            changed = p.presence != presence;
            p.presence = presence;
            if (presence == Presence.OFFLINE) {
                p.stub = null;
                p.handshaken = false;
            }
        }
        if (changed) {
            LOG.info("Peer " + p.username + " is " + presence);
            publishUpdate(p);
        }
    }

    public void publishUpdate(PeerState p) {
        events.publish(new Document("type", "peerUpdate").append("peer", p.toDto()));
    }
}
