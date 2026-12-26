package net.ifvty.schemix.op;

import com.sk89q.worldedit.function.mask.BlockTypeMask;
import com.sk89q.worldedit.function.mask.ExistingBlockMask;
import com.sk89q.worldedit.function.mask.Mask;
import com.sk89q.worldedit.function.pattern.Pattern;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.world.block.BlockStateHolder;
import com.sk89q.worldedit.world.block.BlockType;
import com.sk89q.worldedit.world.block.BlockTypes;
import net.ifvty.schemix.*;
import net.ifvty.schemix.internal.Applier;
import net.ifvty.schemix.internal.Engine;

import java.util.*;

/** Replaces some blocks of an {@link Area} with others. Created by {@link Area#replace()}. */
public final class ReplaceBuilder extends OpBuilder<ReplaceBuilder, EditResult> {
    private final Space space;
    private final CuboidRegion region;
    private final Set<BlockType> from = new LinkedHashSet<>();
    private boolean anyNonAir;
    private Pattern to;

    public ReplaceBuilder(Space space, CuboidRegion region) {
        super(space instanceof Schematic schematic ? schematic.context() : Schemix.context());
        this.space = space;
        this.region = region;
    }

    @Override protected ReplaceBuilder self() { return this; }

    public ReplaceBuilder from(BlockType... types) {
        for (BlockType t : types) from.add(Objects.requireNonNull(t, "block type"));
        return this;
    }

    /** @param ids namespaced ids such as {@code "minecraft:stone"} (a missing namespace defaults to minecraft) */
    public ReplaceBuilder from(String... ids) {
        for (String id : ids) from.add(resolve(id));
        return this;
    }

    /** Matches every block that is not air. */
    public ReplaceBuilder fromAnyNonAir() { anyNonAir = true; return this; }

    public ReplaceBuilder to(BlockStateHolder<?> state) { this.to = Objects.requireNonNull(state, "state"); return this; }
    public ReplaceBuilder to(BlockType type) { return to(Objects.requireNonNull(type, "type").getDefaultState()); }
    public ReplaceBuilder to(String id) { return to(resolve(id)); }
    public ReplaceBuilder to(Pattern pattern) { this.to = Objects.requireNonNull(pattern, "pattern"); return this; }

    /** Resolves a block id, failing with a clear message for unknown ids. */
    public static BlockType resolve(String id) {
        Objects.requireNonNull(id, "id");
        BlockType t = BlockTypes.get(id.contains(":") ? id : "minecraft:" + id);
        if (t == null) throw new IllegalArgumentException("Unknown block type: " + id);
        return t;
    }

    @Override
    public OperationHandle<EditResult> execute() {
        if (to == null) throw new IllegalArgumentException("No replacement set; call to(...)");
        if (from.isEmpty() && !anyNonAir) throw new IllegalArgumentException("Nothing to replace; call from(...) or fromAnyNonAir()");
        ctx.checkVolume(region.getVolume());
        final Set<BlockType> types = new LinkedHashSet<>(from);
        final boolean any = anyNonAir;
        final Pattern pattern = to;
        return ctx.submit(mode, space.touchesWorld(), tc -> {
            tc.stage("validate", 0.1);
            return Applier.run(ctx, space, mode, tc, undoable, false, Collections.singletonList(region), region.getVolume(), ex -> {
                Mask mask = any ? new ExistingBlockMask(ex) : new BlockTypeMask(ex, types);
                Engine.replace(ex, region, mask, pattern);
            });
        });
    }
}
