package DirectTalkIDL;



public final class NotAuthorizedHolder implements org.omg.CORBA.portable.Streamable
{
  public DirectTalkIDL.NotAuthorized value = null;

  public NotAuthorizedHolder ()
  {
  }

  public NotAuthorizedHolder (DirectTalkIDL.NotAuthorized initialValue)
  {
    value = initialValue;
  }

  public void _read (org.omg.CORBA.portable.InputStream i)
  {
    value = DirectTalkIDL.NotAuthorizedHelper.read (i);
  }

  public void _write (org.omg.CORBA.portable.OutputStream o)
  {
    DirectTalkIDL.NotAuthorizedHelper.write (o, value);
  }

  public org.omg.CORBA.TypeCode _type ()
  {
    return DirectTalkIDL.NotAuthorizedHelper.type ();
  }

}
