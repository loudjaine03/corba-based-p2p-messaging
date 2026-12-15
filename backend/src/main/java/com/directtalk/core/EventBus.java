package com.directtalk.core;

import com.directtalk.util.Threads;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import org.bson.Document;

/**
 * Decouples the network threads from the user interface.
 *
 * CORBA request threads, the heartbeat thread, discovery, etc. publish
 * events here and return immediately; a single dispatcher thread forwards
 * them to the WebSocket sessions in order. A slow browser can therefore
 * never block an incoming CORBA call.
 */
public final class EventBus {

    private final List<Consumer<Document>> subscribers = new CopyOnWriteArrayList<>();
    private final ExecutorService dispatcher = Executors.newSingleThreadExecutor(Threads.named("events", true));

    public void subscribe(Consumer<Document> s) {
        subscribers.add(s);
    }

    public void unsubscribe(Consumer<Document> s) {
        subscribers.remove(s);
    }

    public void publish(Document event) {
        try {
            dispatcher.execute(() -> {
                for (Consumer<Document> s : subscribers) {
                    try {
                        s.accept(event);
                    } catch (RuntimeException ignored) {
                        // one broken subscriber must not affect the others
                    }
                }
            });
        } catch (RejectedExecutionException ignored) {
            // shutting down
        }
    }

    public void shutdown() {
        Threads.shutdown(dispatcher, 1000);
    }
}
