package DirectTalkIDL;



public final class PeerStatusHolder implements org.omg.CORBA.portable.Streamable
{
  public DirectTalkIDL.PeerStatus value = null;

  public PeerStatusHolder ()
  {
  }

  public PeerStatusHolder (DirectTalkIDL.PeerStatus initialValue)
  {
    value = initialValue;
  }

  public void _read (org.omg.CORBA.portable.InputStream i)
  {
    value = DirectTalkIDL.PeerStatusHelper.read (i);
  }

  public void _write (org.omg.CORBA.portable.OutputStream o)
  {
    DirectTalkIDL.PeerStatusHelper.write (o, value);
  }

  public org.omg.CORBA.TypeCode _type ()
  {
    return DirectTalkIDL.PeerStatusHelper.type ();
  }

}
