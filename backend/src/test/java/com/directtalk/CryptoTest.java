package com.directtalk;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.directtalk.crypto.Aead;
import com.directtalk.crypto.E2eCrypto;
import com.directtalk.crypto.Identity;
import com.directtalk.crypto.KeyStoreManager;
import com.directtalk.crypto.PasswordHasher;
import com.directtalk.util.Validator;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;

class CryptoTest {

    private static final PasswordHasher FAST = new PasswordHasher(1024, 1, 1);

    @Test
    void aesGcmRoundTrip() throws Exception {
        SecretKey k = Aead.newKey();
        byte[] aad = "aad".getBytes(StandardCharsets.UTF_8);
        Aead.Sealed s = Aead.encrypt(k, "Hello User 1!".getBytes(StandardCharsets.UTF_8), aad);
        assertEquals(12, s.nonce.length);
        assertEquals(16, s.tag.length);
        assertEquals("Hello User 1!", new String(Aead.decrypt(k, s.nonce, s.ciphertext, s.tag, aad), StandardCharsets.UTF_8));
    }

    @Test
    void aesGcmDetectsTampering() {
        SecretKey k = Aead.newKey();
        Aead.Sealed s = Aead.encrypt(k, "Hello".getBytes(StandardCharsets.UTF_8), null);
        s.ciphertext[0] ^= 1;
        assertThrows(GeneralSecurityException.class, () -> Aead.decrypt(k, s.nonce, s.ciphertext, s.tag, null));
    }

    @Test
    void aesGcmDetectsWrongAad() {
        SecretKey k = Aead.newKey();
        Aead.Sealed s = Aead.encrypt(k, "Hello".getBytes(StandardCharsets.UTF_8), "a".getBytes());
        assertThrows(GeneralSecurityException.class, () -> Aead.decrypt(k, s.nonce, s.ciphertext, s.tag, "b".getBytes()));
    }

    @Test
    void nonceIsFreshEachTime() {
        SecretKey k = Aead.newKey();
        byte[] p = "same".getBytes(StandardCharsets.UTF_8);
        assertFalse(java.util.Arrays.equals(Aead.encrypt(k, p, null).nonce, Aead.encrypt(k, p, null).nonce));
    }

    @Test
    void argon2idHashAndVerify() {
        String h = FAST.hash("correct horse".toCharArray());
        assertTrue(h.startsWith("$argon2id$v=19$m=1024,t=1,p=1$"));
        assertTrue(PasswordHasher.verify("correct horse".toCharArray(), h));
        assertFalse(PasswordHasher.verify("wrong horse".toCharArray(), h));
        assertNotEquals(h, FAST.hash("correct horse".toCharArray()), "salt must differ");
    }

    @Test
    void x25519BothSidesDeriveSameKey() throws Exception {
        KeyPair a = E2eCrypto.generateKeyPair();
        KeyPair b = E2eCrypto.generateKeyPair();
        Identity loudjaine = new Identity("loudjaine", a, Aead.newKey());
        Identity user1 = new Identity("user1", b, Aead.newKey());
        SecretKey kA = loudjaine.conversationKey(user1.peerId, user1.publicKeyB64);
        SecretKey kB = user1.conversationKey(loudjaine.peerId, loudjaine.publicKeyB64);
        assertArrayEquals(kA.getEncoded(), kB.getEncoded());
    }

    @Test
    void peerIdMustMatchPublicKey() {
        Identity loudjaine = new Identity("loudjaine", E2eCrypto.generateKeyPair(), Aead.newKey());
        Identity user1 = new Identity("user1", E2eCrypto.generateKeyPair(), Aead.newKey());
        assertEquals(32, loudjaine.peerId.length());
        assertThrows(GeneralSecurityException.class, () -> loudjaine.conversationKey(user1.peerId, loudjaine.publicKeyB64));
    }

    @Test
    void keyStoreUnlocksOnlyWithCorrectPassword() throws Exception {
        Path dir = Files.createTempDirectory("ks");
        KeyStoreManager ks = new KeyStoreManager(dir, FAST);
        Identity created = ks.create("loudjaine", "password123".toCharArray());
        Identity unlocked = ks.unlock("password123".toCharArray());
        assertEquals(created.peerId, unlocked.peerId);
        assertArrayEquals(created.dataKey().getEncoded(), unlocked.dataKey().getEncoded());
        assertThrows(GeneralSecurityException.class, () -> ks.unlock("password124".toCharArray()));
        String file = new String(Files.readAllBytes(dir.resolve("keystore.json")), StandardCharsets.UTF_8);
        assertFalse(file.contains("password123"));
    }

    @Test
    void validatorRejectsBadInput() {
        assertThrows(Validator.ValidationException.class, () -> Validator.username("a"));
        assertThrows(Validator.ValidationException.class, () -> Validator.username("user1<script>"));
        assertThrows(Validator.ValidationException.class, () -> Validator.peerId("XYZ"));
        assertThrows(Validator.ValidationException.class, () -> Validator.text("   "));
        assertThrows(Validator.ValidationException.class, () -> Validator.text("bad\u0000char"));
        assertThrows(Validator.ValidationException.class, () -> Validator.text("x".repeat(4001)));
        assertThrows(Validator.ValidationException.class, () -> Validator.ior("corbaloc::evil"));
        assertThrows(Validator.ValidationException.class,
            () -> Validator.timestamp(System.currentTimeMillis() + 3_600_000));
        assertEquals("hello\nworld", Validator.text("hello\nworld"));
    }
}
