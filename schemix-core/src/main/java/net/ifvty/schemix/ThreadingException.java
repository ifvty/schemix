package net.ifvty.schemix;

/** An operation was attempted on a thread where it is unsafe (e.g. blocking IO or a sync world edit). */
public class ThreadingException extends SchemixException {
    private static final long serialVersionUID = 1L;
    public ThreadingException(String message) { super(message); }
    public ThreadingException(String message, Throwable cause) { super(message, cause); }
}
