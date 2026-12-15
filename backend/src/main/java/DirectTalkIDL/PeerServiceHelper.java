package DirectTalkIDL;




abstract public class PeerServiceHelper
{
  private static String  _id = "IDL:DirectTalkIDL/PeerService:1.0";

  public static void insert (org.omg.CORBA.Any a, DirectTalkIDL.PeerService that)
  {
    org.omg.CORBA.portable.OutputStream out = a.create_output_stream ();
    a.type (type ());
    write (out, that);
    a.read_value (out.create_input_stream (), type ());
  }

  public static DirectTalkIDL.PeerService extract (org.omg.CORBA.Any a)
  {
    return read (a.create_input_stream ());
  }

  private static org.omg.CORBA.TypeCode __typeCode = null;
  synchronized public static org.omg.CORBA.TypeCode type ()
  {
    if (__typeCode == null)
    {
      __typeCode = org.omg.CORBA.ORB.init ().create_interface_tc (DirectTalkIDL.PeerServiceHelper.id (), "PeerService");
    }
    return __typeCode;
  }

  public static String id ()
  {
    return _id;
  }

  public static DirectTalkIDL.PeerService read (org.omg.CORBA.portable.InputStream istream)
  {
    return narrow (istream.read_Object (_PeerServiceStub.class));
  }

  public static void write (org.omg.CORBA.portable.OutputStream ostream, DirectTalkIDL.PeerService value)
  {
    ostream.write_Object ((org.omg.CORBA.Object) value);
  }

  public static DirectTalkIDL.PeerService narrow (org.omg.CORBA.Object obj)
  {
    if (obj == null)
      return null;
    else if (obj instanceof DirectTalkIDL.PeerService)
      return (DirectTalkIDL.PeerService)obj;
    else if (!obj._is_a (id ()))
      throw new org.omg.CORBA.BAD_PARAM ();
    else
    {
      org.omg.CORBA.portable.Delegate delegate = ((org.omg.CORBA.portable.ObjectImpl)obj)._get_delegate ();
      DirectTalkIDL._PeerServiceStub stub = new DirectTalkIDL._PeerServiceStub ();
      stub._set_delegate(delegate);
      return stub;
    }
  }

  public static DirectTalkIDL.PeerService unchecked_narrow (org.omg.CORBA.Object obj)
  {
    if (obj == null)
      return null;
    else if (obj instanceof DirectTalkIDL.PeerService)
      return (DirectTalkIDL.PeerService)obj;
    else
    {
      org.omg.CORBA.portable.Delegate delegate = ((org.omg.CORBA.portable.ObjectImpl)obj)._get_delegate ();
      DirectTalkIDL._PeerServiceStub stub = new DirectTalkIDL._PeerServiceStub ();
      stub._set_delegate(delegate);
      return stub;
    }
  }

}
