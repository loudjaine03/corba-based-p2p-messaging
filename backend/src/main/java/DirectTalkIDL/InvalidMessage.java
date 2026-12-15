package DirectTalkIDL;



*// DirectTalkIDL/InvalidMessage.java .


public final class InvalidMessage extends org.omg.CORBA.UserException
{
  public String reason = null;

  public InvalidMessage ()
  {
    super(InvalidMessageHelper.id());
  } // ctor

  public InvalidMessage (String _reason)
  {
    super(InvalidMessageHelper.id());
    reason = _reason;
  } // ctor


  public InvalidMessage (String $reason, String _reason)
  {
    super(InvalidMessageHelper.id() + "  " + $reason);
    reason = _reason;
  } // ctor

} // class InvalidMessage
