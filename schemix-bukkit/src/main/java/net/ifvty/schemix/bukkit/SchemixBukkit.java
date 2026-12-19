package net.ifvty.schemix.bukkit;

import net.ifvty.schemix.Schemix;
import net.ifvty.schemix.SchemixConfig;
import net.ifvty.schemix.SchemixContext;
import net.ifvty.schemix.UnsupportedFeatureException;
import org.bukkit.plugin.Plugin;

import java.util.Objects;

/**
 * One-line bootstrap for Bukkit/Paper plugins.
 * <pre>{@code
 * public void onEnable()  { SchemixBukkit.enable(this); }
 * public void onDisable() { SchemixBukkit.disable(); }
 * }</pre>
 * Your plugin must {@code depend} on WorldEdit (FAWE also satisfies {@code WorldEdit}).
 */
public final class SchemixBukkit {
    private SchemixBukkit() { }

    public static SchemixContext enable(Plugin plugin) { return enable(plugin, SchemixConfig.defaults()); }

    /**
     * @throws UnsupportedFeatureException if neither WorldEdit nor FAWE is installed
     */
    public static SchemixContext enable(Plugin plugin, SchemixConfig config) {
        Objects.requireNonNull(plugin, "plugin");
        Objects.requireNonNull(config, "config");
        if (plugin.getServer().getPluginManager().getPlugin("WorldEdit") == null) {
            throw new UnsupportedFeatureException("WorldEdit or FastAsyncWorldEdit must be installed; add 'depend: [WorldEdit]' to your plugin.yml");
        }
        SchemixContext ctx = Schemix.init(config, new BukkitMainThreadScheduler(plugin));
        plugin.getLogger().info("Schemix enabled using " + ctx.backend().name()
                + (ctx.backend().supportsAsyncWorldEdits() ? " (async world edits)" : " (world edits run on the main thread)"));
        return ctx;
    }

    /** Stops the worker pool. Safe to call more than once. */
    public static void disable() { Schemix.shutdown(); }
}
