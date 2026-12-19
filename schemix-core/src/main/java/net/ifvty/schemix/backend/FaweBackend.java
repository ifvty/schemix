package net.ifvty.schemix.backend;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.world.World;

/**
 * FastAsyncWorldEdit backend. FAWE queues chunk writes itself and is safe to drive from worker threads.
 * This class references FAWE-only builder methods, so it must only be loaded when FAWE is running
 * (see {@link Backends#detect()}).
 */
public class FaweBackend implements EditBackend {
    @Override public String name() { return "FastAsyncWorldEdit"; }

    @Override public boolean supportsAsyncWorldEdits() { return true; }

    @Override
    public Edit open(World world, boolean fastMode) {
        EditSession session = WorldEdit.getInstance().newEditSessionBuilder()
                .world(world)
                .maxBlocks(-1)
                .limitUnlimited()
                .changeSetNull()          // Schemix keeps its own undo snapshots; skip FAWE history
                .allowedRegionsEverywhere()
                .checkMemory(false)
                .fastMode(fastMode)
                .build();
        return WorldEditBackend.wrap(session);
    }
}
