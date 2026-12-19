package net.ifvty.schemix;

import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.world.World;
import net.ifvty.schemix.backend.Edit;

/**
 * Somewhere edits can happen: a real world, a raw {@link Extent} or a {@link Schematic}.
 * Most users never touch this directly; use {@link Target} and {@link Area}.
 */
public interface Space {
    /** Opens an edit. Called from inside an operation, possibly on a worker thread. Closing commits. */
    Edit open(SchemixContext ctx);

    /** Opens for reading only; nothing is committed. Defaults to {@link #open}. */
    default Edit openRead(SchemixContext ctx) { return open(ctx); }

    /** @return true if opening this space modifies a live world (and so must respect main-thread rules) */
    boolean touchesWorld();

    static Space world(World world) {
        java.util.Objects.requireNonNull(world, "world");
        return new Space() {
            @Override public Edit open(SchemixContext ctx) { return ctx.backend().open(world, ctx.config().fastMode()); }
            @Override public boolean touchesWorld() { return true; }
        };
    }

    /** An extent that needs no flushing, e.g. a clipboard. Never touches a live world. */
    static Space extent(Extent extent) {
        java.util.Objects.requireNonNull(extent, "extent");
        return new Space() {
            @Override public Edit open(SchemixContext ctx) { return Edit.direct(extent); }
            @Override public boolean touchesWorld() { return false; }
        };
    }
}
