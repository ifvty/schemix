package net.ifvty.schemix.op;

import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.transform.AffineTransform;
import com.sk89q.worldedit.regions.CuboidRegion;
import net.ifvty.schemix.*;
import net.ifvty.schemix.backend.Edit;
import net.ifvty.schemix.internal.Applier;
import net.ifvty.schemix.internal.Engine;

import java.util.Arrays;
import java.util.Collections;
import java.util.Objects;

/** Clones or moves an {@link Area}. Created by {@link Area#cloneTo(Target)} / {@link Area#move(int, int, int)}. */
public final class CloneBuilder extends OpBuilder<CloneBuilder, EditResult> {
    private final Space space;
    private final CuboidRegion region;
    private final Target target;
    private final boolean move;
    private boolean ignoreAir;
    private boolean entities = true;

    public CloneBuilder(Space space, CuboidRegion region, Target target, boolean move) {
        super(space instanceof Schematic schematic ? schematic.context() : Schemix.context());
        this.space = space;
        this.region = region;
        this.target = Objects.requireNonNull(target, "target");
        this.move = move;
    }

    @Override protected CloneBuilder self() { return this; }

    public CloneBuilder ignoreAirBlocks(boolean ignore) { this.ignoreAir = ignore; return this; }
    public CloneBuilder copyEntities(boolean copy) { this.entities = copy; return this; }

    @Override
    public OperationHandle<EditResult> execute() {
        if (move && target.space() != space) throw new IllegalArgumentException("move() cannot change space");
        ctx.checkVolume(region.getVolume());
        final BlockVector3 dest = target.position();
        final BlockVector3 size = region.getMaximumPoint().subtract(region.getMinimumPoint());
        final CuboidRegion destRegion = new CuboidRegion(dest, dest.add(size));
        final boolean ignore = ignoreAir, ents = entities;
        return ctx.submit(mode, space.touchesWorld() || target.space().touchesWorld(), tc -> {
            tc.stage("validate", 0.1);
            if (move) {
                return Applier.run(ctx, space, mode, tc, undoable, false, Arrays.asList(region, destRegion), region.getVolume(), ex -> {
                    Clipboard clip = Engine.capture(ex, region, region.getMinimumPoint(), ents, false, true);
                    Engine.paste(ex, clip, new AffineTransform(), dest, ignore, ents, false);
                });
            }
            tc.stage("copy", 0.3);
            Edit read = space.openRead(ctx);
            Clipboard clip;
            try {
                clip = Engine.capture(read.extent(), region, region.getMinimumPoint(), ents, false, false);
            } finally {
                read.close();
            }
            return Applier.run(ctx, target.space(), mode, tc, undoable, false, Collections.singletonList(destRegion), region.getVolume(),
                    ex -> Engine.paste(ex, clip, new AffineTransform(), dest, ignore, ents, false));
        });
    }
}
