package net.ifvty.schemix;

import net.ifvty.schemix.backend.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import static net.ifvty.schemix.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

class LibraryAndBackendTest {
    static Fixtures.FakeMain main;
    @TempDir Path dir;

    @BeforeAll static void boot() { TestBootstrap.init(); main = new Fixtures.FakeMain(); }
    @AfterAll static void down() { Schemix.shutdown(); main.close(); }

    private SchematicLibrary lib(int max) {
        Schemix.init(SchemixConfig.builder().maxLoadedSchematics(max).build(), main, new MemoryBackend(newWorldStore(), true));
        return SchematicLibrary.of(dir);
    }

    private void make(String name, int size) {
        Schematic.wrap(markers(size, 2, 2)).save(dir.resolve(name + ".schem"));
    }

    @Test void loadsByNameAndCaches() throws Exception {
        SchematicLibrary lib = lib(0);
        make("castle", 4);
        CompletableFuture<Schematic> f1 = lib.load("castle");
        assertSame(f1, lib.load("castle"), "concurrent/repeated loads share one future");
        Schematic s = f1.get();
        assertEquals("castle", s.name());
        assertSame(s, lib.get("castle").orElseThrow());
        assertEquals(java.util.Set.of("castle"), lib.loaded());
    }

    @Test void unloadDropsFromMemoryButKeepsExistingReferences() throws Exception {
        SchematicLibrary lib = lib(0);
        make("a", 3);
        Schematic s = lib.load("a").get();
        assertTrue(lib.unload("a"));
        assertFalse(lib.unload("a"));
        assertTrue(lib.get("a").isEmpty());
        assertEquals(3, s.dimensions().x());
        lib.load("a").get();
        lib.unloadAll();
        assertTrue(lib.loaded().isEmpty());
    }

    @Test void missingSchematicFailsAndIsNotCached() {
        SchematicLibrary lib = lib(0);
        ExecutionException e = assertThrows(ExecutionException.class, () -> lib.load("ghost").get());
        assertInstanceOf(SchematicLoadException.class, e.getCause());
        assertTrue(lib.loaded().isEmpty(), "a failed load must not poison the cache");
        make("ghost", 2);
        assertDoesNotThrow(() -> lib.load("ghost").get());
    }

    @Test void corruptedFileFailsTheLoad() throws Exception {
        SchematicLibrary lib = lib(0);
        Files.write(dir.resolve("bad.schem"), new byte[]{1, 2, 3, 4, 5, 6, 7, 8});
        assertInstanceOf(SchematicLoadException.class, assertThrows(ExecutionException.class, () -> lib.load("bad").get()).getCause());
    }

    @Test void lruEvictionKeepsTheMostRecentlyUsed() throws Exception {
        SchematicLibrary lib = lib(2);
        make("a", 2); make("b", 2); make("c", 2);
        lib.load("a").get(); lib.load("b").get();
        lib.load("a").get();            // touch a: b is now least recently used
        lib.load("c").get();
        assertEquals(java.util.Set.of("a", "c"), lib.loaded());
    }

    @Test void namesCannotEscapeTheDirectory() {
        SchematicLibrary lib = lib(0);
        for (String bad : new String[]{"../secret", "a/b", "a\\b", "..", "", ".hidden", "x/../../y", "/etc/passwd", "C:\\x"}) {
            assertThrows(IllegalArgumentException.class, () -> lib.load(bad), bad);
            assertThrows(IllegalArgumentException.class, () -> lib.unload(bad), bad);
        }
        assertThrows(NullPointerException.class, () -> lib.load(null));
    }

    @Test void listsAvailableSchematicsSorted() {
        SchematicLibrary lib = lib(0);
        make("zeta", 2); make("alpha", 2);
        try { Files.write(dir.resolve("readme.txt"), new byte[]{1}); } catch (Exception e) { fail(e); }
        List<String> names = lib.availableAsync().join();
        assertEquals(List.of("alpha", "zeta"), names);
        assertEquals(List.of(), SchematicLibrary.of(dir.resolve("missing-dir")).availableAsync().join());
    }

    @Test void savedSchematicsAreWrittenAndCached() throws Exception {
        SchematicLibrary lib = lib(0);
        Schematic s = Schematic.wrap(markers(3, 2, 2));
        Path written = lib.save("fresh", s).join();
        assertTrue(Files.isRegularFile(written));
        assertSame(s, lib.get("fresh").orElseThrow());
        lib.unloadAll();
        assertEquals(3, lib.load("fresh").get().dimensions().x());
        assertThrows(IllegalArgumentException.class, () -> lib.save("../evil", s));
    }

    // ---- backend detection ----

    @Test void headlessEnvironmentIsDetectedAsPlainWorldEdit() {
        assertFalse(Backends.isFaweRunning(), "the FAWE classes are on the classpath but FAWE is not running");
        EditBackend b = Backends.detect();
        assertInstanceOf(WorldEditBackend.class, b);
        assertFalse(b.supportsAsyncWorldEdits());
        assertEquals("WorldEdit", b.name());
    }

    @Test void faweBackendDeclaresAsyncSupportAndLoadsWithoutAServer() {
        EditBackend b = new FaweBackend();
        assertTrue(b.supportsAsyncWorldEdits());
        assertEquals("FastAsyncWorldEdit", b.name());
        // opening a real session needs a running server and is NOT covered by these tests
    }
}
