package net.ifvty.schemix;

import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockTypes;
import org.junit.jupiter.api.*;

import static net.ifvty.schemix.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

class RegionOpsTest {
    static Fixtures.FakeMain main;
    BlockArrayClipboard world;

    @BeforeAll static void boot() { TestBootstrap.init(); main = new Fixtures.FakeMain(); }
    @AfterAll static void down() { Schemix.shutdown(); main.close(); }
    @BeforeEach void setUp() {
        world = newWorldStore();
        Schemix.init(SchemixConfig.defaults(), main, new MemoryBackend(world, true));
    }

    private Area area(int x1, int y1, int z1, int x2, int y2, int z2) {
        return Area.ofExtent(world, BlockVector3.at(x1, y1, z1), BlockVector3.at(x2, y2, z2));
    }

    private void row(int y) {  // x=0..3 : stone, dirt, gold, iron
        set(world, 0, y, 0, BlockTypes.STONE); set(world, 1, y, 0, BlockTypes.DIRT);
        set(world, 2, y, 0, BlockTypes.GOLD_BLOCK); set(world, 3, y, 0, BlockTypes.IRON_BLOCK);
    }

    @Test void fillAndClear() {
        EditResult r = area(0, 0, 0, 2, 1, 2).fill().with("stone").sync().execute().join();
        assertEquals(18, r.volume());
        assertEquals(BlockTypes.STONE, at(world, 2, 1, 2));
        assertEquals(BlockTypes.STONE, at(world, 0, 0, 0));
        assertTrue(at(world, 3, 0, 0).getMaterial().isAir());
        area(0, 0, 0, 2, 1, 2).clear().sync().execute().join();
        assertEquals(BlockTypes.AIR, at(world, 1, 0, 1));
    }

    @Test void replaceByType() {
        area(0, 0, 0, 2, 0, 2).fill().with("stone").sync().execute().join();
        set(world, 1, 0, 1, BlockTypes.DIRT);
        area(0, 0, 0, 2, 0, 2).replace().from("stone").to("gold_block").sync().execute().join();
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 0, 0, 0));
        assertEquals(BlockTypes.DIRT, at(world, 1, 0, 1), "non-matching blocks stay untouched");
    }

    @Test void replaceMultipleSourcesAndBlockTypeObjects() {
        row(0);
        area(0, 0, 0, 3, 0, 0).replace().from(BlockTypes.STONE, BlockTypes.DIRT).to(BlockTypes.GLASS).sync().execute().join();
        assertEquals(BlockTypes.GLASS, at(world, 0, 0, 0));
        assertEquals(BlockTypes.GLASS, at(world, 1, 0, 0));
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 2, 0, 0));
    }

    @Test void replaceAnyNonAirKeepsAir() {
        row(0);
        area(0, 0, 0, 4, 0, 0).replace().fromAnyNonAir().to("glass").sync().execute().join();
        assertEquals(BlockTypes.GLASS, at(world, 3, 0, 0));
        assertTrue(at(world, 4, 0, 0).getMaterial().isAir());
    }

    @Test void replaceOutsideRegionIsUntouched() {
        row(0);
        area(0, 0, 0, 1, 0, 0).replace().fromAnyNonAir().to("glass").sync().execute().join();
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 2, 0, 0));
    }

    @Test void invalidReplaceInputsFailFast() {
        Area a = area(0, 0, 0, 1, 1, 1);
        assertThrows(IllegalArgumentException.class, () -> a.replace().from("stone").execute());           // no target
        assertThrows(IllegalArgumentException.class, () -> a.replace().to("stone").execute());             // no source
        assertTrue(assertThrows(IllegalArgumentException.class, () -> a.replace().from("minecraft:nonsense")).getMessage().contains("nonsense"));
        assertThrows(IllegalArgumentException.class, () -> a.fill().execute());                            // nothing to fill with
        assertThrows(NullPointerException.class, () -> a.replace().to((String) null));
    }

    @Test void copyDoesNotModifyTheSource() {
        row(0);
        Schematic s = area(0, 0, 0, 3, 0, 0).copy().sync().execute().join();
        assertEquals(BlockVector3.at(4, 1, 1), s.dimensions());
        assertEquals(BlockTypes.IRON_BLOCK, at(world, 3, 0, 0));
        assertEquals(BlockTypes.IRON_BLOCK, s.snapshot().clipboard().getBlock(s.min().add(3, 0, 0)).getBlockType());
    }

    @Test void copyOriginDefaultsToMinAndCanBeSet() {
        row(0);
        assertEquals(BlockVector3.at(0, 0, 0), area(0, 0, 0, 3, 0, 0).copy().sync().execute().join().origin());
        Schematic s = area(0, 0, 0, 3, 0, 0).copy().origin(BlockVector3.at(2, 0, 0)).name("row").sync().execute().join();
        assertEquals(BlockVector3.at(2, 0, 0), s.originOffset());
        assertEquals("row", s.name());
        assertThrows(IllegalArgumentException.class, () -> area(0, 0, 0, 3, 0, 0).copy().origin(BlockVector3.at(9, 9, 9)).execute());
    }

    @Test void cutRemovesFromTheSourceAndCanBePastedBack() {
        row(0);
        Schematic s = area(0, 0, 0, 3, 0, 0).cut().sync().execute().join();
        for (int x = 0; x < 4; x++) assertTrue(at(world, x, 0, 0).getMaterial().isAir(), "x=" + x);
        s.paste(Target.ofExtent(world, BlockVector3.at(0, 0, 0))).sync().execute().join();
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 2, 0, 0));
    }

    @Test void cloneRegionsThatOverlapAreCopiedFaithfully() {
        row(0);
        area(0, 0, 0, 3, 0, 0).cloneTo(Target.ofExtent(world, BlockVector3.at(2, 0, 0))).sync().execute().join();
        assertEquals(BlockTypes.STONE, at(world, 0, 0, 0));
        assertEquals(BlockTypes.DIRT, at(world, 1, 0, 0));
        assertEquals(BlockTypes.STONE, at(world, 2, 0, 0));
        assertEquals(BlockTypes.DIRT, at(world, 3, 0, 0));
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 4, 0, 0));
        assertEquals(BlockTypes.IRON_BLOCK, at(world, 5, 0, 0));
    }

    @Test void moveLeavesAirBehindAndHandlesOverlap() {
        row(0);
        area(0, 0, 0, 3, 0, 0).move(1, 0, 0).sync().execute().join();
        assertTrue(at(world, 0, 0, 0).getMaterial().isAir());
        assertEquals(BlockTypes.STONE, at(world, 1, 0, 0));
        assertEquals(BlockTypes.DIRT, at(world, 2, 0, 0));
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 3, 0, 0));
        assertEquals(BlockTypes.IRON_BLOCK, at(world, 4, 0, 0));
    }

    @Test void moveIsUndoable() {
        row(0);
        EditResult r = area(0, 0, 0, 3, 0, 0).move(1, 0, 0).undoable().sync().execute().join();
        UndoHandle undo = r.undo().orElseThrow();
        undo.undo().join();
        assertEquals(BlockTypes.STONE, at(world, 0, 0, 0));
        assertEquals(BlockTypes.DIRT, at(world, 1, 0, 0));
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 2, 0, 0));
        assertEquals(BlockTypes.IRON_BLOCK, at(world, 3, 0, 0));
        assertTrue(at(world, 4, 0, 0).getMaterial().isAir());
    }

    @Test void areaCornerOrderDoesNotMatter() {
        Area a = area(3, 3, 3, 0, 0, 0);
        assertEquals(BlockVector3.ZERO, a.min());
        assertEquals(BlockVector3.at(3, 3, 3), a.max());
        assertEquals(64, a.volume());
    }

    @Test void volumeLimitIsEnforcedBeforeAnythingRuns() {
        Schemix.init(SchemixConfig.builder().maxVolume(10).build(), main, new MemoryBackend(world, true));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> area(0, 0, 0, 9, 9, 9).fill().with("stone").execute());
        assertTrue(e.getMessage().contains("exceeds"));
        assertTrue(at(world, 0, 0, 0).getMaterial().isAir());
    }

    // ---- schematic-local (in-memory) edits ----

    @Test void schematicReplaceMutatesTheSchematic() {
        Schematic s = Schematic.wrap(markers(4, 2, 3));
        s.replace().from("stone").to("dirt").sync().execute().join();
        s.paste(Target.ofExtent(world, BlockVector3.at(10, 5, 10))).sync().execute().join();
        assertEquals(BlockTypes.DIRT, at(world, 10, 5, 10));
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 13, 5, 10));
    }

    @Test void schematicEditsBakeAndKeepPendingTransform() {
        Schematic s = Schematic.wrap(markers(4, 2, 3)).rotate(Rotation.CLOCKWISE_90);
        s.replace().from("gold_block").to("glass").sync().execute().join();
        assertEquals(BlockVector3.at(3, 2, 4), s.dimensions());
        s.paste(Target.ofExtent(world, BlockVector3.at(10, 5, 10))).sync().execute().join();
        assertEquals(BlockTypes.GLASS, at(world, 10, 5, 13));
    }

    @Test void schematicCopySubArea() {
        Schematic s = Schematic.wrap(markers(4, 2, 3));
        Schematic part = s.copy(0, 0, 0, 1, 0, 0);
        assertEquals(BlockVector3.at(2, 1, 1), part.dimensions());
        assertEquals(BlockVector3.at(4, 2, 3), s.dimensions(), "original untouched");
        assertEquals(BlockTypes.STONE, part.snapshot().clipboard().getBlock(part.min()).getBlockType());
    }

    @Test void schematicCutRemovesContent() {
        Schematic s = Schematic.wrap(markers(4, 2, 3));
        Schematic cut = s.cut(3, 0, 0, 3, 0, 0);
        assertEquals(BlockTypes.GOLD_BLOCK, cut.snapshot().clipboard().getBlock(cut.min()).getBlockType());
        s.paste(Target.ofExtent(world, BlockVector3.at(10, 5, 10))).sync().execute().join();
        assertTrue(at(world, 13, 5, 10).getMaterial().isAir());
        assertEquals(BlockTypes.STONE, at(world, 10, 5, 10));
    }

    @Test void schematicSubAreaMustBeInsideTheSchematic() {
        Schematic s = Schematic.wrap(markers(4, 2, 3));
        assertThrows(IllegalArgumentException.class, () -> s.area(0, 0, 0, 4, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> s.copy(-1, 0, 0, 1, 0, 0));
    }

    @Test void schematicCanBePastedIntoAnotherSchematic() {
        Schematic canvas = Schematic.wrap(markers(10, 3, 10));
        Schematic stamp = Schematic.wrap(markers(2, 2, 2));
        stamp.paste(Target.of(canvas, canvas.min().add(5, 1, 5))).sync().execute().join();
        BlockVector3 p = canvas.min().add(5, 1, 5);
        assertEquals(BlockTypes.STONE, canvas.snapshot().clipboard().getBlock(p).getBlockType());
        assertEquals(BlockTypes.GOLD_BLOCK, canvas.snapshot().clipboard().getBlock(p.add(1, 0, 0)).getBlockType());
    }

    @Test void changingOriginMovesTheAnchorNotTheBlocks() {
        Schematic s = Schematic.wrap(markers(4, 2, 3)).setOriginRelative(3, 0, 0); // anchor on the gold block
        s.paste(Target.ofExtent(world, BlockVector3.at(10, 5, 10))).sync().execute().join();
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 10, 5, 10));
        assertEquals(BlockTypes.STONE, at(world, 7, 5, 10));
    }
}
