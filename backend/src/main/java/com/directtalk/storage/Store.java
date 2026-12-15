package com.directtalk.storage;

import com.directtalk.storage.Models.Account;
import com.directtalk.storage.Models.Contact;
import com.directtalk.storage.Models.Status;
import com.directtalk.storage.Models.StoredMessage;
import java.util.List;
import java.util.Optional;

/**
 * Local persistence of ONE peer. Implementations must be thread-safe:
 * they are called concurrently from CORBA request threads, the sender
 * pool, the heartbeat thread and the WebSocket thread.
 */
public interface Store extends AutoCloseable {

    void init();

    Optional<Account> account();

    void saveAccount(Account a);

    void upsertContact(Contact c);

    Optional<Contact> contact(String peerId);

    List<Contact> contacts();

    /** @return false if a message with this id already exists (duplicate / replay). */
    boolean insertMessage(StoredMessage m);

    /** Sets the status; when delivered, the wire copy is removed. */
    void updateStatus(String messageId, Status status, int attempts);

    /** Latest {@code limit} messages of a conversation, oldest first. */
    List<StoredMessage> history(String peerId, int limit);

    /** Outgoing messages still waiting for delivery, oldest first. */
    List<StoredMessage> pendingFor(String peerId);

    @Override
    void close();
}
