package DirectTalkIDL;


public final class PeerInfo implements org.omg.CORBA.portable.IDLEntity
{
  public String peerId = null;
  public String username = null;
  public String publicKey = null;

  // Base64 X25519 public key (end-to-end encryption)
  public String ior = null;

  // Stringified CORBA object reference of this peer
  public long timestamp = (long)0;

  public PeerInfo ()
  {
  } // ctor

  public PeerInfo (String _peerId, String _username, String _publicKey, String _ior, long _timestamp)
  {
    peerId = _peerId;
    username = _username;
    publicKey = _publicKey;
    ior = _ior;
    timestamp = _timestamp;
  } // ctor

} // class PeerInfo
