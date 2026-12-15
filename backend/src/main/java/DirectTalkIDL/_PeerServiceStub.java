package DirectTalkIDL;


/**
 DirectTalkIDL/_PeerServiceStub.java .

*/

public class _PeerServiceStub extends org.omg.CORBA.portable.ObjectImpl implements DirectTalkIDL.PeerService
{


  // Who are you? 
  public DirectTalkIDL.PeerInfo getPeerInfo ()
  {
            org.omg.CORBA.portable.InputStream $in = null;
            try {
                org.omg.CORBA.portable.OutputStream $out = _request ("getPeerInfo", true);
                $in = _invoke ($out);
                DirectTalkIDL.PeerInfo $result = DirectTalkIDL.PeerInfoHelper.read ($in);
                return $result;
            } catch (org.omg.CORBA.portable.ApplicationException $ex) {
                $in = $ex.getInputStream ();
                String _id = $ex.getId ();
                throw new org.omg.CORBA.MARSHAL (_id);
            } catch (org.omg.CORBA.portable.RemarshalException $rm) {
                return getPeerInfo (        );
            } finally {
                _releaseReply ($in);
            }
  } // getPeerInfo


  //Introduce myself and receive your identity in return.        Both sides pin each other's public key (trust on first use). */
  public DirectTalkIDL.PeerInfo handshake (DirectTalkIDL.PeerInfo caller) throws DirectTalkIDL.NotAuthorized, DirectTalkIDL.InvalidMessage
  {
            org.omg.CORBA.portable.InputStream $in = null;
            try {
                org.omg.CORBA.portable.OutputStream $out = _request ("handshake", true);
                DirectTalkIDL.PeerInfoHelper.write ($out, caller);
                $in = _invoke ($out);
                DirectTalkIDL.PeerInfo $result = DirectTalkIDL.PeerInfoHelper.read ($in);
                return $result;
            } catch (org.omg.CORBA.portable.ApplicationException $ex) {
                $in = $ex.getInputStream ();
                String _id = $ex.getId ();
                if (_id.equals ("IDL:DirectTalkIDL/NotAuthorized:1.0"))
                    throw DirectTalkIDL.NotAuthorizedHelper.read ($in);
                else if (_id.equals ("IDL:DirectTalkIDL/InvalidMessage:1.0"))
                    throw DirectTalkIDL.InvalidMessageHelper.read ($in);
                else
                    throw new org.omg.CORBA.MARSHAL (_id);
            } catch (org.omg.CORBA.portable.RemarshalException $rm) {
                return handshake (caller        );
            } finally {
                _releaseReply ($in);
            }
  } // handshake


  /* Deliver one encrypted message. Returns true when the recipient
             has stored it (delivery acknowledgement). Duplicate messageIds
             are acknowledged again but not stored twice. */
  public boolean sendMessage (DirectTalkIDL.WireMessage msg) throws DirectTalkIDL.InvalidMessage, DirectTalkIDL.NotAuthorized
  {
            org.omg.CORBA.portable.InputStream $in = null;
            try {
                org.omg.CORBA.portable.OutputStream $out = _request ("sendMessage", true);
                DirectTalkIDL.WireMessageHelper.write ($out, msg);
                $in = _invoke ($out);
                boolean $result = $in.read_boolean ();
                return $result;
            } catch (org.omg.CORBA.portable.ApplicationException $ex) {
                $in = $ex.getInputStream ();
                String _id = $ex.getId ();
                if (_id.equals ("IDL:DirectTalkIDL/InvalidMessage:1.0"))
                    throw DirectTalkIDL.InvalidMessageHelper.read ($in);
                else if (_id.equals ("IDL:DirectTalkIDL/NotAuthorized:1.0"))
                    throw DirectTalkIDL.NotAuthorizedHelper.read ($in);
                else
                    throw new org.omg.CORBA.MARSHAL (_id);
            } catch (org.omg.CORBA.portable.RemarshalException $rm) {
                return sendMessage (msg        );
            } finally {
                _releaseReply ($in);
            }
  } // sendMessage


  /* Presence notification (e.g. OFFLINE sent on shutdown). Oneway: the caller does not wait for an answer. */
  public void notifyPeerStatus (String peerId, DirectTalkIDL.PeerStatus status)
  {
            org.omg.CORBA.portable.InputStream $in = null;
            try {
                org.omg.CORBA.portable.OutputStream $out = _request ("notifyPeerStatus", false);
                $out.write_string (peerId);
                DirectTalkIDL.PeerStatusHelper.write ($out, status);
                $in = _invoke ($out);
                return;
            } catch (org.omg.CORBA.portable.ApplicationException $ex) {
                $in = $ex.getInputStream ();
                String _id = $ex.getId ();
                throw new org.omg.CORBA.MARSHAL (_id);
            } catch (org.omg.CORBA.portable.RemarshalException $rm) {
                notifyPeerStatus (peerId, status        );
            } finally {
                _releaseReply ($in);
            }
  } // notifyPeerStatus


  /* Liveness check used by the heartbeat thread. */
  public boolean ping ()
  {
            org.omg.CORBA.portable.InputStream $in = null;
            try {
                org.omg.CORBA.portable.OutputStream $out = _request ("ping", true);
                $in = _invoke ($out);
                boolean $result = $in.read_boolean ();
                return $result;
            } catch (org.omg.CORBA.portable.ApplicationException $ex) {
                $in = $ex.getInputStream ();
                String _id = $ex.getId ();
                throw new org.omg.CORBA.MARSHAL (_id);
            } catch (org.omg.CORBA.portable.RemarshalException $rm) {
                return ping (        );
            } finally {
                _releaseReply ($in);
            }
  } // ping

  // Type-specific CORBA::Object operations
  private static String[] __ids = {
    "IDL:DirectTalkIDL/PeerService:1.0"};

  public String[] _ids ()
  {
    return (String[])__ids.clone ();
  }

  private void readObject (java.io.ObjectInputStream s) throws java.io.IOException
  {
     String str = s.readUTF ();
     com.sun.corba.se.impl.orbutil.IORCheckImpl.check(str, "DirectTalkIDL._PeerServiceStub");
     String[] args = null;
     java.util.Properties props = null;
     org.omg.CORBA.ORB orb = org.omg.CORBA.ORB.init (args, props);
   try {
     org.omg.CORBA.Object obj = orb.string_to_object (str);
     org.omg.CORBA.portable.Delegate delegate = ((org.omg.CORBA.portable.ObjectImpl) obj)._get_delegate ();
     _set_delegate (delegate);
   } finally {
     orb.destroy() ;
   }
  }

  private void writeObject (java.io.ObjectOutputStream s) throws java.io.IOException
  {
     String[] args = null;
     java.util.Properties props = null;
     org.omg.CORBA.ORB orb = org.omg.CORBA.ORB.init (args, props);
   try {
     String str = orb.object_to_string (this);
     s.writeUTF (str);
   } finally {
     orb.destroy() ;
   }
  }
} // class _PeerServiceStub
