package net.ifvty.schemix.bukkit;

import net.ifvty.schemix.SchemixException;
import net.ifvty.schemix.backend.MainThreadScheduler;
import org.bukkit.plugin.Plugin;

import java.util.Objects;

/** {@link MainThreadScheduler} backed by the Bukkit scheduler of one plugin. */
final class BukkitMainThreadScheduler implements MainThreadScheduler {
    private final Plugin plugin;

    BukkitMainThreadScheduler(Plugin plugin) { this.plugin = Objects.requireNonNull(plugin, "plugin"); }

    @Override public boolean isPrimaryThread() { return plugin.getServer().isPrimaryThread(); }

    @Override
    public void runSync(Runnable task) {
        if (!plugin.isEnabled()) throw new SchemixException("Plugin " + plugin + " is disabled; cannot schedule main-thread work");
        plugin.getServer().getScheduler().runTask(plugin, task);
    }
}
