package com.directtalk.corba;

import DirectTalkIDL.PeerService;
import DirectTalkIDL.PeerServiceHelper;
import com.directtalk.util.Threads;
import java.util.Properties;
import java.util.logging.Logger;
import org.omg.CORBA.ORB;
import org.omg.PortableServer.POA;
import org.omg.PortableServer.POAHelper;
import org.omg.PortableServer.Servant;

/**
 * Owns the CORBA ORB (Object Request Broker) of this peer.
 *
 * - On the SERVER side it activates our PeerService servant in the RootPOA
 *   and publishes its stringified object reference (IOR). The ORB keeps a
 *   pool of threads, so several remote calls are served concurrently.
 * - On the CLIENT side it turns other peers' IORs into stubs (proxies)
 *   whose methods perform remote invocations over IIOP.
 *
 * JacORB is used when it is on the classpath (normal build). The same code
 * also runs with any standard Java ORB, which the tests use.
 */
public final class OrbManager {

    private static final Logger LOG = Logger.getLogger(OrbManager.class.getName());

    private ORB orb;
    private POA rootPoa;
    private Thread orbThread;

    public synchronized void start(String host, int port, int rpcTimeoutMs) throws Exception {
        Properties p = new Properties();
        if (jacorbAvailable()) {
            p.setProperty("org.omg.CORBA.ORBClass", "org.jacorb.orb.ORB");
            p.setProperty("org.omg.CORBA.ORBSingletonClass", "org.jacorb.orb.ORBSingleton");
            // Address/port written into our IOR and used for listening.
            p.setProperty("OAIAddr", host);
            if (port > 0) p.setProperty("OAPort", String.valueOf(port));
            // Server-side concurrency: POA thread pool.
            p.setProperty("jacorb.poa.thread_pool_min", "4");
            p.setProperty("jacorb.poa.thread_pool_max", "32");
            p.setProperty("jacorb.poa.queue_max", "500");
            // Client-side timeouts so a dead peer cannot block a sender forever.
            p.setProperty("jacorb.connection.client.pending_reply_timeout", String.valueOf(rpcTimeoutMs));
            p.setProperty("jacorb.connection.client.connect_timeout", String.valueOf(Math.min(rpcTimeoutMs, 3000)));
            p.setProperty("jacorb.retries", "0");
            p.setProperty("jacorb.log.default.verbosity", "1");
            LOG.info("Starting JacORB on " + host + (port > 0 ? ":" + port : " (automatic port)"));
        } else {
            p.setProperty("com.sun.CORBA.ORBServerHost", host);
            if (port > 0) p.setProperty("com.sun.CORBA.ORBServerPort", String.valueOf(port));
            LOG.info("JacORB not found, using the default Java ORB on " + host);
        }
        orb = ORB.init(new String[0], p);
        rootPoa = POAHelper.narrow(orb.resolve_initial_references("RootPOA"));
        rootPoa.the_POAManager().activate();

        // orb.run() blocks: it dispatches incoming requests until shutdown.
        orbThread = Threads.named("orb-main", true).newThread(() -> orb.run());
        orbThread.start();
    }

    /** Activates a servant and returns its stringified IOR. */
    public synchronized String activate(Servant servant) throws Exception {
        org.omg.CORBA.Object ref = rootPoa.servant_to_reference(servant);
        return orb.object_to_string(ref);
    }

    /** Turns an IOR string into a typed stub (no network traffic yet). */
    public PeerService resolve(String ior) {
        org.omg.CORBA.Object obj = orb.string_to_object(ior);
        return PeerServiceHelper.narrow(obj);
    }

    public synchronized void shutdown() {
        if (orb == null) return;
        try {
            orb.shutdown(false);
            orb.destroy();
        } catch (RuntimeException e) {
            LOG.fine("ORB shutdown: " + e);
        }
        orb = null;
    }

    public static boolean jacorbAvailable() {
        try {
            Class.forName("org.jacorb.orb.ORB");
            return true;
        } catch (ClassNotFoundException e) {
            return false;
        }
    }
}
