package net.ifvty.schemix.op;

import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import net.ifvty.schemix.*;
import net.ifvty.schemix.backend.Edit;
import net.ifvty.schemix.internal.Engine;

import java.util.Objects;

/** Captures an {@link Area} into a {@link Schematic} (optionally removing it). Created by {@link Area#copy()} / {@link Area#cut()}. */
public final class CopyBuilder extends OpBuilder<CopyBuilder, Schematic> {
    private final Space space;
    private final CuboidRegion region;
    private final boolean cut;
    private BlockVector3 origin;
    private boolean entities = true;
    private boolean biomes;
    private String name;

    public CopyBuilder(Space space, CuboidRegion region, boolean cut) {
        super(space instanceof Schematic schematic ? schematic.context() : Schemix.context());
        this.space = space;
        this.region = region;
        this.cut = cut;
    }

    @Override protected CopyBuilder self() { return this; }

    /** Absolute coordinate that becomes the paste anchor. Defaults to the area's minimum corner. Must lie inside the area. */
    public CopyBuilder origin(BlockVector3 origin) { this.origin = Objects.requireNonNull(origin, "origin"); return this; }
    public CopyBuilder copyEntities(boolean copy) { this.entities = copy; return this; }
    public CopyBuilder copyBiomes(boolean copy) { this.biomes = copy; return this; }
    public CopyBuilder name(String name) { this.name = name; return this; }

    @Override
    public OperationHandle<Schematic> execute() {
        if (origin != null && !region.contains(origin)) throw new IllegalArgumentException("origin " + origin + " is outside " + region);
        ctx.checkVolume(region.getVolume());
        final BlockVector3 org = origin == null ? region.getMinimumPoint() : origin;
        final boolean ents = entities, bio = biomes;
        return ctx.submit(mode, space.touchesWorld(), tc -> {
            tc.stage("validate", 0.1);
            tc.checkCancelled();
            if (cut) tc.pointOfNoReturn(); // the source is modified from here on
            tc.stage(cut ? "cut" : "copy", 0.4);
            Edit edit = cut ? space.open(ctx) : space.openRead(ctx);
            Clipboard clip;
            try {
                clip = Engine.capture(edit.extent(), region, org, ents, bio, cut);
            } catch (Throwable t) {
                edit.abort();
                throw t;
            }
            tc.stage("flush", 0.85);
            edit.close();
            Schematic s = Schematic.wrap(ctx, clip);
            if (name != null) s.name(name);
            return s;
        });
    }
}
