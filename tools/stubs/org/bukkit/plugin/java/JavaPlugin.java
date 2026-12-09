package org.bukkit.plugin.java;
/** COMPILE-CHECK STUB ONLY. */
public abstract class JavaPlugin implements org.bukkit.plugin.Plugin {
    public void onEnable() { }
    public void onDisable() { }
    public org.bukkit.command.PluginCommand getCommand(String name) { return null; }
    public org.bukkit.Server getServer() { return null; }
    public boolean isEnabled() { return true; }
    public java.util.logging.Logger getLogger() { return null; }
    public java.io.File getDataFolder() { return null; }
}
