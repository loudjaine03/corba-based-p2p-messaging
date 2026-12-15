package DirectTalkIDL;



public final class NotAuthorized extends org.omg.CORBA.UserException
{
  public String reason = null;

  public NotAuthorized ()
  {
    super(NotAuthorizedHelper.id());
  } // ctor

  public NotAuthorized (String _reason)
  {
    super(NotAuthorizedHelper.id());
    reason = _reason;
  } // ctor


  public NotAuthorized (String $reason, String _reason)
  {
    super(NotAuthorizedHelper.id() + "  " + $reason);
    reason = _reason;
  } // ctor

} // class NotAuthorized
