package com.directtalk.storage;

import com.mongodb.ErrorCategory;
import com.mongodb.MongoWriteException;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.Sorts;
import com.mongodb.client.model.UpdateOptions;
import com.directtalk.storage.Models.Account;
import com.directtalk.storage.Models.Contact;
import com.directtalk.storage.Models.Direction;
import com.directtalk.storage.Models.Status;
import com.directtalk.storage.Models.StoredMessage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.bson.Document;
import org.bson.conversions.Bson;

/**
 * MongoDB storage. Each peer uses its OWN database (directtalk_loudjaine,
 * directtalk_user1, ...) on its OWN machine: there is no shared or central
 * database anywhere in the system.
 *
 * Collections:
 *   account   - the local user (username, Argon2id hash, peer id)
 *   contacts  - known peers and their public keys
 *   messages  - conversation history, text encrypted with AES-256-GCM
 *
 * The MongoDB Java driver is thread-safe and keeps its own connection pool,
 * so one MongoClient is shared by all threads.
 */
public final class MongoStore implements Store {

    private final MongoClient client;
    private final MongoDatabase db;
    private final MongoCollection<Document> account;
    private final MongoCollection<Document> contacts;
    private final MongoCollection<Document> messages;

    public MongoStore(String uri, String dbName) {
        this.client = MongoClients.create(uri);
        this.db = client.getDatabase(dbName);
        this.account = db.getCollection("account");
        this.contacts = db.getCollection("contacts");
        this.messages = db.getCollection("messages");
    }

    @Override
    public void init() {
        // Fail fast if MongoDB is not running.
        db.runCommand(new Document("ping", 1));
        messages.createIndex(Indexes.ascending("peerId", "timestamp"));
        messages.createIndex(Indexes.ascending("status", "direction", "peerId"));
        contacts.createIndex(Indexes.ascending("username"));
        account.createIndex(Indexes.ascending("username"), new IndexOptions().unique(true));
    }

    @Override
    public Optional<Account> account() {
        Document d = account.find().first();
        if (d == null) return Optional.empty();
        Account a = new Account();
        a.username = d.getString("username");
        a.peerId = d.getString("peerId");
        a.passwordHash = d.getString("passwordHash");
        a.createdAt = d.getLong("createdAt");
        return Optional.of(a);
    }

    @Override
    public void saveAccount(Account a) {
        account.insertOne(accountDoc(a));
    }

    /** The exact document stored in the "account" collection. */
    public static Document accountDoc(Account a) {
        return new Document("_id", a.peerId)
            .append("username", a.username)
            .append("peerId", a.peerId)
            .append("passwordHash", a.passwordHash)
            .append("createdAt", a.createdAt);
    }

    @Override
    public void upsertContact(Contact c) {
        Document set = new Document("username", c.username)
            .append("publicKey", c.publicKey)
            .append("lastSeen", c.lastSeen)
            .append("blocked", c.blocked);
        if (c.lastIor != null) set.append("lastIor", c.lastIor);
        contacts.updateOne(Filters.eq("_id", c.peerId),
            new Document("$set", set).append("$setOnInsert", new Document("firstSeen", c.firstSeen)),
            new UpdateOptions().upsert(true));
    }

    @Override
    public Optional<Contact> contact(String peerId) {
        Document d = contacts.find(Filters.eq("_id", peerId)).first();
        return d == null ? Optional.empty() : Optional.of(toContact(d));
    }

    @Override
    public List<Contact> contacts() {
        List<Contact> out = new ArrayList<>();
        for (Document d : contacts.find().sort(Sorts.ascending("username"))) out.add(toContact(d));
        return out;
    }

    @Override
    public boolean insertMessage(StoredMessage m) {
        Document d = messageDoc(m);
        try {
            messages.insertOne(d);
            return true;
        } catch (MongoWriteException e) {
            if (e.getError().getCategory() == ErrorCategory.DUPLICATE_KEY) return false;
            throw e;
        }
    }

    /** The document a contact ends up as in the "contacts" collection after upsertContact. */
    public static Document contactDoc(Contact c) {
        Document d = new Document("_id", c.peerId)
            .append("username", c.username)
            .append("publicKey", c.publicKey)
            .append("lastSeen", c.lastSeen)
            .append("blocked", c.blocked);
        if (c.lastIor != null) d.append("lastIor", c.lastIor);
        return d.append("firstSeen", c.firstSeen);
    }

    /** The exact document stored in the "messages" collection (text is encrypted). */
    public static Document messageDoc(StoredMessage m) {
        Document d = new Document("_id", m.messageId)
            .append("peerId", m.peerId)
            .append("senderId", m.senderId)
            .append("recipientId", m.recipientId)
            .append("timestamp", m.timestamp)
            .append("direction", m.direction.name())
            .append("status", m.status.name())
            .append("enc", new Document("alg", "AES-256-GCM")
                .append("nonce", m.nonce)
                .append("ciphertext", m.ciphertext)
                .append("tag", m.tag))
            .append("attempts", m.attempts);
        if (m.wireCiphertext != null) {
            d.append("wire", new Document("nonce", m.wireNonce).append("ciphertext", m.wireCiphertext));
        }
        return d;
    }

    @Override
    public void updateStatus(String messageId, Status status, int attempts) {
        Document update = new Document("$set", new Document("status", status.name()).append("attempts", attempts));
        if (status == Status.DELIVERED) update.append("$unset", new Document("wire", ""));
        messages.updateOne(Filters.eq("_id", messageId), update);
    }

    @Override
    public List<StoredMessage> history(String peerId, int limit) {
        List<StoredMessage> out = new ArrayList<>();
        for (Document d : messages.find(Filters.eq("peerId", peerId))
                .sort(Sorts.descending("timestamp")).limit(limit)) {
            out.add(toMessage(d));
        }
        Collections.reverse(out);
        return out;
    }

    @Override
    public List<StoredMessage> pendingFor(String peerId) {
        Bson q = Filters.and(Filters.eq("peerId", peerId), Filters.eq("direction", Direction.OUT.name()),
            Filters.eq("status", Status.PENDING.name()));
        List<StoredMessage> out = new ArrayList<>();
        for (Document d : messages.find(q).sort(Sorts.ascending("timestamp"))) out.add(toMessage(d));
        return out;
    }

    @Override
    public void close() {
        client.close();
    }

    private static Contact toContact(Document d) {
        Contact c = new Contact();
        c.peerId = d.getString("_id");
        c.username = d.getString("username");
        c.publicKey = d.getString("publicKey");
        c.lastIor = d.getString("lastIor");
        c.firstSeen = d.get("firstSeen") == null ? 0 : ((Number) d.get("firstSeen")).longValue();
        c.lastSeen = d.get("lastSeen") == null ? 0 : ((Number) d.get("lastSeen")).longValue();
        c.blocked = Boolean.TRUE.equals(d.getBoolean("blocked"));
        return c;
    }

    private static StoredMessage toMessage(Document d) {
        StoredMessage m = new StoredMessage();
        m.messageId = d.getString("_id");
        m.peerId = d.getString("peerId");
        m.senderId = d.getString("senderId");
        m.recipientId = d.getString("recipientId");
        m.timestamp = ((Number) d.get("timestamp")).longValue();
        m.direction = Direction.valueOf(d.getString("direction"));
        m.status = Status.valueOf(d.getString("status"));
        Document enc = (Document) d.get("enc");
        m.nonce = enc.getString("nonce");
        m.ciphertext = enc.getString("ciphertext");
        m.tag = enc.getString("tag");
        Document wire = (Document) d.get("wire");
        if (wire != null) {
            m.wireNonce = wire.getString("nonce");
            m.wireCiphertext = wire.getString("ciphertext");
        }
        m.attempts = d.get("attempts") == null ? 0 : ((Number) d.get("attempts")).intValue();
        return m;
    }
}
