package net.ifvty.schemix.op;

import com.sk89q.worldedit.function.pattern.Pattern;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.world.block.BlockStateHolder;
import com.sk89q.worldedit.world.block.BlockType;
import com.sk89q.worldedit.world.block.BlockTypes;
import net.ifvty.schemix.*;
import net.ifvty.schemix.internal.Applier;
import net.ifvty.schemix.internal.Engine;

import java.util.Collections;
import java.util.Objects;

/** Sets every block of an {@link Area} to one pattern. Created by {@link Area#fill()} / {@link Area#clear()}. */
public final class FillBuilder extends OpBuilder<FillBuilder, EditResult> {
    private final Space space;
    private final CuboidRegion region;
    private Pattern pattern;

    public FillBuilder(Space space, CuboidRegion region, boolean clear) {
        super(space instanceof Schematic schematic ? schematic.context() : Schemix.context());
        this.space = space;
        this.region = region;
        if (clear) this.pattern = BlockTypes.AIR.getDefaultState();
    }

    @Override protected FillBuilder self() { return this; }

    public FillBuilder with(BlockStateHolder<?> state) { this.pattern = Objects.requireNonNull(state, "state"); return this; }
    public FillBuilder with(BlockType type) { return with(Objects.requireNonNull(type, "type").getDefaultState()); }
    public FillBuilder with(String id) { return with(ReplaceBuilder.resolve(id)); }
    public FillBuilder with(Pattern pattern) { this.pattern = Objects.requireNonNull(pattern, "pattern"); return this; }

    @Override
    public OperationHandle<EditResult> execute() {
        if (pattern == null) throw new IllegalArgumentException("No block set; call with(...)");
        ctx.checkVolume(region.getVolume());
        final Pattern p = pattern;
        return ctx.submit(mode, space.touchesWorld(), tc -> {
            tc.stage("validate", 0.1);
            return Applier.run(ctx, space, mode, tc, undoable, false, Collections.singletonList(region), region.getVolume(),
                    ex -> Engine.replace(ex, region, null, p));
        });
    }
}
