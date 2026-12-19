package net.ifvty.schemix;

import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.World;
import net.ifvty.schemix.internal.BukkitBridge;

import java.util.Objects;

/** A position inside a {@link Space} where something is pasted or cloned to. */
public final class Target {
    private final Space space;
    private final BlockVector3 position;

    private Target(Space space, BlockVector3 position) {
        this.space = Objects.requireNonNull(space, "space");
        this.position = Objects.requireNonNull(position, "position");
    }

    public static Target of(Space space, BlockVector3 position) { return new Target(space, position); }
    public static Target of(World world, int x, int y, int z) { return new Target(Space.world(world), BlockVector3.at(x, y, z)); }
    public static Target of(World world, BlockVector3 position) { return new Target(Space.world(world), position); }
    public static Target ofExtent(Extent extent, BlockVector3 position) { return new Target(Space.extent(extent), position); }

    /** Convenience for Bukkit/Paper: uses the block coordinates of the location. Requires the Bukkit API at runtime. */
    public static Target at(org.bukkit.Location location) { return BukkitBridge.target(location); }

    public Space space() { return space; }
    public BlockVector3 position() { return position; }

    public Target offset(int dx, int dy, int dz) { return new Target(space, position.add(dx, dy, dz)); }

    @Override public String toString() { return "Target[" + position + "]"; }
}
