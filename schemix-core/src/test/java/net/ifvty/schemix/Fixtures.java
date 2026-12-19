package net.ifvty.schemix;

import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.world.block.BlockType;
import com.sk89q.worldedit.world.block.BlockTypes;
import com.sk89q.worldedit.world.World;
import net.ifvty.schemix.backend.Edit;
import net.ifvty.schemix.backend.EditBackend;
import net.ifvty.schemix.backend.MainThreadScheduler;

import java.lang.reflect.Proxy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** Shared helpers for the headless tests. */
final class Fixtures {
    private Fixtures() { }

    /** Pretends to be the server main thread: one dedicated thread named "fake-main". */
    static final class FakeMain implements MainThreadScheduler, AutoCloseable {
        private final ExecutorService exec = Executors.newSingleThreadExecutor((ThreadFactory) r -> {
            Thread t = new Thread(r, "fake-main");
            t.setDaemon(true);
            return t;
        });
        @Override public boolean isPrimaryThread() { return Thread.currentThread().getName().equals("fake-main"); }
        @Override public void runSync(Runnable task) { exec.execute(task); }
        <T> T call(java.util.concurrent.Callable<T> c) throws Exception { return exec.submit(c).get(10, TimeUnit.SECONDS); }
        @Override public void close() { exec.shutdownNow(); }
    }

    /** A backend whose "world" is a shared in-memory extent; records the thread each edit was opened on. */
    static final class MemoryBackend implements EditBackend {
        final BlockArrayClipboard store;
        final boolean async;
        volatile String lastOpenThread;
        final AtomicInteger opens = new AtomicInteger();
        volatile Consumer<BlockArrayClipboard> beforeClose = c -> { };
        volatile RuntimeException failOnClose;

        MemoryBackend(BlockArrayClipboard store, boolean async) { this.store = store; this.async = async; }
        @Override public String name() { return async ? "FakeFAWE" : "FakeWE"; }
        @Override public boolean supportsAsyncWorldEdits() { return async; }
        @Override public Edit open(World world, boolean fastMode) {
            lastOpenThread = Thread.currentThread().getName();
            opens.incrementAndGet();
            return new Edit() {
                @Override public com.sk89q.worldedit.extent.Extent extent() { return store; }
                @Override public void close() {
                    beforeClose.accept(store);
                    RuntimeException f = failOnClose;
                    if (f != null) { failOnClose = null; throw f; }
                }
            };
        }
    }

    /** An opaque World token; only the memory backend ever sees it. */
    static World worldToken() {
        return (World) Proxy.newProxyInstance(Fixtures.class.getClassLoader(), new Class<?>[]{World.class}, (p, m, a) -> {
            if (m.getName().equals("hashCode")) return 1;
            if (m.getName().equals("equals")) return p == a[0];
            if (m.getName().equals("toString")) return "TestWorld";
            return null;
        });
    }

    static BlockArrayClipboard newWorldStore() {
        BlockArrayClipboard c = new BlockArrayClipboard(new CuboidRegion(BlockVector3.at(-32, 0, -32), BlockVector3.at(31, 31, 31)));
        c.setOrigin(BlockVector3.ZERO);
        return c;
    }

    static BlockType type(String id) { return BlockTypes.get(id); }

    static void set(Clipboard c, int x, int y, int z, BlockType t) {
        try { c.setBlock(BlockVector3.at(x, y, z), t.getDefaultState()); } catch (Exception e) { throw new AssertionError(e); }
    }

    static BlockType at(com.sk89q.worldedit.extent.Extent e, int x, int y, int z) {
        return e.getBlock(BlockVector3.at(x, y, z)).getBlockType();
    }

    /**
     * Asymmetric marker schematic of size sx*sy*sz with origin (0,0,0):
     * STONE at (0,0,0), GOLD at max-x end, IRON at max-z end, GLASS at max-y end. Everything else air.
     */
    static Clipboard markers(int sx, int sy, int sz) {
        BlockArrayClipboard c = new BlockArrayClipboard(new CuboidRegion(BlockVector3.ZERO, BlockVector3.at(sx - 1, sy - 1, sz - 1)));
        c.setOrigin(BlockVector3.ZERO);
        set(c, 0, 0, 0, BlockTypes.STONE);
        set(c, sx - 1, 0, 0, BlockTypes.GOLD_BLOCK);
        set(c, 0, 0, sz - 1, BlockTypes.IRON_BLOCK);
        set(c, 0, sy - 1, 0, BlockTypes.GLASS);
        return c;
    }
}
