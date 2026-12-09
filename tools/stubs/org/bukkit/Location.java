package org.bukkit;
/** COMPILE-CHECK STUB ONLY - never shipped. Mirrors the subset of the real Bukkit API used by Schemix and the example. */
public class Location implements Cloneable {
    public Location(World world, double x, double y, double z) { }
    public World getWorld() { return null; }
    public double getX() { return 0; }
    public double getY() { return 0; }
    public double getZ() { return 0; }
    public int getBlockX() { return 0; }
    public int getBlockY() { return 0; }
    public int getBlockZ() { return 0; }
    public Location add(double x, double y, double z) { return this; }
    @Override public Location clone() { return this; }
}
