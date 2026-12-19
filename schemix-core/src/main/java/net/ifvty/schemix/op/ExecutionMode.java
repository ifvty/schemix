package net.ifvty.schemix.op;

/** How an operation is scheduled. */
public enum ExecutionMode {
    /** Off the caller's thread (default). With plain WorldEdit the world-touching part runs on the main thread. */
    ASYNC,
    /** On the calling thread, completing before {@code execute()} returns. */
    SYNC
}
