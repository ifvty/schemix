package net.ifvty.schemix.op;

/** Passed to the body of every operation so it can report progress and honour cancellation. */
public interface TaskContext {
    /** @throws OperationCancelledException if cancellation was requested and is still allowed */
    void checkCancelled();

    void stage(String name, double progress);

    /** After this call the operation can no longer be cancelled. */
    void pointOfNoReturn();
}
