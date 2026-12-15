package DirectTalkIDL;


public final class PeerInfoHolder implements org.omg.CORBA.portable.Streamable
{
  public DirectTalkIDL.PeerInfo value = null;

  public PeerInfoHolder ()
  {
  }

  public PeerInfoHolder (DirectTalkIDL.PeerInfo initialValue)
  {
    value = initialValue;
  }

  public void _read (org.omg.CORBA.portable.InputStream i)
  {
    value = DirectTalkIDL.PeerInfoHelper.read (i);
  }

  public void _write (org.omg.CORBA.portable.OutputStream o)
  {
    DirectTalkIDL.PeerInfoHelper.write (o, value);
  }

  public org.omg.CORBA.TypeCode _type ()
  {
    return DirectTalkIDL.PeerInfoHelper.type ();
  }

}
