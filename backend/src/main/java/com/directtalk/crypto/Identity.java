package com.directtalk.crypto;

import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.PublicKey;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.SecretKey;

/**
 * The unlocked identity of the local peer. Exists only in memory, after the
 * user has logged in with the correct password.
 */
public final class Identity {

    public final String peerId;
    public final String username;
    public final String publicKeyB64;
    private final KeyPair keyPair;
    /** Data-encryption key used for messages at rest in MongoDB. */
    private final SecretKey dataKey;
    /** Cache of derived conversation keys (one per remote peer). Thread-safe. */
    private final Map<String, SecretKey> conversationKeys = new ConcurrentHashMap<>();

    public Identity(String username, KeyPair keyPair, SecretKey dataKey) {
        this.username = username;
        this.keyPair = keyPair;
        this.dataKey = dataKey;
        this.publicKeyB64 = E2eCrypto.encodePublicKey(keyPair.getPublic());
        this.peerId = E2eCrypto.peerIdFor(publicKeyB64);
    }

    public SecretKey dataKey() {
        return dataKey;
    }

    public SecretKey conversationKey(String otherPeerId, String otherPublicKeyB64) throws GeneralSecurityException {
        if (!E2eCrypto.peerIdFor(otherPublicKeyB64).equals(otherPeerId)) {
            throw new GeneralSecurityException("public key does not match peer id");
        }
        SecretKey k = conversationKeys.get(otherPeerId);
        if (k == null) {
            PublicKey theirs = E2eCrypto.decodePublicKey(otherPublicKeyB64);
            k = E2eCrypto.conversationKey(keyPair.getPrivate(), theirs, peerId, otherPeerId);
            conversationKeys.put(otherPeerId, k);
        }
        return k;
    }
}
