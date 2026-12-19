package net.ifvty.schemix;

/** An edit operation failed while running; may carry rollback information. */
public class OperationFailedException extends SchemixException {
    private static final long serialVersionUID = 1L;
    public OperationFailedException(String message) { super(message); }
    public OperationFailedException(String message, Throwable cause) { super(message, cause); }
}
