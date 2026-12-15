package DirectTalkIDL;


public final class WireMessageHolder implements org.omg.CORBA.portable.Streamable
{
  public DirectTalkIDL.WireMessage value = null;

  public WireMessageHolder ()
  {
  }

  public WireMessageHolder (DirectTalkIDL.WireMessage initialValue)
  {
    value = initialValue;
  }

  public void _read (org.omg.CORBA.portable.InputStream i)
  {
    value = DirectTalkIDL.WireMessageHelper.read (i);
  }

  public void _write (org.omg.CORBA.portable.OutputStream o)
  {
    DirectTalkIDL.WireMessageHelper.write (o, value);
  }

  public org.omg.CORBA.TypeCode _type ()
  {
    return DirectTalkIDL.WireMessageHelper.type ();
  }

}
