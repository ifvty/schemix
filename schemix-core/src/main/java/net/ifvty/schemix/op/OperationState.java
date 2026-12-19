package net.ifvty.schemix.op;

/** Lifecycle of an {@link OperationHandle}. */
public enum OperationState {
    QUEUED, RUNNING, COMPLETED, FAILED, CANCELLED;

    public boolean isDone() { return this == COMPLETED || this == FAILED || this == CANCELLED; }
}
