package net.ifvty.schemix;

import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockTypes;
import net.ifvty.schemix.op.OperationState;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static net.ifvty.schemix.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

class SchematicIoTest {
    static Fixtures.FakeMain main;
    @TempDir Path dir;

    @BeforeAll static void boot() { TestBootstrap.init(); main = new Fixtures.FakeMain(); }
    @AfterAll static void down() { Schemix.shutdown(); main.close(); }
    @BeforeEach void setUp() { Schemix.init(SchemixConfig.defaults(), main, new MemoryBackend(newWorldStore(), true)); }

    private static void assertMarkers(Schematic s, int sx, int sy, int sz) {
        Clipboard c = s.snapshot().clipboard();
        BlockVector3 min = c.getRegion().getMinimumPoint();
        assertEquals(BlockVector3.at(sx, sy, sz), s.dimensions());
        assertEquals(BlockTypes.STONE, c.getBlock(min).getBlockType());
        assertEquals(BlockTypes.GOLD_BLOCK, c.getBlock(min.add(sx - 1, 0, 0)).getBlockType());
        assertEquals(BlockTypes.IRON_BLOCK, c.getBlock(min.add(0, 0, sz - 1)).getBlockType());
        assertEquals(BlockTypes.GLASS, c.getBlock(min.add(0, sy - 1, 0)).getBlockType());
    }

    @Test void roundTripSpongeV2() {
        Path f = dir.resolve("a.schem");
        Schematic.wrap(markers(4, 2, 3)).save(f, SchematicFormat.SPONGE_V2);
        assertMarkers(Schematic.load(f), 4, 2, 3);
    }

    @Test void roundTripSpongeV3() {
        Path f = dir.resolve("b.schem");
        Schematic.wrap(markers(4, 2, 3)).save(f, SchematicFormat.SPONGE_V3);
        assertMarkers(Schematic.load(f), 4, 2, 3);
    }

    @Test void loadedSchematicRemembersNameAndSource() {
        Path f = dir.resolve("castle.schem");
        Schematic.wrap(markers(2, 2, 2)).save(f);
        Schematic s = Schematic.load(f);
        assertEquals("castle", s.name());
        assertEquals(f.toAbsolutePath(), s.source().toAbsolutePath());
    }

    @Test void roundTripKeepsOrigin() {
        Schematic s = Schematic.wrap(markers(4, 2, 3)).setOriginRelative(2, 1, 1);
        Path f = dir.resolve("o.schem");
        s.save(f);
        assertEquals(BlockVector3.at(2, 1, 1), Schematic.load(f).originOffset());
    }

    @Test void savingBakesPendingTransform() {
        Path f = dir.resolve("r.schem");
        Schematic.wrap(markers(4, 2, 3)).rotate(Rotation.CLOCKWISE_90).save(f);
        Schematic back = Schematic.load(f);
        assertEquals(BlockVector3.at(3, 2, 4), back.dimensions());
    }

    @Test void saveCreatesParentDirectoriesAndLeavesNoTempFiles() throws IOException {
        Path f = dir.resolve("nested/deeper/x.schem");
        Schematic.wrap(markers(2, 2, 2)).save(f);
        assertTrue(Files.isRegularFile(f));
        try (Stream<Path> s = Files.list(f.getParent())) {
            assertEquals(1, s.count(), "temp file must be cleaned up");
        }
    }

    @Test void saveOverwritesExistingFile() {
        Path f = dir.resolve("o.schem");
        Schematic.wrap(markers(2, 2, 2)).save(f);
        Schematic.wrap(markers(5, 2, 2)).save(f);
        assertEquals(BlockVector3.at(5, 2, 2), Schematic.load(f).dimensions());
    }

    @Test void saveIntoImpossibleLocationFailsCleanly() throws IOException {
        Path blocker = dir.resolve("file");
        Files.write(blocker, new byte[]{1});
        assertThrows(SchematicSaveException.class, () -> Schematic.wrap(markers(2, 2, 2)).save(blocker.resolve("x.schem")));
    }

    @Test void missingFile() {
        SchematicLoadException e = assertThrows(SchematicLoadException.class, () -> Schematic.load(dir.resolve("nope.schem")));
        assertTrue(e.getMessage().contains("not found"));
    }

    @Test void emptyFile() throws IOException {
        Path f = dir.resolve("empty.schem");
        Files.write(f, new byte[0]);
        assertTrue(assertThrows(SchematicLoadException.class, () -> Schematic.load(f)).getMessage().contains("empty"));
    }

    @Test void garbageFile() throws IOException {
        byte[] junk = new byte[2048];
        new Random(42).nextBytes(junk);
        Path f = dir.resolve("junk.schem");
        Files.write(f, junk);
        assertThrows(SchematicLoadException.class, () -> Schematic.load(f));
    }

    @Test void truncatedFile() throws IOException {
        Path good = dir.resolve("good.schem");
        Schematic.wrap(markers(8, 8, 8)).save(good);
        byte[] all = Files.readAllBytes(good);
        for (int len : new int[]{all.length - 1, all.length - 8, all.length / 2, 40}) {
            Path bad = dir.resolve("trunc" + len + ".schem");
            Files.write(bad, java.util.Arrays.copyOf(all, len));
            assertTrue(assertThrows(SchematicLoadException.class, () -> Schematic.load(bad), "len " + len).getMessage().contains("corrupted"), "len " + len);
        }
    }

    @Test void unsupportedExtensionWithGarbage() throws IOException {
        Path f = dir.resolve("notes.txt");
        Files.write(f, "hello".getBytes());
        assertThrows(SchematicLoadException.class, () -> Schematic.load(f));
    }

    @Test void directoryIsNotAFile() {
        assertThrows(SchematicLoadException.class, () -> Schematic.load(dir));
    }

    @Test void oversizedFileIsRefusedBeforeReading() {
        Path f = dir.resolve("big.schem");
        Schematic.wrap(markers(8, 8, 8)).save(f);
        Schemix.init(SchemixConfig.builder().maxFileBytes(10).build(), main, new MemoryBackend(newWorldStore(), true));
        assertTrue(assertThrows(SchematicLoadException.class, () -> Schematic.load(f)).getMessage().contains("limit"));
    }

    @Test void nullArgumentsAreRejected() {
        assertThrows(NullPointerException.class, () -> Schematic.load((Path) null));
        assertThrows(NullPointerException.class, () -> Schematic.wrap(null));
        assertThrows(NullPointerException.class, () -> Schematic.wrap(markers(1, 1, 1)).save((Path) null));
    }

    @Test void asyncLoadAndSave() {
        Path f = dir.resolve("async.schem");
        Schematic s = Schematic.wrap(markers(4, 2, 3));
        assertEquals(f.toAbsolutePath(), s.saveAsync(f).join());
        assertMarkers(Schematic.loadAsync(f).join(), 4, 2, 3);
    }

    @Test void asyncLoadOfMissingFileFailsTheFuture() {
        var h = Schematic.loadAsync(dir.resolve("missing.schem"));
        ExecutionException e = assertThrows(ExecutionException.class, () -> h.future().get());
        assertInstanceOf(SchematicLoadException.class, e.getCause());
        assertEquals(OperationState.FAILED, h.state());
        assertThrows(SchematicLoadException.class, h::join);
    }

    @Test void blockingIoOnMainThreadIsRefused() throws Exception {
        Path f = dir.resolve("m.schem");
        Schematic s = Schematic.wrap(markers(2, 2, 2));
        s.save(f); // test thread is not "main": fine
        ExecutionException e = assertThrows(ExecutionException.class, () -> main.call(() -> Schematic.load(f)));
        assertInstanceOf(ThreadingException.class, e.getCause());
        e = assertThrows(ExecutionException.class, () -> main.call(() -> s.save(dir.resolve("n.schem"))));
        assertInstanceOf(ThreadingException.class, e.getCause());
        // the async variants are fine from the main thread
        assertNotNull(main.call(() -> Schematic.loadAsync(f).join()));
    }

    @Test void mainThreadIoCanBeExplicitlyAllowed() throws Exception {
        Path f = dir.resolve("m.schem");
        Schematic.wrap(markers(2, 2, 2)).save(f);
        Schemix.init(SchemixConfig.builder().allowMainThreadIo(true).build(), main, new MemoryBackend(newWorldStore(), true));
        assertNotNull(main.call(() -> Schematic.load(f)));
    }

    @Test void streamsAreNotClosedByWriteAndAreClosedByLoad() throws IOException {
        Schematic s = Schematic.wrap(markers(3, 3, 3));
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        s.write(bo, SchematicFormat.SPONGE_V2);
        bo.write(0); // still usable
        byte[] data = java.util.Arrays.copyOf(bo.toByteArray(), bo.size() - 1);
        Schematic back = Schematic.load(Schemix.context(), new ByteArrayInputStream(data), SchematicFormat.SPONGE_V2);
        assertMarkers(back, 3, 3, 3);
        assertThrows(SchematicLoadException.class, () -> Schematic.load(Schemix.context(), new ByteArrayInputStream(new byte[]{1, 2, 3}), SchematicFormat.SPONGE_V2));
    }

    @Test void metadataAccessors() {
        Schematic s = Schematic.wrap(markers(4, 2, 3)).name("tower");
        s.attributes().put("author", "me");
        assertEquals("tower", s.name());
        assertEquals("me", s.copy().attributesView().get("author"));
        assertThrows(UnsupportedOperationException.class, () -> s.attributesView().put("x", "y"));
        assertEquals(24, s.volume());
        assertEquals(BlockVector3.ZERO, s.min());
        assertEquals(BlockVector3.at(3, 1, 2), s.max());
        assertEquals(0, s.entityCount());
    }

    @Test void configValidation() {
        assertThrows(IllegalArgumentException.class, () -> SchemixConfig.builder().asyncThreads(0));
        assertThrows(IllegalArgumentException.class, () -> SchemixConfig.builder().queueCapacity(0));
        assertThrows(IllegalArgumentException.class, () -> SchemixConfig.builder().maxFileBytes(0));
        assertThrows(IllegalArgumentException.class, () -> SchemixConfig.builder().maxVolume(0));
        assertThrows(NullPointerException.class, () -> SchemixConfig.builder().defaultFormat(null));
        assertEquals(SchematicFormat.SPONGE_V2, SchemixConfig.defaults().defaultFormat());
    }

    @Test void contextMustBeInitialised() {
        Schemix.shutdown();
        assertFalse(Schemix.isInitialised());
        assertThrows(IllegalStateException.class, () -> Schematic.wrap(markers(1, 1, 1)));
        assertThrows(IllegalStateException.class, Schemix::context);
    }
}
