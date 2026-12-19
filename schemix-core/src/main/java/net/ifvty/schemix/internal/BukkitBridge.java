package net.ifvty.schemix.internal;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.math.BlockVector3;
import net.ifvty.schemix.Area;
import net.ifvty.schemix.Target;
import org.bukkit.Location;

import java.util.Objects;

/** The only class that touches Bukkit types; loaded lazily so the rest of the library works without Bukkit. */
public final class BukkitBridge {
    private BukkitBridge() { }

    public static Target target(Location l) {
        Objects.requireNonNull(l, "location");
        if (l.getWorld() == null) throw new IllegalArgumentException("Location has no world");
        return Target.of(BukkitAdapter.adapt(l.getWorld()), BlockVector3.at(l.getBlockX(), l.getBlockY(), l.getBlockZ()));
    }

    public static Area area(Location a, Location b) {
        Objects.requireNonNull(a, "a");
        Objects.requireNonNull(b, "b");
        if (a.getWorld() == null || !a.getWorld().equals(b.getWorld())) throw new IllegalArgumentException("Both locations must be in the same world");
        return Area.of(BukkitAdapter.adapt(a.getWorld()),
                BlockVector3.at(a.getBlockX(), a.getBlockY(), a.getBlockZ()),
                BlockVector3.at(b.getBlockX(), b.getBlockY(), b.getBlockZ()));
    }
}
