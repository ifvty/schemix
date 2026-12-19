package net.ifvty.schemix;

import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockTypes;
import org.junit.jupiter.api.*;

import static net.ifvty.schemix.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

class PasteAndUndoTest {
    static Fixtures.FakeMain main;
    BlockArrayClipboard world;
    Target at;

    @BeforeAll static void boot() { TestBootstrap.init(); main = new Fixtures.FakeMain(); }
    @AfterAll static void down() { Schemix.shutdown(); main.close(); }
    @BeforeEach void setUp() {
        world = newWorldStore();
        Schemix.init(SchemixConfig.defaults(), main, new MemoryBackend(world, true));
        at = Target.ofExtent(world, BlockVector3.at(10, 5, 10));
        Area.ofExtent(world, BlockVector3.at(8, 4, 8), BlockVector3.at(16, 9, 16)).fill().with("gravel").sync().execute().join();
    }

    @Test void pasteReportsVolume() {
        EditResult r = Schematic.wrap(markers(4, 2, 3)).paste(at).sync().execute().join();
        assertEquals(24, r.volume());
        assertTrue(r.undo().isEmpty(), "no snapshot unless undoable() was requested");
    }

    @Test void airOverwritesByDefaultButCanBeIgnored() {
        Schematic.wrap(markers(4, 2, 3)).paste(at).sync().execute().join();
        assertTrue(at(world, 11, 5, 10).getMaterial().isAir(), "air in the schematic replaces gravel");
        set(world, 11, 5, 10, BlockTypes.GRAVEL);
        Schematic.wrap(markers(4, 2, 3)).paste(at).ignoreAirBlocks(true).sync().execute().join();
        assertEquals(BlockTypes.GRAVEL, at(world, 11, 5, 10), "ignoreAirBlocks keeps existing blocks");
        assertEquals(BlockTypes.STONE, at(world, 10, 5, 10));
    }

    @Test void targetOffsetAndNullChecks() {
        assertEquals(BlockVector3.at(11, 7, 9), at.offset(1, 2, -1).position());
        assertThrows(NullPointerException.class, () -> Schematic.wrap(markers(1, 1, 1)).paste((Target) null));
        assertThrows(NullPointerException.class, () -> Schematic.wrap(markers(1, 1, 1)).paste(at).rotate(null));
        assertThrows(NullPointerException.class, () -> Schematic.wrap(markers(1, 1, 1)).paste(at).flip(null));
        assertThrows(NullPointerException.class, () -> Schematic.wrap(markers(1, 1, 1)).paste(at).mode(null));
    }

    @Test void volumeLimitRejectsHugePastesUpFront() {
        Schemix.init(SchemixConfig.builder().maxVolume(5).build(), main, new MemoryBackend(world, true));
        Schematic s = Schematic.wrap(markers(4, 2, 3));
        assertThrows(IllegalArgumentException.class, () -> s.paste(at).execute());
        assertEquals(BlockTypes.GRAVEL, at(world, 10, 5, 10), "nothing was applied");
    }

    @Test void undoRestoresAndRedoReapplies() {
        UndoHandle undo = Schematic.wrap(markers(4, 2, 3)).paste(at).undoable().sync().execute().join().undo().orElseThrow();
        assertEquals(BlockTypes.STONE, at(world, 10, 5, 10));
        assertFalse(undo.isUndone());

        EditResult u = undo.undo().join();
        assertEquals(24, u.volume());
        assertTrue(undo.isUndone());
        assertEquals(BlockTypes.GRAVEL, at(world, 10, 5, 10));
        assertEquals(BlockTypes.GRAVEL, at(world, 13, 5, 10));

        undo.redo().join();
        assertFalse(undo.isUndone());
        assertEquals(BlockTypes.STONE, at(world, 10, 5, 10));
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 13, 5, 10));

        undo.undo().join(); // can undo again after a redo
        assertEquals(BlockTypes.GRAVEL, at(world, 13, 5, 10));
    }

    @Test void undoRedoStateMachineIsEnforced() {
        UndoHandle undo = Schematic.wrap(markers(2, 2, 2)).paste(at).undoable().sync().execute().join().undo().orElseThrow();
        assertThrows(IllegalStateException.class, undo::redo, "nothing to redo yet");
        undo.undo().join();
        assertThrows(IllegalStateException.class, undo::undo, "already undone");
        undo.close();
        assertTrue(undo.isClosed());
        assertThrows(IllegalStateException.class, undo::redo);
        undo.close(); // idempotent
    }

    @Test void undoOnlyTouchesTheEditedRegion() {
        set(world, 20, 5, 20, BlockTypes.SAND);
        UndoHandle undo = Schematic.wrap(markers(4, 2, 3)).paste(at).undoable().sync().execute().join().undo().orElseThrow();
        set(world, 20, 5, 20, BlockTypes.GLASS); // someone else edits outside the region afterwards
        undo.undo().join();
        assertEquals(BlockTypes.GLASS, at(world, 20, 5, 20));
    }

    @Test void undoableRotatedPasteUsesTheTransformedFootprint() {
        UndoHandle undo = Schematic.wrap(markers(4, 2, 3)).rotate(Rotation.CLOCKWISE_90)
                .paste(at).undoable().sync().execute().join().undo().orElseThrow();
        assertEquals(BlockTypes.GOLD_BLOCK, at(world, 10, 5, 13));
        assertEquals(BlockTypes.IRON_BLOCK, at(world, 8, 5, 10));
        undo.undo().join();
        assertEquals(BlockTypes.GRAVEL, at(world, 10, 5, 13));
        assertEquals(BlockTypes.GRAVEL, at(world, 8, 5, 10));
    }

    @Test void undoableFillAndReplace() {
        Area a = Area.ofExtent(world, BlockVector3.at(8, 4, 8), BlockVector3.at(9, 4, 9));
        UndoHandle u1 = a.fill().with("glass").undoable().sync().execute().join().undo().orElseThrow();
        UndoHandle u2 = a.replace().from("glass").to("sand").undoable().sync().execute().join().undo().orElseThrow();
        assertEquals(BlockTypes.SAND, at(world, 8, 4, 8));
        u2.undo().join();
        assertEquals(BlockTypes.GLASS, at(world, 8, 4, 8));
        u1.undo().join();
        assertEquals(BlockTypes.GRAVEL, at(world, 8, 4, 8));
    }

    @Test void undoWorksOnSchematics() {
        Schematic s = Schematic.wrap(markers(4, 2, 3));
        UndoHandle undo = s.area().clear().undoable().sync().execute().join().undo().orElseThrow();
        s.paste(at).sync().execute().join();
        assertTrue(at(world, 10, 5, 10).getMaterial().isAir());
        undo.undo().join();
        s.paste(at).sync().execute().join();
        assertEquals(BlockTypes.STONE, at(world, 10, 5, 10));
    }
}
