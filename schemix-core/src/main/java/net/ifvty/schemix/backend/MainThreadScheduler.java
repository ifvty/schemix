package net.ifvty.schemix.backend;

/** Bridge to the server's main thread. Implemented by the platform module (e.g. Bukkit). */
public interface MainThreadScheduler {
    /** @return true if the calling thread is the server's main thread */
    boolean isPrimaryThread();

    /** Runs the task on the main thread as soon as possible; must not block the caller. */
    void runSync(Runnable task);
}
