package net.ifvty.schemix;

import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.world.block.BlockTypes;
import net.ifvty.schemix.internal.Applier;
import net.ifvty.schemix.op.ExecutionMode;
import net.ifvty.schemix.op.OperationHandle;
import org.junit.jupiter.api.*;

import java.util.List;
import java.util.concurrent.*;

import static net.ifvty.schemix.Fixtures.*;
import static org.junit.jupiter.api.Assertions.*;

class LifecycleRegressionTest {
    private FakeMain main;
    private SchemixContext ctx;

    @BeforeAll static void bootstrap() { TestBootstrap.init(); }

    @BeforeEach void setup() {
        main = new FakeMain();
        ctx = SchemixContext.create(SchemixConfig.builder().asyncThreads(1).build(),
                main, new MemoryBackend(newWorldStore(), true));
    }

    @AfterEach void teardown() {
        ctx.close();
        main.close();
    }

    @Test void failedSchematicCommitPreservesConcurrentChange() throws Exception {
        Schematic s = Schematic.wrap(ctx, markers(2, 1, 1));
        CountDownLatch applying = new CountDownLatch(1), proceed = new CountDownLatch(1);
        CuboidRegion region = new CuboidRegion(s.min(), s.max());
        OperationHandle<EditResult> h = ctx.submitIo(tc ->
                Applier.run(ctx, s, ExecutionMode.ASYNC, tc, true, false,
                        List.of(region), region.getVolume(), ex -> {
                            applying.countDown();
                            if (!proceed.await(5, TimeUnit.SECONDS)) throw new TimeoutException();
                        }));
        assertTrue(applying.await(5, TimeUnit.SECONDS));
        s.rotate(Rotation.CLOCKWISE_90);
        Schematic.Snapshot concurrent = s.snapshot();
        proceed.countDown();
        assertThrows(OperationFailedException.class, h::join);
        assertSame(concurrent, s.snapshot());
    }

    @Test void cancellationBeforeApplyPreventsApply() throws Exception {
        CountDownLatch ready = new CountDownLatch(1), proceed = new CountDownLatch(1);
        OperationHandle<String> h = ctx.submitIo(tc -> {
            ready.countDown();
            if (!proceed.await(5, TimeUnit.SECONDS)) throw new TimeoutException();
            tc.pointOfNoReturn();
            return "applied";
        });
        assertTrue(ready.await(5, TimeUnit.SECONDS));
        assertTrue(h.cancel());
        proceed.countDown();
        assertThrows(CancellationException.class, h::join);
    }

    @Test void shutdownCompletesQueuedHandlesWithoutInterruptingRunningWork() throws Exception {
        CountDownLatch ready = new CountDownLatch(1), proceed = new CountDownLatch(1);
        OperationHandle<String> running = ctx.submitIo(tc -> {
            ready.countDown();
            if (!proceed.await(5, TimeUnit.SECONDS)) throw new TimeoutException();
            return "finished";
        });
        assertTrue(ready.await(5, TimeUnit.SECONDS));
        OperationHandle<String> queued = ctx.submitIo(tc -> "queued");
        ctx.close();
        proceed.countDown();
        assertTrue(queued.future().isCancelled());
        assertEquals("finished", running.future().get(5, TimeUnit.SECONDS));
    }

    @Test void areaBuildersUseOwningContext() {
        try (SchemixContext limited = SchemixContext.create(
                SchemixConfig.builder().maxVolume(1).build(), main, new MemoryBackend(newWorldStore(), true))) {
            Schematic s = Schematic.wrap(limited, markers(2, 1, 1));
            assertThrows(IllegalArgumentException.class,
                    () -> s.area().fill().with(BlockTypes.STONE).sync().execute());
        }
    }
}
