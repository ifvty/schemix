package net.ifvty.schemix;

import net.ifvty.schemix.backend.EditBackend;
import net.ifvty.schemix.backend.MainThreadScheduler;
import net.ifvty.schemix.op.*;

import java.util.Objects;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runtime state shared by all operations: configuration, backend, scheduler and worker pool.
 * Normally managed through {@link Schemix}; it can also be created and passed around explicitly.
 */
public final class SchemixContext implements AutoCloseable {
    private final SchemixConfig config;
    private final EditBackend backend;
    private final MainThreadScheduler scheduler;
    private final ThreadPoolExecutor executor;

    SchemixContext(SchemixConfig config, MainThreadScheduler scheduler, EditBackend backend) {
        this.config = Objects.requireNonNull(config, "config");
        this.backend = Objects.requireNonNull(backend, "backend");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        AtomicInteger n = new AtomicInteger();
        ThreadFactory tf = r -> {
            Thread t = new Thread(r, "Schemix-Worker-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
        this.executor = new ThreadPoolExecutor(config.asyncThreads(), config.asyncThreads(), 30L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(config.queueCapacity()), tf, new ThreadPoolExecutor.AbortPolicy());
        this.executor.allowCoreThreadTimeOut(true);
    }

    public static SchemixContext create(SchemixConfig config, MainThreadScheduler scheduler, EditBackend backend) {
        return new SchemixContext(config, scheduler, backend);
    }

    public SchemixConfig config() { return config; }
    public EditBackend backend() { return backend; }
    public MainThreadScheduler scheduler() { return scheduler; }

    /** Runs blocking IO / CPU work on the worker pool. */
    public <T> OperationHandle<T> submitIo(Task<T> task) { return submit(ExecutionMode.ASYNC, false, task); }

    /**
     * Schedules a task.
     * @param touchesWorld true if the task modifies a live world; such tasks run on a worker only when the backend is thread-safe (FAWE),
     *                     otherwise on the main thread
     */
    public <T> TaskHandle<T> submit(ExecutionMode mode, boolean touchesWorld, Task<T> task) {
        Objects.requireNonNull(mode, "mode");
        TaskHandle<T> handle = new TaskHandle<>(task);
        boolean needsMain = touchesWorld && !backend.supportsAsyncWorldEdits();
        if (mode == ExecutionMode.SYNC) {
            if (needsMain && !scheduler.isPrimaryThread()) {
                throw new ThreadingException("Synchronous world edits with " + backend.name()
                        + " must be started from the main thread; use async() instead");
            }
            handle.run();
            return handle;
        }
        try {
            if (needsMain) scheduler.runSync(handle); else executor.execute(handle);
        } catch (RejectedExecutionException e) {
            SchemixException ex = new SchemixException("Schemix task queue is full or shut down (capacity " + config.queueCapacity() + ")", e);
            handle.failScheduling(ex);
            throw ex;
        }
        return handle;
    }

    /** Guards blocking file IO against running on the server thread. */
    public void checkBlockingIoAllowed(String what) {
        if (!config.allowMainThreadIo() && scheduler.isPrimaryThread()) {
            throw new ThreadingException(what + " performs blocking file IO and may not run on the main thread; use the async variant");
        }
    }

    public void checkVolume(long volume) {
        if (volume > config.maxVolume()) {
            throw new IllegalArgumentException("Operation volume " + volume + " exceeds the configured maximum of " + config.maxVolume());
        }
    }

    /** Stops accepting work, cancels queued worker tasks, and lets running tasks finish. */
    @Override
    public void close() {
        executor.shutdown();
        java.util.List<Runnable> pending = new java.util.ArrayList<>();
        executor.getQueue().drainTo(pending);
        for (Runnable task : pending) {
            if (task instanceof TaskHandle<?> handle) handle.cancel();
        }
    }

    public boolean isShutdown() { return executor.isShutdown(); }
}
