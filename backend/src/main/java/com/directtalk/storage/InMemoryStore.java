package com.directtalk.storage;

import com.directtalk.storage.Models.Account;
import com.directtalk.storage.Models.Contact;
import com.directtalk.storage.Models.Direction;
import com.directtalk.storage.Models.Status;
import com.directtalk.storage.Models.StoredMessage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * Non-persistent store used by unit tests and by "--storage memory" for a
 * quick demo without MongoDB. Thread-safe through concurrent collections.
 */
public final class InMemoryStore implements Store {

    private final AtomicReference<Account> account = new AtomicReference<>();
    private final ConcurrentHashMap<String, Contact> contacts = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, StoredMessage> messages = new ConcurrentHashMap<>();

    @Override
    public void init() {}

    @Override
    public Optional<Account> account() {
        return Optional.ofNullable(account.get());
    }

    @Override
    public void saveAccount(Account a) {
        if (!account.compareAndSet(null, a)) throw new IllegalStateException("account exists");
    }

    @Override
    public void upsertContact(Contact c) {
        contacts.merge(c.peerId, c, (old, neu) -> {
            neu.firstSeen = old.firstSeen;
            if (neu.lastIor == null) neu.lastIor = old.lastIor;
            return neu;
        });
    }

    @Override
    public Optional<Contact> contact(String peerId) {
        return Optional.ofNullable(contacts.get(peerId));
    }

    @Override
    public List<Contact> contacts() {
        return contacts.values().stream()
            .sorted(Comparator.comparing(c -> c.username))
            .collect(Collectors.toList());
    }

    @Override
    public boolean insertMessage(StoredMessage m) {
        return messages.putIfAbsent(m.messageId, m) == null;
    }

    @Override
    public void updateStatus(String messageId, Status status, int attempts) {
        messages.computeIfPresent(messageId, (k, m) -> {
            m.status = status;
            m.attempts = attempts;
            if (status == Status.DELIVERED) {
                m.wireNonce = null;
                m.wireCiphertext = null;
            }
            return m;
        });
    }

    @Override
    public List<StoredMessage> history(String peerId, int limit) {
        List<StoredMessage> all = messages.values().stream()
            .filter(m -> m.peerId.equals(peerId))
            .sorted(Comparator.comparingLong(m -> m.timestamp))
            .collect(Collectors.toList());
        return new ArrayList<>(all.subList(Math.max(0, all.size() - limit), all.size()));
    }

    @Override
    public List<StoredMessage> pendingFor(String peerId) {
        return messages.values().stream()
            .filter(m -> m.peerId.equals(peerId) && m.direction == Direction.OUT && m.status == Status.PENDING)
            .sorted(Comparator.comparingLong(m -> m.timestamp))
            .collect(Collectors.toList());
    }

    @Override
    public void close() {}
}
