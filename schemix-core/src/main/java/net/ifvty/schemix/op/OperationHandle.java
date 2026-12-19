package net.ifvty.schemix.op;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Tracks a running operation. Obtain one from any builder's {@code execute()}.
 *
 * <p><b>Progress</b> is stage based (validate, prepare, snapshot, apply, flush), not per block:
 * WorldEdit exposes no reliable per-block progress. <b>Cancellation</b> is honoured until the apply
 * stage begins (the point of no return); a half-applied edit is never abandoned silently.
 */
public interface OperationHandle<T> {
    /** The result future. Completes exceptionally with {@link net.ifvty.schemix.OperationFailedException} or is cancelled. */
    CompletableFuture<T> future();

    OperationState state();

    /** @return coarse completion fraction in [0, 1] */
    double progress();

    /** @return the current stage name, e.g. "apply" */
    String stage();

    /**
     * Requests cancellation.
     * @return true if the operation was (or will be) cancelled; false if it already finished or passed the point of no return
     */
    boolean cancel();

    /** Blocks until done. Never call from the main thread for world edits. */
    T join();

    /** Callback invoked (on the executing thread) when the stage or progress changes. */
    OperationHandle<T> onProgress(Consumer<OperationHandle<T>> listener);
}
