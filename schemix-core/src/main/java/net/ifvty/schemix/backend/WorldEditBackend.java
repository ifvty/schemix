package net.ifvty.schemix.backend;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.world.World;

/**
 * Backend using only the stable WorldEdit API ({@code WorldEdit#newEditSessionBuilder}).
 * Plain WorldEdit is not thread-safe for world access, so world-touching work is routed to the main thread.
 */
public class WorldEditBackend implements EditBackend {
    @Override public String name() { return "WorldEdit"; }

    @Override public boolean supportsAsyncWorldEdits() { return false; }

    @Override
    public Edit open(World world, boolean fastMode) {
        EditSession session = WorldEdit.getInstance().newEditSessionBuilder().world(world).maxBlocks(-1).build();
        return wrap(session);
    }

    static Edit wrap(EditSession session) {
        return new Edit() {
            @Override public Extent extent() { return session; }
            @Override public void close() { session.close(); }
        };
    }
}
