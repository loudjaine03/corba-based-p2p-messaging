package com.directtalk.corba;

import DirectTalkIDL.InvalidMessage;
import DirectTalkIDL.NotAuthorized;
import DirectTalkIDL.PeerInfo;
import DirectTalkIDL.PeerServicePOA;
import DirectTalkIDL.PeerStatus;
import DirectTalkIDL.WireMessage;
import com.directtalk.core.PeerNode;
import com.directtalk.util.Validator.ValidationException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The CORBA servant: the object other peers call remotely.
 *
 * Each method runs on a thread of the ORB's thread pool, so many peers can
 * call us at the same time. All real work is delegated to {@link PeerNode}
 * and its services, which are thread-safe.
 */
public final class PeerServiceImpl extends PeerServicePOA {

    private static final Logger LOG = Logger.getLogger(PeerServiceImpl.class.getName());
    private final PeerNode node;

    public PeerServiceImpl(PeerNode node) {
        this.node = node;
    }

    @Override
    public PeerInfo getPeerInfo() {
        return node.selfInfo();
    }

    @Override
    public PeerInfo handshake(PeerInfo caller) throws NotAuthorized, InvalidMessage {
        try {
            node.acceptHandshake(caller);
            return node.selfInfo();
        } catch (ValidationException | IllegalArgumentException e) {
            throw new InvalidMessage(e.getMessage());
        } catch (SecurityException e) {
            throw new NotAuthorized(e.getMessage());
        }
    }

    @Override
    public boolean sendMessage(WireMessage msg) throws InvalidMessage, NotAuthorized {
        try {
            return node.messaging().receive(msg);
        } catch (InvalidMessage e) {
            LOG.warning("Rejected incoming message: " + e.reason);
            throw e;
        } catch (NotAuthorized e) {
            LOG.warning("Rejected incoming message: " + e.reason);
            throw e;
        } catch (ValidationException e) {
            LOG.warning("Rejected incoming message: " + e.getMessage());
            throw new InvalidMessage(e.getMessage());
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Error while receiving message", e);
            throw new InvalidMessage("internal error");
        }
    }

    @Override
    public void notifyPeerStatus(String peerId, PeerStatus status) {
        try {
            node.onRemoteStatus(peerId, status);
        } catch (RuntimeException e) {
            LOG.fine("Ignored status notification: " + e.getMessage());
        }
    }

    @Override
    public boolean ping() {
        return true;
    }
}
