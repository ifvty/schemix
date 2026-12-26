package net.ifvty.schemix.internal;

import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.math.transform.AffineTransform;
import com.sk89q.worldedit.regions.CuboidRegion;
import net.ifvty.schemix.*;
import net.ifvty.schemix.backend.Edit;
import net.ifvty.schemix.op.ExecutionMode;
import net.ifvty.schemix.op.OperationCancelledException;
import net.ifvty.schemix.op.TaskContext;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs an edit body with the standard lifecycle: validate, optional snapshot, point of no return,
 * apply, flush, and automatic rollback if undo snapshots exist and the edit fails.
 */
public final class Applier {
    private Applier() { }

    @FunctionalInterface
    public interface Body { void apply(Extent extent) throws Exception; }

    public static EditResult run(SchemixContext ctx, Space space, ExecutionMode mode, TaskContext tc, boolean undoable, boolean snapshotBiomes,
                                 List<CuboidRegion> affected, long volume, Body body) throws Exception {
        long start = System.nanoTime();
        tc.checkCancelled();
        List<UndoHandle.Snapshot> snaps = new ArrayList<>();
        if (undoable) {
            tc.stage("snapshot", 0.3);
            try {
                Edit read = space.openRead(ctx);
                try {
                    for (CuboidRegion r : affected) {
                        tc.checkCancelled();
                        snaps.add(new UndoHandle.Snapshot(r, Engine.capture(read.extent(), r, r.getMinimumPoint(), false, snapshotBiomes, false)));
                    }
                } finally {
                    read.close();
                }
            } catch (OperationCancelledException e) {
                throw e;
            } catch (Throwable t) {
                throw new OperationFailedException("Edit failed while taking the undo snapshot; nothing was modified: " + t, t);
            }
        }
        tc.checkCancelled();
        tc.pointOfNoReturn();
        tc.stage("apply", 0.5);
        Edit edit = space.open(ctx);
        try {
            body.apply(edit.extent());
        } catch (Throwable t) {
            try { edit.abort(); } catch (Throwable s) { t.addSuppressed(s); }
            throw rollback(ctx, space, snaps, t);
        }
        tc.stage("flush", 0.85);
        try {
            edit.close();
        } catch (Throwable t) {
            throw rollback(ctx, space, snaps, t);
        }
        UndoHandle undo = undoable ? new UndoHandle(ctx, space, mode, snaps) : null;
        return new EditResult(volume, Duration.ofNanos(System.nanoTime() - start), undo);
    }

    private static Exception rollback(SchemixContext ctx, Space space, List<UndoHandle.Snapshot> snaps, Throwable cause) {
        // Schematic edits use a private working copy. A failed commit leaves the original untouched.
        if (space instanceof Schematic) {
            return new OperationFailedException("Schematic edit failed; the working copy was discarded: " + cause, cause);
        }
        if (snaps.isEmpty()) {
            return new OperationFailedException("Edit failed and was not undoable, so the world may be partially modified: " + cause, cause);
        }
        try {
            Edit e = space.open(ctx);
            try {
                for (int i = snaps.size() - 1; i >= 0; i--) {
                    UndoHandle.Snapshot s = snaps.get(i);
                    Engine.paste(e.extent(), s.before, new AffineTransform(), s.region.getMinimumPoint(), false, false, s.before.hasBiomes());
                }
            } catch (Throwable t) {
                e.abort();
                throw t;
            }
            e.close();
            return new OperationFailedException("Edit failed; changes were rolled back: " + cause, cause);
        } catch (Throwable rb) {
            OperationFailedException ex = new OperationFailedException("Edit failed AND rollback failed; the world may be partially modified: " + cause, cause);
            ex.addSuppressed(rb);
            return ex;
        }
    }
}
