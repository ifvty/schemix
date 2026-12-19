package net.ifvty.schemix.backend;

import com.sk89q.worldedit.world.World;

/** Strategy that opens edit sessions on worlds. One implementation per WorldEdit flavour. */
public interface EditBackend {
    /** Human readable name, e.g. "WorldEdit" or "FastAsyncWorldEdit". */
    String name();

    /**
     * @return true if world edits may safely be performed off the server thread
     *         (FAWE queues them itself); false if every world touch must happen on the main thread.
     */
    boolean supportsAsyncWorldEdits();

    /** Opens a session for the world. The caller MUST close it (flushes the edit). */
    Edit open(World world, boolean fastMode);
}
