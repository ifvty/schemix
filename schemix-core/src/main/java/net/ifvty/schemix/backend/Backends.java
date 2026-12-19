package net.ifvty.schemix.backend;

import net.ifvty.schemix.UnsupportedFeatureException;

/** Detects which WorldEdit flavour is running. */
public final class Backends {
    private Backends() { }

    /** @return true only if FAWE is actually running (class present AND initialised) */
    public static boolean isFaweRunning() {
        try {
            Class<?> fawe = Class.forName("com.fastasyncworldedit.core.Fawe");
            return fawe.getMethod("instance").invoke(null) != null;
        } catch (ReflectiveOperationException | LinkageError e) {
            return false;
        }
    }

    /**
     * @return {@link FaweBackend} when FAWE is running, otherwise {@link WorldEditBackend}
     * @throws UnsupportedFeatureException if no WorldEdit API is on the classpath
     */
    public static EditBackend detect() {
        try {
            Class.forName("com.sk89q.worldedit.WorldEdit");
        } catch (ClassNotFoundException e) {
            throw new UnsupportedFeatureException("WorldEdit or FastAsyncWorldEdit is required but not installed");
        }
        return isFaweRunning() ? new FaweBackend() : new WorldEditBackend();
    }
}
