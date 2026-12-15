package DirectTalkIDL;


abstract public class PeerStatusHelper
{
  private static String  _id = "IDL:DirectTalkIDL/PeerStatus:1.0";

  public static void insert (org.omg.CORBA.Any a, DirectTalkIDL.PeerStatus that)
  {
    org.omg.CORBA.portable.OutputStream out = a.create_output_stream ();
    a.type (type ());
    write (out, that);
    a.read_value (out.create_input_stream (), type ());
  }

  public static DirectTalkIDL.PeerStatus extract (org.omg.CORBA.Any a)
  {
    return read (a.create_input_stream ());
  }

  private static org.omg.CORBA.TypeCode __typeCode = null;
  synchronized public static org.omg.CORBA.TypeCode type ()
  {
    if (__typeCode == null)
    {
      __typeCode = org.omg.CORBA.ORB.init ().create_enum_tc (DirectTalkIDL.PeerStatusHelper.id (), "PeerStatus", new String[] { "ONLINE", "AWAY", "OFFLINE"} );
    }
    return __typeCode;
  }

  public static String id ()
  {
    return _id;
  }

  public static DirectTalkIDL.PeerStatus read (org.omg.CORBA.portable.InputStream istream)
  {
    return DirectTalkIDL.PeerStatus.from_int (istream.read_long ());
  }

  public static void write (org.omg.CORBA.portable.OutputStream ostream, DirectTalkIDL.PeerStatus value)
  {
    ostream.write_long (value.value ());
  }

}
