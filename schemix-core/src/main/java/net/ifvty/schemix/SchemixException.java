package net.ifvty.schemix;

/** Base class of every unchecked exception thrown by Schemix. */
public class SchemixException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    public SchemixException(String message) { super(message); }
    public SchemixException(String message, Throwable cause) { super(message, cause); }
}
