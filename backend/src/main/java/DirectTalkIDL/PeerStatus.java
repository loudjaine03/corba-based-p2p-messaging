package DirectTalkIDL;




public class PeerStatus implements org.omg.CORBA.portable.IDLEntity
{
  private        int __value;
  private static int __size = 3;
  private static DirectTalkIDL.PeerStatus[] __array = new DirectTalkIDL.PeerStatus [__size];

  public static final int _ONLINE = 0;
  public static final DirectTalkIDL.PeerStatus ONLINE = new DirectTalkIDL.PeerStatus(_ONLINE);
  public static final int _AWAY = 1;
  public static final DirectTalkIDL.PeerStatus AWAY = new DirectTalkIDL.PeerStatus(_AWAY);
  public static final int _OFFLINE = 2;
  public static final DirectTalkIDL.PeerStatus OFFLINE = new DirectTalkIDL.PeerStatus(_OFFLINE);

  public int value ()
  {
    return __value;
  }

  public static DirectTalkIDL.PeerStatus from_int (int value)
  {
    if (value >= 0 && value < __size)
      return __array[value];
    else
      throw new org.omg.CORBA.BAD_PARAM ();
  }

  protected PeerStatus (int value)
  {
    __value = value;
    __array[__value] = this;
  }
} // class PeerStatus
