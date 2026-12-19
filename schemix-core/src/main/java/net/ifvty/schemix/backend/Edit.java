package net.ifvty.schemix.backend;

import com.sk89q.worldedit.extent.Extent;

/** An open editing context. {@link #close()} flushes all pending changes into the world. */
public interface Edit extends AutoCloseable {
    Extent extent();

    /** Commits: flushes pending changes into the world / swaps the result into the schematic. */
    @Override
    void close();

    /** Called instead of {@link #close()} when the operation failed. Defaults to committing what was applied. */
    default void abort() { close(); }

    /** Wraps an extent that needs no flushing (clipboards, in-memory targets). */
    static Edit direct(Extent extent) {
        return new Edit() {
            @Override public Extent extent() { return extent; }
            @Override public void close() { }
        };
    }
}
