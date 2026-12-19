package net.ifvty.schemix;

import net.ifvty.schemix.backend.Backends;
import net.ifvty.schemix.backend.EditBackend;
import net.ifvty.schemix.backend.MainThreadScheduler;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Global entry point. Call {@link #init} once on startup (the Bukkit module does it for you) and
 * {@link #shutdown()} on disable. All static factories such as {@link Schematic#load} use this context.
 */
public final class Schemix {
    private static final AtomicReference<SchemixContext> CONTEXT = new AtomicReference<>();

    private Schemix() { }

    /** Initialises with auto-detected backend (FAWE if running, otherwise WorldEdit). */
    public static SchemixContext init(SchemixConfig config, MainThreadScheduler scheduler) {
        return init(config, scheduler, Backends.detect());
    }

    public static SchemixContext init(SchemixConfig config, MainThreadScheduler scheduler, EditBackend backend) {
        SchemixContext ctx = SchemixContext.create(config, scheduler, backend);
        SchemixContext old = CONTEXT.getAndSet(ctx);
        if (old != null) old.close();
        return ctx;
    }

    /** @throws IllegalStateException if {@link #init} has not been called */
    public static SchemixContext context() {
        SchemixContext c = CONTEXT.get();
        if (c == null) throw new IllegalStateException("Schemix is not initialised; call Schemix.init(...) first (or enable the Schemix bootstrap)");
        return c;
    }

    public static boolean isInitialised() { return CONTEXT.get() != null; }

    public static void shutdown() {
        SchemixContext c = CONTEXT.getAndSet(null);
        if (c != null) c.close();
    }
}
