package DirectTalkIDL;


public interface PeerServiceOperations 
{

  /* Who are you? */
  DirectTalkIDL.PeerInfo getPeerInfo ();

  /* Introduce myself and receive your identity in return.
             Both sides pin each other's public key (trust on first use). */
  DirectTalkIDL.PeerInfo handshake (DirectTalkIDL.PeerInfo caller) throws DirectTalkIDL.NotAuthorized, DirectTalkIDL.InvalidMessage;

  /* Deliver one encrypted message. Returns true when the recipient
             has stored it (delivery acknowledgement). Duplicate messageIds
             are acknowledged again but not stored twice. */
  boolean sendMessage (DirectTalkIDL.WireMessage msg) throws DirectTalkIDL.InvalidMessage, DirectTalkIDL.NotAuthorized;

  /* Presence notification (e.g. OFFLINE sent on shutdown). Oneway: the
             caller does not wait for an answer. */
  void notifyPeerStatus (String peerId, DirectTalkIDL.PeerStatus status);

  /* Liveness check used by the heartbeat thread. */
  boolean ping ();
} // interface PeerServiceOperations
