package net.ifvty.schemix.op;

import java.util.concurrent.CancellationException;

/** Thrown inside a running operation when cancellation was requested before the point of no return. */
public class OperationCancelledException extends CancellationException {
    private static final long serialVersionUID = 1L;
    public OperationCancelledException(String message) { super(message); }
}
