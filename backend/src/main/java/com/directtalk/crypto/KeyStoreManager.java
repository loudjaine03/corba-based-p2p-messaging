package com.directtalk.crypto;

import com.directtalk.util.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.SecretKey;
import org.bson.Document;

/**
 * Key management: keeps every secret key OUTSIDE the database.
 *
 * data/<peer>/keystore.json contains:
 *   - the X25519 private key, encrypted (wrapped) with the KEK
 *   - the AES-256 data key (DEK) for messages at rest, wrapped with the KEK
 *   - the Argon2id salt/parameters used to derive the KEK
 *
 * KEK = Argon2id(password, kdfSalt). It is never written anywhere.
 *
 * Consequence: someone who copies the MongoDB files gets only ciphertext;
 * someone who copies keystore.json gets only wrapped keys; both are useless
 * without the user's password.
 */
public final class KeyStoreManager {

    private static final String FILE = "keystore.json";
    private final Path dir;
    private final PasswordHasher hasher;

    public KeyStoreManager(Path dir, PasswordHasher hasher) {
        this.dir = dir;
        this.hasher = hasher;
    }

    public boolean exists() {
        return Files.exists(dir.resolve(FILE));
    }

    /** First-time setup: generates keys and writes the encrypted key store. */
    public Identity create(String username, char[] password) throws IOException {
        if (exists()) throw new IllegalStateException("Key store already exists in " + dir);
        KeyPair kp = E2eCrypto.generateKeyPair();
        SecretKey dek = Aead.newKey();
        Identity id = new Identity(username, kp, dek);

        byte[] kdfSalt = Aead.randomBytes(16);
        byte[] kekRaw = PasswordHasher.derive(password, kdfSalt, hasher.memoryKiB(), hasher.iterations(),
            hasher.parallelism(), Aead.KEY_BYTES);
        try {
            SecretKey kek = Aead.key(kekRaw);
            byte[] aad = aad(id.peerId);
            Aead.Sealed wrappedPriv = Aead.encrypt(kek, kp.getPrivate().getEncoded(), aad);
            Aead.Sealed wrappedDek = Aead.encrypt(kek, dek.getEncoded(), aad);

            Document doc = new Document("version", 1)
                .append("username", username)
                .append("peerId", id.peerId)
                .append("publicKey", id.publicKeyB64)
                .append("kdf", new Document("alg", "argon2id")
                    .append("salt", b64(kdfSalt))
                    .append("m", hasher.memoryKiB())
                    .append("t", hasher.iterations())
                    .append("p", hasher.parallelism()))
                .append("wrappedPrivateKey", sealedDoc(wrappedPriv))
                .append("wrappedDataKey", sealedDoc(wrappedDek));
            writeAtomically(Json.write(doc));
            return id;
        } finally {
            Arrays.fill(kekRaw, (byte) 0);
        }
    }

    /**
     * Unlocks the key store. Wrong password -> GeneralSecurityException
     * (the AES-GCM tag check fails).
     */
    public Identity unlock(char[] password) throws IOException, GeneralSecurityException {
        Document doc = Json.parse(new String(Files.readAllBytes(dir.resolve(FILE)), StandardCharsets.UTF_8));
        Document kdf = (Document) doc.get("kdf");
        byte[] kdfSalt = Base64.getDecoder().decode(kdf.getString("salt"));
        byte[] kekRaw = PasswordHasher.derive(password, kdfSalt, kdf.getInteger("m"), kdf.getInteger("t"),
            kdf.getInteger("p"), Aead.KEY_BYTES);
        try {
            SecretKey kek = Aead.key(kekRaw);
            String peerId = doc.getString("peerId");
            byte[] aad = aad(peerId);
            byte[] privDer = open(kek, (Document) doc.get("wrappedPrivateKey"), aad);
            byte[] dekRaw = open(kek, (Document) doc.get("wrappedDataKey"), aad);

            KeyFactory kf = KeyFactory.getInstance("X25519");
            PrivateKey priv = kf.generatePrivate(new PKCS8EncodedKeySpec(privDer));
            PublicKey pub = kf.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(doc.getString("publicKey"))));
            Identity id = new Identity(doc.getString("username"), new KeyPair(pub, priv), Aead.key(dekRaw));
            if (!id.peerId.equals(peerId)) throw new GeneralSecurityException("key store is inconsistent");
            Arrays.fill(privDer, (byte) 0);
            return id;
        } finally {
            Arrays.fill(kekRaw, (byte) 0);
        }
    }

    private static byte[] aad(String peerId) {
        return ("directtalk-keystore|" + peerId).getBytes(StandardCharsets.US_ASCII);
    }

    private static Document sealedDoc(Aead.Sealed s) {
        return new Document("nonce", b64(s.nonce)).append("ciphertext", b64(s.ciphertextWithTag()));
    }

    private static byte[] open(SecretKey kek, Document d, byte[] aad) throws GeneralSecurityException {
        Base64.Decoder dec = Base64.getDecoder();
        return Aead.decrypt(kek, dec.decode(d.getString("nonce")), dec.decode(d.getString("ciphertext")), aad);
    }

    private static String b64(byte[] b) {
        return Base64.getEncoder().encodeToString(b);
    }

    /** Write to a temp file, restrict permissions to the owner, then rename. */
    private void writeAtomically(String content) throws IOException {
        Files.createDirectories(dir);
        Path tmp = dir.resolve(FILE + ".tmp");
        Files.write(tmp, content.getBytes(StandardCharsets.UTF_8));
        try {
            Files.setPosixFilePermissions(tmp, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException ignored) {
            // Windows: rely on the user profile folder ACLs.
        }
        Files.move(tmp, dir.resolve(FILE), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
