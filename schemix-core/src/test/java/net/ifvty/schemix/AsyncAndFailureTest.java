package net.ifvty.schemix;

import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockTypes;
import net.ifvty.schemix.op.*;
import org.junit.jupiter.api.*;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static net.ifvty.schemix.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

class AsyncAndFailureTest {
    static Fixtures.FakeMain main;
    BlockArrayClipboard store;

    @BeforeAll static void boot() { TestBootstrap.init(); main = new Fixtures.FakeMain(); }
    @AfterAll static void down() { Schemix.shutdown(); main.close(); }
    @BeforeEach void setUp() { store = newWorldStore(); }

    private MemoryBackend init(boolean fawe, SchemixConfig cfg) {
        MemoryBackend b = new MemoryBackend(store, fawe);
        Schemix.init(cfg, main, b);
        return b;
    }

    private Target world() { return Target.of(worldToken(), 10, 5, 10); }

    // ---- threading model ----

    @Test void fawePathRunsWorldEditsOnWorkerThreads() {
        MemoryBackend b = init(true, SchemixConfig.defaults());
        Schematic.wrap(markers(4, 2, 3)).paste(world()).execute().join();
        assertTrue(b.lastOpenThread.startsWith("Schemix-Worker-"), b.lastOpenThread);
        assertEquals(BlockTypes.STONE, at(store, 10, 5, 10));
    }

    @Test void vanillaPathRunsWorldEditsOnTheMainThread() {
        MemoryBackend b = init(false, SchemixConfig.defaults());
        OperationHandle<EditResult> h = Schematic.wrap(markers(4, 2, 3)).paste(world()).execute();
        h.join();
        assertEquals("fake-main", b.lastOpenThread);
        assertEquals(BlockTypes.GOLD_BLOCK, at(store, 13, 5, 10));
    }

    @Test void asyncIsTheDefaultAndDoesNotBlockTheCaller() throws Exception {
        init(false, SchemixConfig.defaults());
        CountDownLatch mainBusy = new CountDownLatch(1), release = new CountDownLatch(1);
        main.call(() -> { // occupy the fake main thread so the paste cannot run yet
            ExecutorService ignored = null;
            return null;
        });
        // block the main thread from a helper so we can observe that execute() returns immediately
        Thread blocker = new Thread(() -> { try { main.call(() -> { mainBusy.countDown(); release.await(); return null; }); } catch (Exception ignored) { } });
        blocker.start();
        assertTrue(mainBusy.await(5, TimeUnit.SECONDS));
        long t0 = System.nanoTime();
        OperationHandle<EditResult> h = Schematic.wrap(markers(4, 2, 3)).paste(world()).execute();
        assertTrue((System.nanoTime() - t0) < TimeUnit.SECONDS.toNanos(2), "execute() must not wait for the main thread");
        assertEquals(OperationState.QUEUED, h.state());
        release.countDown();
        h.join();
        assertEquals(OperationState.COMPLETED, h.state());
        blocker.join();
    }

    @Test void syncWorldEditOffTheMainThreadIsRefusedOnVanilla() {
        init(false, SchemixConfig.defaults());
        assertThrows(ThreadingException.class, () -> Schematic.wrap(markers(2, 2, 2)).paste(world()).sync().execute());
        assertEquals(0, ((MemoryBackend) Schemix.context().backend()).opens.get());
    }

    @Test void syncWorldEditOnTheMainThreadIsAllowedOnVanilla() throws Exception {
        init(false, SchemixConfig.defaults());
        EditResult r = main.call(() -> Schematic.wrap(markers(2, 2, 2)).paste(world()).sync().execute().join());
        assertEquals(8, r.volume());
    }

    @Test void syncWorldEditOnAnyThreadIsAllowedOnFawe() {
        init(true, SchemixConfig.defaults());
        assertEquals(8, Schematic.wrap(markers(2, 2, 2)).paste(world()).sync().execute().join().volume());
    }

    @Test void inMemoryTargetsNeverNeedTheMainThread() {
        MemoryBackend b = init(false, SchemixConfig.defaults());
        Schematic.wrap(markers(2, 2, 2)).paste(Target.ofExtent(store, BlockVector3.at(1, 1, 1))).sync().execute().join();
        assertEquals(0, b.opens.get(), "no world was opened");
        assertEquals(BlockTypes.STONE, at(store, 1, 1, 1));
    }

    // ---- scheduling limits / lifecycle ----

    @Test void fullQueueRejectsNewWorkInsteadOfGrowingForever() throws Exception {
        init(true, SchemixConfig.builder().asyncThreads(1).queueCapacity(1).build());
        CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        SchemixContext ctx = Schemix.context();
        OperationHandle<String> running = ctx.submitIo(tc -> { started.countDown(); release.await(); return "a"; });
        assertTrue(started.await(5, TimeUnit.SECONDS));
        OperationHandle<String> queued = ctx.submitIo(tc -> "b");
        SchemixException e = assertThrows(SchemixException.class, () -> ctx.submitIo(tc -> "c"));
        assertTrue(e.getMessage().contains("queue is full"));
        release.countDown();
        assertEquals("a", running.join());
        assertEquals("b", queued.join());
    }

    @Test void shutdownStopsAcceptingWork() {
        SchemixContext ctx = init(true, SchemixConfig.defaults()) == null ? null : Schemix.context();
        Schemix.shutdown();
        assertTrue(ctx.isShutdown());
        assertThrows(SchemixException.class, () -> ctx.submitIo(tc -> "x"));
    }

    @Test void reinitialisingClosesThePreviousContext() {
        init(true, SchemixConfig.defaults());
        SchemixContext first = Schemix.context();
        init(true, SchemixConfig.defaults());
        assertTrue(first.isShutdown());
        assertNotSame(first, Schemix.context());
    }

    // ---- cancellation ----

    @Test void queuedOperationsCanBeCancelledAndNeverRun() throws Exception {
        init(true, SchemixConfig.builder().asyncThreads(1).build());
        CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        Schemix.context().submitIo(tc -> { started.countDown(); release.await(); return null; });
        assertTrue(started.await(5, TimeUnit.SECONDS));
        OperationHandle<EditResult> h = Schematic.wrap(markers(4, 2, 3)).paste(world()).execute();
        assertEquals(OperationState.QUEUED, h.state());
        assertTrue(h.cancel());
        assertEquals(OperationState.CANCELLED, h.state());
        assertTrue(h.future().isCancelled());
        release.countDown();
        Thread.sleep(200);
        assertTrue(at(store, 10, 5, 10).getMaterial().isAir(), "cancelled paste must not touch the world");
        assertFalse(h.cancel(), "already finished");
    }

    @Test void runningOperationsCanBeCancelledBeforeThePointOfNoReturn() throws Exception {
        init(true, SchemixConfig.defaults());
        CountDownLatch started = new CountDownLatch(1), proceed = new CountDownLatch(1);
        OperationHandle<String> h = Schemix.context().submitIo(tc -> {
            started.countDown();
            proceed.await();
            tc.checkCancelled();
            return "should not get here";
        });
        assertTrue(started.await(5, TimeUnit.SECONDS));
        assertEquals(OperationState.RUNNING, h.state());
        assertTrue(h.cancel());
        proceed.countDown();
        assertThrows(CancellationException.class, () -> h.future().get(5, TimeUnit.SECONDS));
        assertEquals(OperationState.CANCELLED, h.state());
    }

    @Test void cancellationIsRefusedAfterThePointOfNoReturn() throws Exception {
        init(true, SchemixConfig.defaults());
        CountDownLatch past = new CountDownLatch(1), finish = new CountDownLatch(1);
        OperationHandle<String> h = Schemix.context().submitIo(tc -> {
            tc.pointOfNoReturn();
            past.countDown();
            finish.await();
            tc.checkCancelled();
            return "done";
        });
        assertTrue(past.await(5, TimeUnit.SECONDS));
        assertFalse(h.cancel());
        finish.countDown();
        assertEquals("done", h.join());
        assertEquals(OperationState.COMPLETED, h.state());
    }

    @Test void applyStageOfARealPasteCannotBeCancelledOnceItHasStarted() throws Exception {
        MemoryBackend b = init(true, SchemixConfig.defaults());
        CountDownLatch applying = new CountDownLatch(1), go = new CountDownLatch(1);
        b.beforeClose = c -> { applying.countDown(); try { go.await(); } catch (InterruptedException ignored) { } };
        OperationHandle<EditResult> h = Schematic.wrap(markers(4, 2, 3)).paste(world()).execute();
        assertTrue(applying.await(5, TimeUnit.SECONDS));
        assertFalse(h.cancel(), "the edit is already being applied");
        go.countDown();
        h.join();
        assertEquals(BlockTypes.STONE, at(store, 10, 5, 10));
    }

    // ---- failure handling ----

    @Test void failedUndoableEditsAreRolledBackAutomatically() {
        MemoryBackend b = init(true, SchemixConfig.defaults());
        Area.ofExtent(store, BlockVector3.at(8, 4, 8), BlockVector3.at(16, 9, 16)).fill().with("gravel").sync().execute().join();
        int[] closes = {0};   // close #1 = undo snapshot session, #2 = apply session (fails), #3 = rollback session
        b.beforeClose = c -> { if (++closes[0] == 2) throw new IllegalStateException("simulated flush failure"); };
        OperationHandle<EditResult> h = Schematic.wrap(markers(4, 2, 3)).paste(world()).undoable().execute();
        OperationFailedException e = assertThrows(OperationFailedException.class, h::join);
        assertTrue(e.getMessage().contains("rolled back"), e.getMessage());
        assertEquals(OperationState.FAILED, h.state());
        assertEquals(BlockTypes.GRAVEL, at(store, 10, 5, 10), "world restored to its previous state");
        assertEquals(BlockTypes.GRAVEL, at(store, 13, 5, 10));
        assertInstanceOf(IllegalStateException.class, e.getCause());
    }

    @Test void failedNonUndoableEditsSayThatTheWorldMayBePartial() {
        MemoryBackend b = init(true, SchemixConfig.defaults());
        b.failOnClose = new IllegalStateException("simulated");
        OperationFailedException e = assertThrows(OperationFailedException.class,
                () -> Schematic.wrap(markers(4, 2, 3)).paste(world()).execute().join());
        assertTrue(e.getMessage().contains("partially modified"), e.getMessage());
    }

    @Test void rollbackFailureIsReportedHonestly() {
        MemoryBackend b = init(true, SchemixConfig.defaults());
        int[] closes = {0};
        b.beforeClose = c -> { if (++closes[0] >= 2) throw new IllegalStateException("failure #" + closes[0]); };
        OperationFailedException e = assertThrows(OperationFailedException.class,
                () -> Schematic.wrap(markers(2, 2, 2)).paste(world()).undoable().execute().join());
        assertTrue(e.getMessage().contains("rollback failed"), e.getMessage());
        assertEquals(1, e.getSuppressed().length);
    }

    @Test void failureWhileTakingTheSnapshotLeavesTheWorldUntouched() {
        MemoryBackend b = init(true, SchemixConfig.defaults());
        b.failOnClose = new IllegalStateException("snapshot session broke"); // first close = snapshot read
        OperationFailedException e = assertThrows(OperationFailedException.class,
                () -> Schematic.wrap(markers(4, 2, 3)).paste(world()).undoable().execute().join());
        assertTrue(e.getMessage().contains("nothing was modified"), e.getMessage());
        assertTrue(at(store, 10, 5, 10).getMaterial().isAir());
    }

    @Test void unexpectedExceptionsAreWrappedAndNeverEscapeAsRawThrowables() {
        init(true, SchemixConfig.defaults());
        OperationHandle<String> h = Schemix.context().submitIo(tc -> { throw new ArrayIndexOutOfBoundsException("boom"); });
        ExecutionException ee = assertThrows(ExecutionException.class, () -> h.future().get(5, TimeUnit.SECONDS));
        assertInstanceOf(OperationFailedException.class, ee.getCause());
        assertInstanceOf(ArrayIndexOutOfBoundsException.class, ee.getCause().getCause());
        assertThrows(OperationFailedException.class, h::join);
    }

    // ---- progress ----

    @Test void progressListenersSeeMonotonicStagesEndingAtOne() {
        init(true, SchemixConfig.defaults());
        List<String> stages = new ArrayList<>();
        List<Double> fractions = new ArrayList<>();
        OperationHandle<EditResult> h = Schematic.wrap(markers(4, 2, 3)).paste(Target.ofExtent(store, BlockVector3.ZERO)).undoable().sync().execute();
        h.onProgress(x -> { }); // registering late is harmless
        // run again with the listener attached before completion by using a queued handle
        TaskHandle<String> t = new TaskHandle<>(tc -> { tc.stage("one", 0.25); tc.stage("two", 0.5); return "ok"; });
        t.onProgress(x -> { stages.add(x.stage()); fractions.add(x.progress()); });
        t.run();
        assertEquals(List.of("one", "two", "done"), stages);
        assertEquals(List.of(0.25, 0.5, 1.0), fractions);
        assertEquals(1.0, h.progress());
        assertEquals("done", h.stage());
    }

    @Test void aThrowingProgressListenerCannotBreakTheOperation() {
        init(true, SchemixConfig.defaults());
        TaskHandle<String> t = new TaskHandle<>(tc -> { tc.stage("x", 0.5); return "ok"; });
        t.onProgress(x -> { throw new RuntimeException("listener bug"); });
        t.run();
        assertEquals("ok", t.join());
    }

    @Test void concurrentPastesFromManyThreadsAllLand() throws Exception {
        init(true, SchemixConfig.builder().asyncThreads(4).queueCapacity(4096).build());
        Schematic s = Schematic.wrap(markers(2, 2, 2));
        int n = 200;
        List<OperationHandle<EditResult>> hs = new ArrayList<>();
        ExecutorService clients = Executors.newFixedThreadPool(8);
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            final int x = -30 + (i % 20) * 3, z = -30 + (i / 20) * 3;
            fs.add(clients.submit(() -> {
                OperationHandle<EditResult> h = s.paste(Target.ofExtent(syncStore(), BlockVector3.at(x, 0, z))).execute();
                synchronized (hs) { hs.add(h); }
            }));
        }
        for (Future<?> f : fs) f.get(20, TimeUnit.SECONDS);
        clients.shutdown();
        for (OperationHandle<EditResult> h : hs) h.future().get(20, TimeUnit.SECONDS);
        int stones = 0;
        for (int i = 0; i < n; i++) {
            int x = -30 + (i % 20) * 3, z = -30 + (i / 20) * 3;
            if (at(store, x, 0, z) == BlockTypes.STONE) stones++;
        }
        assertEquals(n, stones);
    }

    /** BlockArrayClipboard is not thread-safe for concurrent writers in general; these pastes write disjoint cells. */
    private BlockArrayClipboard syncStore() { return store; }
}
