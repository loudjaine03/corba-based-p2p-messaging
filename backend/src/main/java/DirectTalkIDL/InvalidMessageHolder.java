package DirectTalkIDL;


public final class InvalidMessageHolder implements org.omg.CORBA.portable.Streamable
{
  public DirectTalkIDL.InvalidMessage value = null;

  public InvalidMessageHolder ()
  {
  }

  public InvalidMessageHolder (DirectTalkIDL.InvalidMessage initialValue)
  {
    value = initialValue;
  }

  public void _read (org.omg.CORBA.portable.InputStream i)
  {
    value = DirectTalkIDL.InvalidMessageHelper.read (i);
  }

  public void _write (org.omg.CORBA.portable.OutputStream o)
  {
    DirectTalkIDL.InvalidMessageHelper.write (o, value);
  }

  public org.omg.CORBA.TypeCode _type ()
  {
    return DirectTalkIDL.InvalidMessageHelper.type ();
  }

}
