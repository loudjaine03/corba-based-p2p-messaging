package com.directtalk;

import com.directtalk.api.UiHttpServer;
import com.directtalk.api.WsApiServer;
import com.directtalk.config.PeerConfig;
import com.directtalk.core.PeerNode;
import com.directtalk.storage.InMemoryStore;
import com.directtalk.storage.MongoStore;
import com.directtalk.storage.Store;
import com.directtalk.util.LogSetup;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.logging.Logger;

/**
 * Entry point: starts ONE peer service.
 *
 *   java -jar directtalk-peer.jar --name username --ws-port 7001 --ui-port 8001
 *
 * Then open http://127.0.0.1:8001 in a browser.
 */
public final class DirectTalkApp {

    private static final Logger LOG = Logger.getLogger(DirectTalkApp.class.getName());

    public static void main(String[] args) throws Exception {
        PeerConfig cfg = PeerConfig.fromArgs(args);
        LogSetup.init(cfg.name);
        LOG.info("Starting DirectTalk peer: " + cfg);

        Store store;
        if (cfg.storage.equals("memory")) {
            LOG.warning("In-memory storage: nothing will be saved when the peer stops");
            store = new InMemoryStore();
        } else {
            store = new MongoStore(cfg.mongoUri, cfg.mongoDb);
        }
        try {
            store.init();
        } catch (RuntimeException e) {
            LOG.severe("Cannot use MongoDB at " + cfg.mongoUri + ": " + e.getMessage()
                + "\n    Is MongoDB running? (or start with --storage memory)");
            System.exit(2);
        }

        PeerNode node = new PeerNode(cfg, store);

        Set<String> origins = new HashSet<>();
        for (String h : new String[] {"127.0.0.1", "localhost"}) {
            origins.add("http://" + h + ":" + cfg.uiPort);
            origins.add("http://" + h + ":5173"); // Vite dev server
        }
        WsApiServer ws = new WsApiServer(node, cfg.wsPort, origins);
        ws.start();

        UiHttpServer ui = null;
        if (cfg.uiPort > 0) {
            ui = new UiHttpServer(cfg.uiPort, cfg.uiDir, cfg.wsPort, cfg.name);
            ui.start();
        }

        CountDownLatch stopped = new CountDownLatch(1);
        UiHttpServer uiRef = ui;
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            ws.shutdown();
            if (uiRef != null) uiRef.stop();
            node.shutdown();
            stopped.countDown();
        }, "shutdown"));

        LOG.info("Peer '" + cfg.name + "' is LOCKED until you register or log in"
            + (cfg.uiPort > 0 ? " at http://127.0.0.1:" + cfg.uiPort + "/" : ""));
        stopped.await();
    }
}
