package org.bukkit;
/** COMPILE-CHECK STUB ONLY. */
public interface Server {
    org.bukkit.scheduler.BukkitScheduler getScheduler();
    boolean isPrimaryThread();
    org.bukkit.plugin.PluginManager getPluginManager();
}
