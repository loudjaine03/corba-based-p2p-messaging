package DirectTalkIDL;



public final class WireMessage implements org.omg.CORBA.portable.IDLEntity
{
  public String messageId = null;

  // UUID, used for de-duplication / replay protection
  public String senderId = null;
  public String recipientId = null;
  public long timestamp = (long)0;

  // epoch millis
  public String nonce = null;

  // Base64, 12 bytes (AES-GCM IV)
  public String ciphertext = null;

  public WireMessage ()
  {
  } // ctor

  public WireMessage (String _messageId, String _senderId, String _recipientId, long _timestamp, String _nonce, String _ciphertext)
  {
    messageId = _messageId;
    senderId = _senderId;
    recipientId = _recipientId;
    timestamp = _timestamp;
    nonce = _nonce;
    ciphertext = _ciphertext;
  } // ctor

} // class WireMessage
