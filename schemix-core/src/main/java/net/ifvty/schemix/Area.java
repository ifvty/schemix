package net.ifvty.schemix;

import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.world.World;
import net.ifvty.schemix.internal.BukkitBridge;
import net.ifvty.schemix.op.*;

import java.util.Objects;

/**
 * A cuboid region inside a {@link Space}. Entry point for all in-place edits:
 * {@link #copy()}, {@link #cut()}, {@link #replace()}, {@link #fill()}, {@link #clear()}, {@link #cloneTo(Target)}, {@link #move(int, int, int)}.
 */
public final class Area {
    private final Space space;
    private final CuboidRegion region;

    private Area(Space space, CuboidRegion region) {
        this.space = Objects.requireNonNull(space, "space");
        this.region = Objects.requireNonNull(region, "region");
    }

    /** Both corners are inclusive; their order does not matter. */
    public static Area of(World world, BlockVector3 a, BlockVector3 b) { return new Area(Space.world(world), new CuboidRegion(a, b)); }
    public static Area of(World world, int x1, int y1, int z1, int x2, int y2, int z2) { return of(world, BlockVector3.at(x1, y1, z1), BlockVector3.at(x2, y2, z2)); }
    public static Area of(Space space, BlockVector3 a, BlockVector3 b) { return new Area(space, new CuboidRegion(a, b)); }
    public static Area ofExtent(Extent extent, BlockVector3 a, BlockVector3 b) { return new Area(Space.extent(extent), new CuboidRegion(a, b)); }
    /** Bukkit/Paper convenience; both locations must be in the same world. */
    public static Area of(org.bukkit.Location a, org.bukkit.Location b) { return BukkitBridge.area(a, b); }

    public Space space() { return space; }
    /** @return a defensive copy */
    public CuboidRegion region() { return new CuboidRegion(region.getMinimumPoint(), region.getMaximumPoint()); }
    public BlockVector3 min() { return region.getMinimumPoint(); }
    public BlockVector3 max() { return region.getMaximumPoint(); }
    public long volume() { return region.getVolume(); }

    /** Captures this area into a new {@link Schematic}. */
    public CopyBuilder copy() { return new CopyBuilder(space, region(), false); }
    /** Like {@link #copy()} but also removes the blocks (and entities) from the area. Not undoable; paste the result back to undo. */
    public CopyBuilder cut() { return new CopyBuilder(space, region(), true); }
    public ReplaceBuilder replace() { return new ReplaceBuilder(space, region()); }
    /** Sets every block in the area to one pattern; configure it with {@code with(...)}. */
    public FillBuilder fill() { return new FillBuilder(space, region(), false); }
    /** Sets every block in the area to air. */
    public FillBuilder clear() { return new FillBuilder(space, region(), true); }
    /** Copies this area to another position (overlap-safe: captured first, then pasted). */
    public CloneBuilder cloneTo(Target target) { return new CloneBuilder(space, region(), target, false); }
    /** Moves this area's contents by an offset, leaving air behind (overlap-safe). */
    public CloneBuilder move(int dx, int dy, int dz) {
        return new CloneBuilder(space, region(), Target.of(space, region.getMinimumPoint().add(dx, dy, dz)), true);
    }

    @Override public String toString() { return "Area[" + region.getMinimumPoint() + " -> " + region.getMaximumPoint() + "]"; }
}
