package net.ifvty.schemix.op;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.transform.AffineTransform;
import com.sk89q.worldedit.regions.CuboidRegion;
import net.ifvty.schemix.*;
import net.ifvty.schemix.internal.Applier;
import net.ifvty.schemix.internal.Engine;

import java.util.Collections;
import java.util.Objects;

/** Pastes a {@link Schematic} at a {@link Target}. Created by {@link Schematic#paste(Target)}. */
public final class PasteBuilder extends OpBuilder<PasteBuilder, EditResult> {
    private final Schematic schematic;
    private final Target target;
    private Rotation extraRotation = Rotation.NONE;
    private Axis[] flips = new Axis[0];
    private boolean ignoreAir;
    private boolean entities = true;
    private boolean biomes;
    private AffineTransform extra = new AffineTransform();

    public PasteBuilder(Schematic schematic, Target target) {
        super(schematic.context());
        this.schematic = Objects.requireNonNull(schematic, "schematic");
        this.target = Objects.requireNonNull(target, "target");
    }

    @Override protected PasteBuilder self() { return this; }

    /** Rotates the paste only (the schematic itself is unchanged). Calls accumulate. */
    public PasteBuilder rotate(Rotation rotation) {
        extra = Engine.transformOf(Objects.requireNonNull(rotation, "rotation"), extra);
        return this;
    }

    /** Mirrors the paste only (the schematic itself is unchanged). Calls accumulate. */
    public PasteBuilder flip(Axis axis) {
        extra = Engine.flipOf(Objects.requireNonNull(axis, "axis"), extra);
        return this;
    }

    /** If true, air blocks in the schematic do not overwrite existing blocks. */
    public PasteBuilder ignoreAirBlocks(boolean ignore) { this.ignoreAir = ignore; return this; }
    public PasteBuilder copyEntities(boolean copy) { this.entities = copy; return this; }
    public PasteBuilder copyBiomes(boolean copy) { this.biomes = copy; return this; }

    @Override
    public OperationHandle<EditResult> execute() {
        final Schematic.Snapshot snap = schematic.snapshot();
        final AffineTransform total = extra.concatenate(snap.transform());
        final CuboidRegion footprint = Engine.footprint(snap.clipboard(), total, target.position());
        ctx.checkVolume(footprint.getVolume());
        final Space space = target.space();
        final boolean ignore = ignoreAir, ents = entities, bio = biomes;
        return ctx.submit(mode, space.touchesWorld(), tc -> {
            tc.stage("validate", 0.1);
            return Applier.run(ctx, space, mode, tc, undoable, bio, Collections.singletonList(footprint), footprint.getVolume(),
                    ex -> Engine.paste(ex, snap.clipboard(), total, target.position(), ignore, ents, bio));
        });
    }
}
