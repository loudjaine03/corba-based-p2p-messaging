package com.directtalk.storage;

/** Plain data classes persisted by a {@link Store}. */
public final class Models {

    private Models() {}

    /** The local user account (one per peer database). */
    public static final class Account {
        public String username;
        public String peerId;
        /** Argon2id PHC string. The password itself is never stored. */
        public String passwordHash;
        public long createdAt;
    }

    /** A remote peer we have discovered or talked to. */
    public static final class Contact {
        public String peerId;
        public String username;
        public String publicKey;
        public String lastIor;
        public long firstSeen;
        public long lastSeen;
        public boolean blocked;
    }

    public enum Direction { IN, OUT }

    /** PENDING = waiting to be delivered, DELIVERED = acknowledged by the other peer. */
    public enum Status { PENDING, DELIVERED, RECEIVED, FAILED }

    /**
     * A message as stored at rest. The text is encrypted with the local
     * data key (AES-256-GCM): only nonce / ciphertext / tag are stored.
     * For outgoing messages that are not yet delivered, the end-to-end
     * encrypted wire form is kept too, so it can be re-sent later.
     */
    public static final class StoredMessage {
        public String messageId;
        /** The other participant of the conversation. */
        public String peerId;
        public String senderId;
        public String recipientId;
        public long timestamp;
        public Direction direction;
        public Status status;
        public String nonce;
        public String ciphertext;
        public String tag;
        public String wireNonce;
        public String wireCiphertext;
        public int attempts;
    }
}
