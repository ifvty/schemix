package net.ifvty.schemix;

import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.math.transform.AffineTransform;
import com.sk89q.worldedit.regions.CuboidRegion;
import net.ifvty.schemix.backend.Edit;
import net.ifvty.schemix.internal.Engine;
import net.ifvty.schemix.op.ExecutionMode;
import net.ifvty.schemix.op.OperationHandle;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Undo/redo for one edit, backed by block snapshots taken before the edit ran.
 * Snapshots cost memory proportional to the edited volume, so call {@link #close()} when you no longer need them.
 *
 * <p>Limitations: blocks are restored, and biomes only when the original edit copied biomes; entities are never restored. Changes made by other
 * sources between the edit and the undo are overwritten within the edited region.
 */
public final class UndoHandle implements AutoCloseable {
    /** Before/after state of one region. */
    public static final class Snapshot {
        public final CuboidRegion region;
        public final Clipboard before;
        volatile Clipboard after;
        /** Internal use. */
        public Snapshot(CuboidRegion region, Clipboard before) { this.region = region; this.before = before; }
    }

    private final SchemixContext ctx;
    private final Space space;
    private final ExecutionMode mode;
    private final List<Snapshot> snapshots;
    private boolean undone;
    private boolean busy;
    private boolean closed;

    /** Internal use; created by the library. */
    public UndoHandle(SchemixContext ctx, Space space, ExecutionMode mode, List<Snapshot> snapshots) {
        this.ctx = ctx;
        this.space = space;
        this.mode = mode;
        this.snapshots = new ArrayList<>(snapshots);
    }

    public synchronized boolean isUndone() { return undone; }
    public synchronized boolean isClosed() { return closed; }

    /** @throws IllegalStateException if already undone, closed, or another undo/redo is running */
    public OperationHandle<EditResult> undo() { return run(true); }

    /** @throws IllegalStateException if not currently undone, closed, or another undo/redo is running */
    public OperationHandle<EditResult> redo() { return run(false); }

    /** Releases the snapshots. Further undo/redo calls fail. Idempotent. */
    @Override
    public synchronized void close() {
        closed = true;
        snapshots.clear();
    }

    private OperationHandle<EditResult> run(boolean undo) {
        List<Snapshot> work;
        synchronized (this) {
            if (closed) throw new IllegalStateException("UndoHandle is closed");
            if (busy) throw new IllegalStateException("Another undo/redo is already running");
            if (undo == undone) throw new IllegalStateException(undo ? "Already undone" : "Nothing to redo");
            busy = true;
            work = new ArrayList<>(snapshots);
        }
        final List<Snapshot> snaps = work;
        try {
            net.ifvty.schemix.op.TaskHandle<EditResult> h = ctx.submit(mode, space.touchesWorld(), tc -> {
                long start = System.nanoTime();
                long volume = 0;
                tc.stage("apply", 0.3);
                tc.pointOfNoReturn();
                Edit edit = space.open(ctx);
                try {
                    Extent ex = edit.extent();
                    if (undo) {
                        for (int i = snaps.size() - 1; i >= 0; i--) {
                            Snapshot s = snaps.get(i);
                            s.after = Engine.capture(ex, s.region, s.region.getMinimumPoint(), false, s.before.hasBiomes(), false);
                            Engine.paste(ex, s.before, new AffineTransform(), s.region.getMinimumPoint(), false, false, s.before.hasBiomes());
                            volume += s.region.getVolume();
                        }
                    } else {
                        for (Snapshot s : snaps) {
                            if (s.after == null) throw new IllegalStateException("Missing redo data");
                            Engine.paste(ex, s.after, new AffineTransform(), s.region.getMinimumPoint(), false, false, s.after.hasBiomes());
                            volume += s.region.getVolume();
                        }
                    }
                } catch (Throwable t) {
                    edit.abort();
                    throw t;
                }
                tc.stage("flush", 0.9);
                edit.close();
                synchronized (UndoHandle.this) { undone = undo; }
                return new EditResult(volume, Duration.ofNanos(System.nanoTime() - start), null);
            });
            h.future().whenComplete((r, e) -> { synchronized (this) { busy = false; } });
            return h;
        } catch (RuntimeException e) {
            synchronized (this) { busy = false; }
            throw e;
        }
    }

    @Override public String toString() { return "UndoHandle[regions=" + snapshots.size() + ", undone=" + undone + "]"; }
}
