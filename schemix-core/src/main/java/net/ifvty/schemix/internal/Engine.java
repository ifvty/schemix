package net.ifvty.schemix.internal;

import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.function.block.BlockReplace;
import com.sk89q.worldedit.function.mask.Mask;
import com.sk89q.worldedit.function.operation.ForwardExtentCopy;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.function.pattern.Pattern;
import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.Vector3;
import com.sk89q.worldedit.math.transform.AffineTransform;
import com.sk89q.worldedit.math.transform.Transform;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.session.ClipboardHolder;
import com.sk89q.worldedit.world.block.BlockTypes;
import net.ifvty.schemix.Axis;
import net.ifvty.schemix.Rotation;

/** Thin, extent-based wrappers over WorldEdit. Everything here is synchronous; scheduling lives elsewhere. */
public final class Engine {
    private Engine() { }

    /** Returns a transform that applies {@code base} first and then the rotation. */
    public static AffineTransform transformOf(Rotation rotation, AffineTransform base) {
        if (rotation == Rotation.NONE) return base;
        // WorldEdit's rotateY is counter-clockwise for positive angles when seen from above; Schemix rotations are clockwise.
        return new AffineTransform().rotateY(-rotation.degrees()).concatenate(base);
    }

    public static AffineTransform flipOf(Axis axis, AffineTransform base) {
        AffineTransform step;
        switch (axis) {
            case X: step = new AffineTransform().scale(-1, 1, 1); break;
            case Y: step = new AffineTransform().scale(1, -1, 1); break;
            default: step = new AffineTransform().scale(1, 1, -1); break;
        }
        return step.concatenate(base);
    }

    /** Bounding box of the clipboard after applying the transform, with the clipboard origin placed at {@code at}. */
    public static CuboidRegion footprint(Clipboard clip, Transform t, BlockVector3 at) {
        Region r = clip.getRegion();
        BlockVector3 origin = clip.getOrigin();
        BlockVector3 min = r.getMinimumPoint();
        BlockVector3 max = r.getMaximumPoint();
        int[] xs = {min.x(), max.x()}, ys = {min.y(), max.y()}, zs = {min.z(), max.z()};
        BlockVector3 lo = null, hi = null;
        for (int x : xs) for (int y : ys) for (int z : zs) {
            Vector3 v = t.apply(Vector3.at(x - origin.x(), y - origin.y(), z - origin.z()));
            BlockVector3 p = v.toBlockPoint().add(at);
            lo = lo == null ? p : lo.getMinimum(p);
            hi = hi == null ? p : hi.getMaximum(p);
        }
        return new CuboidRegion(lo, hi);
    }

    /** Applies the transform to a copy of the clipboard; the result keeps the same origin. */
    public static Clipboard bake(Clipboard clip, Transform t) throws WorldEditException {
        BlockVector3 origin = clip.getOrigin();
        CuboidRegion target = footprint(clip, t, origin);
        BlockArrayClipboard out = new BlockArrayClipboard(target);
        out.setOrigin(origin);
        ForwardExtentCopy copy = new ForwardExtentCopy(clip, clip.getRegion(), origin, out, origin);
        copy.setTransform(t);
        copy.setCopyingEntities(true);
        copy.setCopyingBiomes(clip.hasBiomes());
        Operations.complete(copy);
        return out;
    }

    /** Deep-ish copy (blocks, entities, biomes) without transformation. */
    public static Clipboard duplicate(Clipboard clip) throws WorldEditException {
        return bake(clip, new AffineTransform());
    }

    public static void paste(Extent dest, Clipboard clip, Transform t, BlockVector3 to,
                             boolean ignoreAir, boolean entities, boolean biomes) throws WorldEditException {
        biomes = biomes && clip.hasBiomes();
        ClipboardHolder holder = new ClipboardHolder(clip);
        holder.setTransform(t);
        Operations.complete(holder.createPaste(dest).to(to)
                .ignoreAirBlocks(ignoreAir).copyEntities(entities).copyBiomes(biomes).build());
    }

    /** Copies a region of {@code src} into a new clipboard; with {@code cut} the source is cleared to air. */
    public static Clipboard capture(Extent src, Region region, BlockVector3 origin,
                                    boolean entities, boolean biomes, boolean cut) throws WorldEditException {
        biomes = biomes && (!(src instanceof Clipboard) || ((Clipboard) src).hasBiomes());
        CuboidRegion r = new CuboidRegion(region.getMinimumPoint(), region.getMaximumPoint());
        BlockArrayClipboard clip = new BlockArrayClipboard(r);
        clip.setOrigin(origin == null ? r.getMinimumPoint() : origin);
        ForwardExtentCopy copy = new ForwardExtentCopy(src, r, clip, r.getMinimumPoint());
        copy.setCopyingEntities(entities);
        copy.setCopyingBiomes(biomes);
        if (cut) {
            copy.setSourceFunction(new BlockReplace(src, BlockTypes.AIR.getDefaultState()));
            copy.setRemovingEntities(true);
        }
        Operations.complete(copy);
        return clip;
    }

    /** Replaces blocks in the region; a null mask matches everything. */
    public static void replace(Extent extent, Region region, Mask mask, Pattern pattern) throws WorldEditException {
        if (extent instanceof EditSession) {
            EditSession session = (EditSession) extent;
            if (mask == null) session.setBlocks(region, pattern); else session.replaceBlocks(region, mask, pattern);
            return;
        }
        for (BlockVector3 p : region) {
            if (mask == null || mask.test(p)) extent.setBlock(p, pattern.applyBlock(p));
        }
    }
}
