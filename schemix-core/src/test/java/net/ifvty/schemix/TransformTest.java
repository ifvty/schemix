package net.ifvty.schemix;

import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockTypes;
import org.junit.jupiter.api.*;

import static net.ifvty.schemix.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

class TransformTest {
    static Fixtures.FakeMain main;
    BlockArrayClipboard world;

    @BeforeAll static void boot() { TestBootstrap.init(); main = new Fixtures.FakeMain(); }
    @AfterAll static void down() { Schemix.shutdown(); main.close(); }

    @BeforeEach void setUp() {
        world = newWorldStore();
        Schemix.init(SchemixConfig.defaults(), main, new MemoryBackend(world, true));
    }

    private void pasteAt(Schematic s, int x, int y, int z) {
        s.paste(Target.ofExtent(world, BlockVector3.at(x, y, z))).sync().execute().join();
    }

    @Test void noTransformPlacesBlocksRelativeToOrigin() {
        pasteAt(Schematic.wrap(markers(4, 2, 3)), 10, 5, 10);
        assertEquals(BlockTypes.STONE, at(world, 10, 5, 10));
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 13, 5, 10));
        assertEquals(BlockTypes.IRON_BLOCK, at(world, 10, 5, 12));
        assertEquals(BlockTypes.GLASS, at(world, 10, 6, 10));
    }

    @Test void clockwise90MapsEastToSouth() {
        // east end (+x) must move to south (+z) when seen from above; the +z end moves to west (-x)
        pasteAt(Schematic.wrap(markers(4, 2, 3)).rotate(Rotation.CLOCKWISE_90), 10, 5, 10);
        assertEquals(BlockTypes.STONE, at(world, 10, 5, 10));
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 10, 5, 13));
        assertEquals(BlockTypes.IRON_BLOCK, at(world, 8, 5, 10));
    }

    @Test void counterClockwise90IsInverse() {
        pasteAt(Schematic.wrap(markers(4, 2, 3)).rotate(Rotation.COUNTERCLOCKWISE_90), 10, 5, 10);
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 10, 5, 7));
        assertEquals(BlockTypes.IRON_BLOCK, at(world, 12, 5, 10));
    }

    @Test void rotate180() {
        pasteAt(Schematic.wrap(markers(4, 2, 3)).rotate(Rotation.CLOCKWISE_180), 10, 5, 10);
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 7, 5, 10));
        assertEquals(BlockTypes.IRON_BLOCK, at(world, 10, 5, 8));
    }

    @Test void fourQuarterTurnsAreIdentity() {
        Schematic s = Schematic.wrap(markers(4, 2, 3));
        for (int i = 0; i < 4; i++) s.rotate(Rotation.CLOCKWISE_90);
        pasteAt(s, 10, 5, 10);
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 13, 5, 10));
        assertEquals(BlockTypes.IRON_BLOCK, at(world, 10, 5, 12));
    }

    @Test void flipXMirrorsEastWest() {
        pasteAt(Schematic.wrap(markers(4, 2, 3)).flip(Axis.X), 10, 5, 10);
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 7, 5, 10));
        assertEquals(BlockTypes.IRON_BLOCK, at(world, 10, 5, 12)); // z untouched
    }

    @Test void flipZMirrorsNorthSouth() {
        pasteAt(Schematic.wrap(markers(4, 2, 3)).flip(Axis.Z), 10, 5, 10);
        assertEquals(BlockTypes.IRON_BLOCK, at(world, 10, 5, 8));
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 13, 5, 10));
    }

    @Test void flipYMirrorsUpDown() {
        pasteAt(Schematic.wrap(markers(4, 2, 3)).flip(Axis.Y), 10, 5, 10);
        assertEquals(BlockTypes.GLASS, at(world, 10, 4, 10));
    }

    @Test void transformsApplyInCallOrder() {
        pasteAt(Schematic.wrap(markers(4, 2, 3)).rotate(Rotation.CLOCKWISE_90).flip(Axis.X), 10, 5, 10);
        // rotate first: gold (3,0,0) -> (0,0,3); then flip X leaves it there
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 10, 5, 13));
    }

    @Test void flipThenRotateDiffersFromRotateThenFlip() {
        pasteAt(Schematic.wrap(markers(4, 2, 3)).flip(Axis.X).rotate(Rotation.CLOCKWISE_90), 10, 5, 10);
        // flip first: gold (3,0,0) -> (-3,0,0); then CW90 -> (0,0,-3)
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 10, 5, 7));
    }

    @Test void dimensionsSwapOnQuarterTurn() {
        Schematic s = Schematic.wrap(markers(4, 2, 3));
        assertEquals(BlockVector3.at(4, 2, 3), s.dimensions());
        s.rotate(Rotation.CLOCKWISE_90);
        assertEquals(BlockVector3.at(3, 2, 4), s.dimensions());
        s.rotate(Rotation.CLOCKWISE_90);
        assertEquals(BlockVector3.at(4, 2, 3), s.dimensions());
        assertEquals(24, s.volume());
    }

    @Test void footprintMatchesWhatIsActuallyChanged() {
        // every non-air block ends up inside the predicted min/max for all 8 orientations
        for (Rotation r : Rotation.values()) for (boolean flip : new boolean[]{false, true}) {
            BlockArrayClipboard w = newWorldStore();
            Schemix.init(SchemixConfig.defaults(), main, new MemoryBackend(w, true));
            Schematic s = Schematic.wrap(markers(5, 3, 2)).rotate(r);
            if (flip) s.flip(Axis.X);
            s.paste(Target.ofExtent(w, BlockVector3.at(0, 4, 0))).sync().execute().join();
            BlockVector3 min = s.min(), max = s.max(); // absolute coords relative to origin (0,0,0) pasted at (0,4,0)
            int found = 0;
            for (BlockVector3 p : w.getRegion()) {
                if (!w.getBlock(p).getBlockType().getMaterial().isAir()) {
                    found++;
                    assertTrue(p.x() >= min.x() && p.x() <= max.x() && p.y() - 4 >= min.y() && p.y() - 4 <= max.y()
                            && p.z() >= min.z() && p.z() <= max.z(), "block " + p + " outside predicted " + min + ".." + max + " for " + r + " flip=" + flip);
                }
            }
            assertEquals(4, found);
        }
    }

    @Test void pasteBuilderTransformDoesNotChangeSchematic() {
        Schematic s = Schematic.wrap(markers(4, 2, 3));
        s.paste(Target.ofExtent(world, BlockVector3.at(10, 5, 10))).rotate(Rotation.CLOCKWISE_90).sync().execute().join();
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 10, 5, 13));
        assertEquals(BlockVector3.at(4, 2, 3), s.dimensions());
    }

    @Test void pasteBuilderTransformComposesWithSchematicTransform() {
        Schematic s = Schematic.wrap(markers(4, 2, 3)).rotate(Rotation.CLOCKWISE_90);
        s.paste(Target.ofExtent(world, BlockVector3.at(10, 5, 10))).rotate(Rotation.CLOCKWISE_90).sync().execute().join();
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 7, 5, 10)); // 180 total
    }

    @Test void resetTransformRestoresOriginalOrientation() {
        Schematic s = Schematic.wrap(markers(4, 2, 3)).rotate(Rotation.CLOCKWISE_90).flip(Axis.Z).resetTransform();
        assertEquals(BlockVector3.at(4, 2, 3), s.dimensions());
    }

    @Test void rotationArithmetic() {
        assertEquals(Rotation.CLOCKWISE_180, Rotation.CLOCKWISE_90.plus(Rotation.CLOCKWISE_90));
        assertEquals(Rotation.NONE, Rotation.CLOCKWISE_90.plus(Rotation.COUNTERCLOCKWISE_90));
        assertEquals(Rotation.COUNTERCLOCKWISE_90, Rotation.ofDegrees(-90));
        assertEquals(Rotation.CLOCKWISE_90, Rotation.ofDegrees(450));
        assertEquals(Rotation.CLOCKWISE_90, Rotation.COUNTERCLOCKWISE_90.inverse());
        assertThrows(IllegalArgumentException.class, () -> Rotation.ofDegrees(45));
    }

    @Test void copyIsIndependent() {
        Schematic a = Schematic.wrap(markers(4, 2, 3));
        Schematic b = a.copy();
        b.rotate(Rotation.CLOCKWISE_90);
        assertEquals(BlockVector3.at(4, 2, 3), a.dimensions());
        assertEquals(BlockVector3.at(3, 2, 4), b.dimensions());
    }
}
