package net.ifvty.schemix.op;

import net.ifvty.schemix.SchemixContext;

import java.util.Objects;

/**
 * Common base of all operation builders. Operations run {@link ExecutionMode#ASYNC} by default
 * so that nothing blocks the caller unless {@link #sync()} is requested explicitly.
 */
public abstract class OpBuilder<B extends OpBuilder<B, T>, T> {
    protected ExecutionMode mode = ExecutionMode.ASYNC;
    protected SchemixContext ctx;
    protected boolean undoable;

    protected OpBuilder(SchemixContext ctx) { this.ctx = Objects.requireNonNull(ctx, "context"); }

    protected abstract B self();

    /** Run off the calling thread (default). */
    public B async() { this.mode = ExecutionMode.ASYNC; return self(); }
    /** Run on the calling thread; {@code execute()} returns an already-finished handle. */
    public B sync() { this.mode = ExecutionMode.SYNC; return self(); }
    public B mode(ExecutionMode mode) { this.mode = Objects.requireNonNull(mode, "mode"); return self(); }
    /** Use a specific context instead of the global one. */
    public B using(SchemixContext ctx) { this.ctx = Objects.requireNonNull(ctx, "context"); return self(); }
    /**
     * Take block snapshots before applying so the result can be undone and a failed edit is rolled back automatically.
     * Costs memory proportional to the edited volume.
     */
    public B undoable() { this.undoable = true; return self(); }
    public B undoable(boolean undoable) { this.undoable = undoable; return self(); }

    /** Validates inputs (throwing immediately on bad input), then schedules the operation. */
    public abstract OperationHandle<T> execute();
}
