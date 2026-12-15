package com.directtalk.core;

import DirectTalkIDL.PeerService;
import com.directtalk.crypto.E2eCrypto;
import org.bson.Document;

/**
 * Runtime state of one remote peer. Fields are volatile because they are
 * read and written by several threads (discovery, heartbeat, senders,
 * CORBA request threads). Compound updates synchronize on the object.
 */
public final class PeerState {

    public enum Presence { ONLINE, AWAY, OFFLINE }

    public final String peerId;
    public volatile String username;
    public volatile String publicKey;
    public volatile String ior;
    /** CORBA proxy (stub) for the remote object; null until first use. */
    public volatile PeerService stub;
    /** True once we have exchanged identities in this session. */
    public volatile boolean handshaken;
    public volatile Presence presence = Presence.OFFLINE;
    public volatile long lastSeen;
    /** Last time a discovery packet was received from this peer. */
    public volatile long lastAnnounced;
    /** Stored in the contacts collection (we talked to this peer at least once). */
    public volatile boolean contact;

    /**
     * Serializes connection set-up (stub + handshake) for this peer.
     * Deliberately NOT the object's own monitor: the handshake is a remote
     * call, and holding the monitor during it could deadlock when two peers
     * handshake each other at the same moment (each side's incoming
     * handshake needs the monitor to update its registry entry).
     */
    public final Object connectLock = new Object();

    public PeerState(String peerId) {
        this.peerId = peerId;
    }

    public synchronized void resetConnection() {
        stub = null;
        handshaken = false;
    }

    public Document toDto() {
        return new Document("peerId", peerId)
            .append("username", username)
            .append("fingerprint", E2eCrypto.fingerprint(peerId))
            .append("status", presence.name())
            .append("lastSeen", lastSeen)
            .append("contact", contact)
            .append("reachable", ior != null);
    }
}
