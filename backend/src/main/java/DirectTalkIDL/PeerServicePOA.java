package DirectTalkIDL;


public abstract class PeerServicePOA extends org.omg.PortableServer.Servant
 implements DirectTalkIDL.PeerServiceOperations, org.omg.CORBA.portable.InvokeHandler
{

  // Constructors

  private static java.util.Hashtable _methods = new java.util.Hashtable ();
  static
  {
    _methods.put ("getPeerInfo", new java.lang.Integer (0));
    _methods.put ("handshake", new java.lang.Integer (1));
    _methods.put ("sendMessage", new java.lang.Integer (2));
    _methods.put ("notifyPeerStatus", new java.lang.Integer (3));
    _methods.put ("ping", new java.lang.Integer (4));
  }

  public org.omg.CORBA.portable.OutputStream _invoke (String $method,
                                org.omg.CORBA.portable.InputStream in,
                                org.omg.CORBA.portable.ResponseHandler $rh)
  {
    org.omg.CORBA.portable.OutputStream out = null;
    java.lang.Integer __method = (java.lang.Integer)_methods.get ($method);
    if (__method == null)
      throw new org.omg.CORBA.BAD_OPERATION (0, org.omg.CORBA.CompletionStatus.COMPLETED_MAYBE);

    switch (__method.intValue ())
    {

  /* Who are you? */
       case 0:  // DirectTalkIDL/PeerService/getPeerInfo
       {
         DirectTalkIDL.PeerInfo $result = null;
         $result = this.getPeerInfo ();
         out = $rh.createReply();
         DirectTalkIDL.PeerInfoHelper.write (out, $result);
         break;
       }


  /* Introduce myself and receive your identity in return.
             Both sides pin each other's public key (trust on first use). */
       case 1:  // DirectTalkIDL/PeerService/handshake
       {
         try {
           DirectTalkIDL.PeerInfo caller = DirectTalkIDL.PeerInfoHelper.read (in);
           DirectTalkIDL.PeerInfo $result = null;
           $result = this.handshake (caller);
           out = $rh.createReply();
           DirectTalkIDL.PeerInfoHelper.write (out, $result);
         } catch (DirectTalkIDL.NotAuthorized $ex) {
           out = $rh.createExceptionReply ();
           DirectTalkIDL.NotAuthorizedHelper.write (out, $ex);
         } catch (DirectTalkIDL.InvalidMessage $ex) {
           out = $rh.createExceptionReply ();
           DirectTalkIDL.InvalidMessageHelper.write (out, $ex);
         }
         break;
       }


  /* Deliver one encrypted message. Returns true when the recipient
             has stored it (delivery acknowledgement). Duplicate messageIds
             are acknowledged again but not stored twice. */
       case 2:  // DirectTalkIDL/PeerService/sendMessage
       {
         try {
           DirectTalkIDL.WireMessage msg = DirectTalkIDL.WireMessageHelper.read (in);
           boolean $result = false;
           $result = this.sendMessage (msg);
           out = $rh.createReply();
           out.write_boolean ($result);
         } catch (DirectTalkIDL.InvalidMessage $ex) {
           out = $rh.createExceptionReply ();
           DirectTalkIDL.InvalidMessageHelper.write (out, $ex);
         } catch (DirectTalkIDL.NotAuthorized $ex) {
           out = $rh.createExceptionReply ();
           DirectTalkIDL.NotAuthorizedHelper.write (out, $ex);
         }
         break;
       }


  /* Presence notification (e.g. OFFLINE sent on shutdown). Oneway: the
             caller does not wait for an answer. */
       case 3:  // DirectTalkIDL/PeerService/notifyPeerStatus
       {
         String peerId = in.read_string ();
         DirectTalkIDL.PeerStatus status = DirectTalkIDL.PeerStatusHelper.read (in);
         this.notifyPeerStatus (peerId, status);
         out = $rh.createReply();
         break;
       }


  /* Liveness check used by the heartbeat thread. */
       case 4:  // DirectTalkIDL/PeerService/ping
       {
         boolean $result = false;
         $result = this.ping ();
         out = $rh.createReply();
         out.write_boolean ($result);
         break;
       }

       default:
         throw new org.omg.CORBA.BAD_OPERATION (0, org.omg.CORBA.CompletionStatus.COMPLETED_MAYBE);
    }

    return out;
  } // _invoke

  // Type-specific CORBA::Object operations
  private static String[] __ids = {
    "IDL:DirectTalkIDL/PeerService:1.0"};

  public String[] _all_interfaces (org.omg.PortableServer.POA poa, byte[] objectId)
  {
    return (String[])__ids.clone ();
  }

  public PeerService _this() 
  {
    return PeerServiceHelper.narrow(
    super._this_object());
  }

  public PeerService _this(org.omg.CORBA.ORB orb) 
  {
    return PeerServiceHelper.narrow(
    super._this_object(orb));
  }


} // class PeerServicePOA
