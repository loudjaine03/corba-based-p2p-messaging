package DirectTalkIDL;


public final class PeerServiceHolder implements org.omg.CORBA.portable.Streamable
{
  public DirectTalkIDL.PeerService value = null;

  public PeerServiceHolder ()
  {
  }

  public PeerServiceHolder (DirectTalkIDL.PeerService initialValue)
  {
    value = initialValue;
  }

  public void _read (org.omg.CORBA.portable.InputStream i)
  {
    value = DirectTalkIDL.PeerServiceHelper.read (i);
  }

  public void _write (org.omg.CORBA.portable.OutputStream o)
  {
    DirectTalkIDL.PeerServiceHelper.write (o, value);
  }

  public org.omg.CORBA.TypeCode _type ()
  {
    return DirectTalkIDL.PeerServiceHelper.type ();
  }

}
