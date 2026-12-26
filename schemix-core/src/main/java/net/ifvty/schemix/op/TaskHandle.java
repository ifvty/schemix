package net.ifvty.schemix.op;

import net.ifvty.schemix.OperationFailedException;
import net.ifvty.schemix.SchemixException;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/** Default {@link OperationHandle} implementation; also the {@link TaskContext} given to the body. */
public final class TaskHandle<T> implements OperationHandle<T>, TaskContext, Runnable {
    private final Task<T> task;
    private final CompletableFuture<T> future = new CompletableFuture<>();
    private final AtomicReference<OperationState> state = new AtomicReference<>(OperationState.QUEUED);
    private final AtomicBoolean cancelRequested = new AtomicBoolean();
    private final AtomicBoolean pastPointOfNoReturn = new AtomicBoolean();
    private final CopyOnWriteArrayList<Consumer<OperationHandle<T>>> listeners = new CopyOnWriteArrayList<>();
    private volatile String stage = "queued";
    private volatile double progress;

    public TaskHandle(Task<T> task) { this.task = task; }

    @Override public CompletableFuture<T> future() { return future; }
    @Override public OperationState state() { return state.get(); }
    @Override public double progress() { return progress; }
    @Override public String stage() { return stage; }

    @Override
    public synchronized boolean cancel() {
        if (state.get().isDone() || pastPointOfNoReturn.get()) return false;
        if (state.compareAndSet(OperationState.QUEUED, OperationState.CANCELLED)) {
            future.cancel(false);
            fire();
            return true;
        }
        cancelRequested.set(true);
        // re-check: the body may have crossed the point of no return meanwhile
        if (pastPointOfNoReturn.get()) { cancelRequested.set(false); return false; }
        return true;
    }

    @Override
    public T join() {
        try {
            return future.join();
        } catch (CompletionException e) {
            Throwable c = e.getCause();
            if (c instanceof RuntimeException) throw (RuntimeException) c;
            throw new SchemixException("Operation failed", c);
        }
    }

    @Override
    public OperationHandle<T> onProgress(Consumer<OperationHandle<T>> listener) {
        listeners.add(java.util.Objects.requireNonNull(listener));
        return this;
    }

    // ---- TaskContext ----
    @Override
    public void checkCancelled() {
        if (cancelRequested.get() && !pastPointOfNoReturn.get()) throw new OperationCancelledException("Operation cancelled");
    }

    @Override
    public void stage(String name, double fraction) {
        this.stage = name;
        this.progress = Math.max(0d, Math.min(1d, fraction));
        fire();
    }

    @Override
    public synchronized void pointOfNoReturn() {
        checkCancelled();
        pastPointOfNoReturn.set(true);
    }

    // ---- Runnable ----
    @Override
    public void run() {
        if (!state.compareAndSet(OperationState.QUEUED, OperationState.RUNNING)) return; // cancelled while queued
        try {
            T result = task.run(this);
            finish(OperationState.COMPLETED, "done", 1d);
            future.complete(result);
        } catch (OperationCancelledException e) {
            finish(OperationState.CANCELLED, "cancelled", progress);
            future.cancel(false);
        } catch (Throwable t) {
            finish(OperationState.FAILED, "failed", progress);
            future.completeExceptionally(t instanceof SchemixException ? t : new OperationFailedException("Operation failed: " + t, t));
            if (t instanceof Error && !(t instanceof StackOverflowError)) throw (Error) t;
        }
    }

    /** Used when the task could not even be scheduled. */
    public void failScheduling(Throwable t) {
        if (state.compareAndSet(OperationState.QUEUED, OperationState.FAILED)) {
            future.completeExceptionally(t);
            fire();
        }
    }

    private void finish(OperationState s, String stageName, double p) {
        state.set(s);
        this.stage = stageName;
        this.progress = p;
        fire();
    }

    private void fire() {
        for (Consumer<OperationHandle<T>> l : listeners) {
            try { l.accept(this); } catch (RuntimeException ignored) { /* a listener must not break the operation */ }
        }
    }
}
