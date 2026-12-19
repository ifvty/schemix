package net.ifvty.schemix;

import java.time.Duration;
import java.util.Optional;

/** Outcome of a completed edit. */
public final class EditResult {
    private final long volume;
    private final Duration elapsed;
    private final UndoHandle undo;

    public EditResult(long volume, Duration elapsed, UndoHandle undo) {
        this.volume = volume;
        this.elapsed = elapsed;
        this.undo = undo;
    }

    /** Number of block positions the operation covered (not the number of blocks that actually changed). */
    public long volume() { return volume; }
    public Duration elapsed() { return elapsed; }
    /** Present only if the operation was run with {@code undoable()}. Close it when no longer needed to free memory. */
    public Optional<UndoHandle> undo() { return Optional.ofNullable(undo); }

    @Override public String toString() { return "EditResult[volume=" + volume + ", elapsed=" + elapsed.toMillis() + "ms, undo=" + (undo != null) + "]"; }
}
