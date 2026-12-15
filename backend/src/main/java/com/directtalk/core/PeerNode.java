package com.directtalk.core;

import DirectTalkIDL.PeerInfo;
import DirectTalkIDL.PeerService;
import DirectTalkIDL.PeerStatus;
import com.directtalk.config.PeerConfig;
import com.directtalk.core.PeerState.Presence;
import com.directtalk.corba.OrbManager;
import com.directtalk.corba.PeerServiceImpl;
import com.directtalk.crypto.E2eCrypto;
import com.directtalk.crypto.Identity;
import com.directtalk.crypto.KeyStoreManager;
import com.directtalk.crypto.PasswordHasher;
import com.directtalk.network.DiscoveryService;
import com.directtalk.network.HeartbeatService;
import com.directtalk.storage.Models.Account;
import com.directtalk.storage.Models.Contact;
import com.directtalk.storage.Store;
import com.directtalk.util.Validator;
import com.directtalk.util.Validator.ValidationException;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.Optional;
import java.util.logging.Logger;
import org.bson.Document;

/**
 * One peer of the network. Owns the identity, storage and all services.
 *
 * Lifecycle:
 *   LOCKED   -> process started, only the local WebSocket API is available.
 *   UNLOCKED -> the user registered or logged in; keys are decrypted in memory,
 *               then the ORB, discovery and heartbeat start: the peer is ONLINE.
 *   STOPPED  -> shutdown(): peers are told we are OFFLINE, threads stop.
 */
public final class PeerNode {

    private static final Logger LOG = Logger.getLogger(PeerNode.class.getName());
    private static final int MAX_FAILED_LOGINS = 5;
    private static final long LOCKOUT_MS = 30_000;

    private final PeerConfig config;
    private final Store store;
    private final PasswordHasher hasher;
    private final KeyStoreManager keyStore;
    private final EventBus events = new EventBus();
    private final PeerRegistry registry = new PeerRegistry(events);
    private final OrbManager orb = new OrbManager();
    private final MessagingService messaging = new MessagingService(this);
    private DiscoveryService discovery;
    private HeartbeatService heartbeat;

    private volatile Identity identity;
    private volatile String selfIor;
    private volatile boolean discoveryActive;

    private int failedLogins;
    private long lockedUntil;

    public PeerNode(PeerConfig config, Store store) {
        this.config = config;
        this.store = store;
        this.hasher = new PasswordHasher(config.argonMemoryKiB, config.argonIterations, config.argonParallelism);
        this.keyStore = new KeyStoreManager(config.dataDir, hasher);
        registry.setOnCameOnline(p -> messaging.flush(p.peerId));
    }

    // -------------------------------------------------------------- accessors

    public PeerConfig config() { return config; }
    public Store store() { return store; }
    public EventBus events() { return events; }
    public PeerRegistry registry() { return registry; }
    public OrbManager orb() { return orb; }
    public MessagingService messaging() { return messaging; }
    public Identity identity() { return identity; }
    public String selfIor() { return selfIor; }
    public boolean isUnlocked() { return identity != null; }

    public Document statusDto() {
        Optional<Account> acc = store.account();
        Document d = new Document("registered", acc.isPresent())
            .append("unlocked", isUnlocked())
            .append("instance", config.name);
        acc.ifPresent(a -> d.append("username", a.username));
        return d;
    }

    public Document selfDto() {
        Identity id = identity;
        return new Document("peerId", id.peerId)
            .append("username", id.username)
            .append("fingerprint", E2eCrypto.fingerprint(id.peerId))
            .append("ior", selfIor)
            .append("host", config.host)
            .append("discovery", discoveryActive);
    }

    public PeerInfo selfInfo() {
        Identity id = identity;
        return new PeerInfo(id.peerId, id.username, id.publicKeyB64, selfIor, System.currentTimeMillis());
    }

    // ------------------------------------------------------- authentication

    /** First run: create the account, the keys and go online. */
    public synchronized Document register(String username, char[] password) throws Exception {
        try {
            Validator.username(username);
            Validator.password(new String(password));
            if (store.account().isPresent() || keyStore.exists()) {
                throw new ValidationException("This peer already has an account. Please log in.");
            }
            Identity id = keyStore.create(username, password);
            Account a = new Account();
            a.username = username;
            a.peerId = id.peerId;
            a.passwordHash = hasher.hash(password);
            a.createdAt = System.currentTimeMillis();
            store.saveAccount(a);
            LOG.info("Created identity " + username + " (" + E2eCrypto.fingerprint(id.peerId) + ")");
            goOnline(id);
            return selfDto();
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    /**
     * Checks the password. The first successful login also unlocks the keys
     * and starts the network; later logins (another browser tab) only
     * authenticate the session.
     */
    public synchronized Document login(String username, char[] password) throws Exception {
        try {
            long now = System.currentTimeMillis();
            if (now < lockedUntil) {
                throw new SecurityException("Too many failed attempts. Try again in "
                    + ((lockedUntil - now) / 1000 + 1) + " s.");
            }
            Account a = store.account().orElseThrow(() -> new ValidationException("No account yet. Please register."));
            boolean ok = a.username.equals(username) && PasswordHasher.verify(password, a.passwordHash);
            if (!ok) {
                if (++failedLogins >= MAX_FAILED_LOGINS) {
                    lockedUntil = now + LOCKOUT_MS;
                    failedLogins = 0;
                    LOG.warning("Login locked for " + LOCKOUT_MS / 1000 + " s after repeated failures");
                }
                throw new SecurityException("Invalid username or password");
            }
            failedLogins = 0;
            if (identity == null) {
                Identity id;
                try {
                    id = keyStore.unlock(password);
                } catch (GeneralSecurityException e) {
                    throw new SecurityException("Key store could not be unlocked");
                }
                if (!id.peerId.equals(a.peerId)) throw new SecurityException("Key store does not match account");
                goOnline(id);
            }
            return selfDto();
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private void goOnline(Identity id) throws Exception {
        this.identity = id;
        orb.start(config.host, config.corbaPort, config.rpcTimeoutMs);
        selfIor = orb.activate(new PeerServiceImpl(this));
        LOG.info("PeerService activated, IOR length " + selfIor.length());
        writeIorFile();

        // Load saved contacts (offline until discovery/heartbeat proves otherwise)
        for (Contact c : store.contacts()) {
            try {
                PeerState p = registry.upsert(c.peerId, c.username, c.publicKey, c.lastIor);
                p.contact = true;
                p.lastSeen = c.lastSeen;
            } catch (IllegalArgumentException e) {
                LOG.warning("Ignoring corrupted contact " + c.peerId);
            }
        }

        discovery = new DiscoveryService(this);
        try {
            discovery.start();
            discoveryActive = true;
        } catch (Exception e) {
            LOG.warning("UDP discovery unavailable (" + e.getMessage()
                + "). Use 'Connect by IOR' in the UI.");
        }
        heartbeat = new HeartbeatService(this);
        heartbeat.start();
        LOG.info("Peer " + id.username + " is ONLINE");
    }

    /** Saves our IOR to data/<name>/peer.ior so it can be copied to another peer manually. */
    private void writeIorFile() {
        try {
            java.nio.file.Files.createDirectories(config.dataDir);
            java.nio.file.Files.write(config.dataDir.resolve("peer.ior"),
                selfIor.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        } catch (java.io.IOException e) {
            LOG.warning("Could not write peer.ior: " + e.getMessage());
        }
    }

    // ------------------------------------------------------- remote events

    /** A remote peer called handshake() on us. */
    public void acceptHandshake(PeerInfo caller) {
        if (identity == null) throw new SecurityException("peer is locked");
        Validator.peerId(caller.peerId);
        Validator.username(caller.username);
        String ior = Validator.ior(caller.ior);
        if (caller.peerId.equals(identity.peerId)) throw new SecurityException("cannot handshake with myself");
        Optional<Contact> existing = store.contact(caller.peerId);
        if (existing.isPresent() && existing.get().blocked) throw new SecurityException("blocked");
        PeerState p = registry.upsert(caller.peerId, caller.username, caller.publicKey, ior);
        rememberContact(p);
        registry.markOnline(p);
        LOG.info("Handshake from " + caller.username + " (" + E2eCrypto.fingerprint(caller.peerId) + ")");
    }

    /** Stores/updates the peer in the contacts collection. */
    public void rememberContact(PeerState p) {
        Contact c = new Contact();
        c.peerId = p.peerId;
        c.username = p.username;
        c.publicKey = p.publicKey;
        c.lastIor = p.ior;
        c.firstSeen = System.currentTimeMillis();
        c.lastSeen = System.currentTimeMillis();
        store.upsertContact(c);
        if (!p.contact) {
            p.contact = true;
            registry.publishUpdate(p);
        }
    }

    public void onRemoteStatus(String peerId, PeerStatus status) {
        Validator.peerId(peerId);
        registry.get(peerId).ifPresent(p -> {
            Presence pr = status == PeerStatus.ONLINE ? Presence.ONLINE
                : status == PeerStatus.AWAY ? Presence.AWAY : Presence.OFFLINE;
            registry.setPresence(p, pr);
        });
    }

    /** Manual connection: the user pasted another peer's IOR. */
    public Document connectByIor(String ior) throws Exception {
        Validator.ior(ior);
        PeerService stub = orb.resolve(ior);
        PeerInfo info = messaging.call(stub::getPeerInfo);
        Validator.peerId(info.peerId);
        Validator.username(info.username);
        if (info.peerId.equals(identity.peerId)) throw new ValidationException("That is your own IOR");
        PeerState p = registry.upsert(info.peerId, info.username, info.publicKey, ior);
        messaging.connect(p);
        registry.markOnline(p);
        return p.toDto();
    }

    // --------------------------------------------------------------- shutdown

    public void shutdown() {
        LOG.info("Shutting down...");
        if (identity != null) {
            // Tell online peers we leave (oneway call: does not wait).
            for (PeerState p : registry.all()) {
                PeerService s = p.stub;
                if (s != null && p.presence == Presence.ONLINE) {
                    try {
                        s.notifyPeerStatus(identity.peerId, PeerStatus.OFFLINE);
                    } catch (RuntimeException ignored) {
                        // best effort
                    }
                }
            }
        }
        if (discovery != null) discovery.stop();
        if (heartbeat != null) heartbeat.stop();
        messaging.shutdown();
        orb.shutdown();
        events.shutdown();
        try {
            store.close();
        } catch (RuntimeException ignored) {
            // closing anyway
        }
    }
}
