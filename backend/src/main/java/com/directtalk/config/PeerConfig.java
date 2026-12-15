package com.directtalk.config;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Command-line configuration of one peer instance.
 *
 * Example (three peers on one computer):
 *   --name loudjaine --ws-port 7001 --ui-port 8001 --host 127.0.0.1
 *   --name user1   --ws-port 7002 --ui-port 8002 --host 127.0.0.1
 *
 * Every option can also be given as an environment variable,
 * e.g. DIRECTTALK_MONGO_URI for --mongo-uri.
 */
public final class PeerConfig {

    public String name = "peer";
    /** IP address written into this peer's CORBA object reference. Must be reachable by other peers. */
    public String host;
    /** TCP port of the CORBA endpoint (0 = any free port). */
    public int corbaPort = 0;
    /** Local WebSocket API port used by the browser UI (bound to 127.0.0.1 only). */
    public int wsPort = 7001;
    /** Local HTTP port serving the built React UI (bound to 127.0.0.1 only, 0 = disabled). */
    public int uiPort = 8001;
    public Path uiDir = Paths.get("../frontend/dist");

    /** "mongo" (default) or "memory" (no database, for quick tests). */
    public String storage = "mongo";
    public String mongoUri = "mongodb://127.0.0.1:27017";
    /** Each peer gets its own database. Default: directtalk_<name>. */
    public String mongoDb;

    /** Folder holding this peer's key store (kept OUTSIDE MongoDB on purpose). */
    public Path dataDir;

    public String multicastGroup = "239.255.42.99";
    public int multicastPort = 4446;
    /** Optional network interface name for multicast, e.g. "wlan0" or "en0". */
    public String multicastInterface;
    public int discoveryIntervalMs = 3000;
    public int heartbeatIntervalMs = 10000;
    public int rpcTimeoutMs = 5000;

    /** Argon2id cost parameters (memory in KiB). */
    public int argonMemoryKiB = 65536;
    public int argonIterations = 3;
    public int argonParallelism = 1;

    public static PeerConfig fromArgs(String[] args) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            if (a.equals("--help") || a.equals("-h")) {
                printHelp();
                System.exit(0);
            }
            if (!a.startsWith("--") || i + 1 >= args.length) {
                throw new IllegalArgumentException("Bad argument: " + a + " (use --help)");
            }
            m.put(a.substring(2), args[++i]);
        }
        PeerConfig c = new PeerConfig();
        c.name = get(m, "name", c.name);
        if (!c.name.matches("[A-Za-z0-9_-]{1,32}")) {
            throw new IllegalArgumentException("--name may only contain letters, digits, _ and -");
        }
        c.host = get(m, "host", null);
        if (c.host == null) c.host = guessLanAddress();
        c.corbaPort = Integer.parseInt(get(m, "corba-port", String.valueOf(c.corbaPort)));
        c.wsPort = Integer.parseInt(get(m, "ws-port", String.valueOf(c.wsPort)));
        c.uiPort = Integer.parseInt(get(m, "ui-port", String.valueOf(c.uiPort)));
        c.uiDir = Paths.get(get(m, "ui-dir", c.uiDir.toString()));
        c.storage = get(m, "storage", c.storage);
        c.mongoUri = get(m, "mongo-uri", c.mongoUri);
        c.mongoDb = get(m, "mongo-db", "directtalk_" + c.name);
        c.dataDir = Paths.get(get(m, "data-dir", "data/" + c.name));
        c.multicastGroup = get(m, "multicast-group", c.multicastGroup);
        c.multicastPort = Integer.parseInt(get(m, "multicast-port", String.valueOf(c.multicastPort)));
        c.multicastInterface = get(m, "multicast-interface", null);
        c.discoveryIntervalMs = Integer.parseInt(get(m, "discovery-interval-ms", String.valueOf(c.discoveryIntervalMs)));
        c.heartbeatIntervalMs = Integer.parseInt(get(m, "heartbeat-interval-ms", String.valueOf(c.heartbeatIntervalMs)));
        c.rpcTimeoutMs = Integer.parseInt(get(m, "rpc-timeout-ms", String.valueOf(c.rpcTimeoutMs)));
        c.argonMemoryKiB = Integer.parseInt(get(m, "argon-memory-kib", String.valueOf(c.argonMemoryKiB)));
        c.argonIterations = Integer.parseInt(get(m, "argon-iterations", String.valueOf(c.argonIterations)));
        if (!c.storage.equals("mongo") && !c.storage.equals("memory")) {
            throw new IllegalArgumentException("--storage must be mongo or memory");
        }
        return c;
    }

    private static String get(Map<String, String> m, String key, String def) {
        if (m.containsKey(key)) return m.get(key);
        String env = System.getenv("DIRECTTALK_" + key.toUpperCase().replace('-', '_'));
        return env != null ? env : def;
    }

    /** Picks the first private (LAN) IPv4 address; falls back to 127.0.0.1. */
    public static String guessLanAddress() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    if (addr instanceof Inet4Address && addr.isSiteLocalAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {
            // fall through
        }
        return "127.0.0.1";
    }

    private static void printHelp() {
        System.out.println(String.join("\n",
            "DirectTalk peer service",
            "  --name <id>                 peer instance name (loudjaine, user1, ...)",
            "  --host <ip>                 IP advertised to other peers (default: first LAN IPv4)",
            "  --corba-port <n>            CORBA listening port (default 0 = automatic)",
            "  --ws-port <n>               local WebSocket port for the UI (default 7001)",
            "  --ui-port <n>               local HTTP port serving the UI (default 8001, 0 = off)",
            "  --ui-dir <path>             built UI folder (default ../frontend/dist)",
            "  --storage mongo|memory      storage backend (default mongo)",
            "  --mongo-uri <uri>           MongoDB URI (default mongodb://127.0.0.1:27017)",
            "  --mongo-db <name>           database name (default directtalk_<name>)",
            "  --data-dir <path>           key store folder (default data/<name>)",
            "  --multicast-group <ip>      discovery group (default 239.255.42.99)",
            "  --multicast-port <n>        discovery port (default 4446)",
            "  --multicast-interface <if>  network interface for discovery (optional)"));
    }

    @Override
    public String toString() {
        return "name=" + name + " host=" + host + " corbaPort=" + corbaPort + " wsPort=" + wsPort
            + " uiPort=" + uiPort + " storage=" + storage + " db=" + mongoDb + " dataDir=" + dataDir;
    }
}
