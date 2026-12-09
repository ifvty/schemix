package org.bukkit.plugin;
/** COMPILE-CHECK STUB ONLY. */
public interface Plugin {
    org.bukkit.Server getServer();
    boolean isEnabled();
    java.util.logging.Logger getLogger();
    java.io.File getDataFolder();
}
