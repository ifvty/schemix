package net.ifvty.schemix.example;

import net.ifvty.schemix.*;
import net.ifvty.schemix.bukkit.SchemixBukkit;
import net.ifvty.schemix.op.OperationHandle;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Example plugin. Commands (all under /schemix):
 * <ul>
 *   <li>{@code list} - list schematics in the plugin folder</li>
 *   <li>{@code paste <name> [90|180|270] [flipx] [ignoreair]} - paste at your feet, undoable</li>
 *   <li>{@code copy <name> <radius>} - save a cube around you</li>
 *   <li>{@code undo} / {@code redo} - for your last paste</li>
 * </ul>
 */
public final class SchemixExamplePlugin extends JavaPlugin implements CommandExecutor {
    private SchematicLibrary library;
    private final Map<UUID, UndoHandle> lastPaste = new ConcurrentHashMap<>();

    @Override
    public void onEnable() {
        SchemixBukkit.enable(this);
        Path dir = getDataFolder().toPath().resolve("schematics");
        library = SchematicLibrary.of(dir);
        getCommand("schemix").setExecutor(this);
    }

    @Override
    public void onDisable() {
        lastPaste.values().forEach(UndoHandle::close);   // release snapshot memory
        lastPaste.clear();
        library.unloadAll();
        SchemixBukkit.disable();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player) || args.length == 0) return false;
        Player player = (Player) sender;
        switch (args[0].toLowerCase()) {
            case "list": return list(player);
            case "paste": return paste(player, args);
            case "copy": return copy(player, args);
            case "undo": return undo(player, true);
            case "redo": return undo(player, false);
            default: return false;
        }
    }

    private boolean list(Player p) {
        library.availableAsync().future().whenComplete((names, err) -> reply(p, err, () -> "Schematics: " + names));
        return true;
    }

    private boolean paste(Player p, String[] args) {
        if (args.length < 2) return false;
        Location where = p.getLocation();   // read on the main thread, before going async
        Rotation rotation = Rotation.NONE;
        boolean flip = false, ignoreAir = false;
        for (int i = 2; i < args.length; i++) {
            String a = args[i].toLowerCase();
            if (a.equals("flipx")) flip = true;
            else if (a.equals("ignoreair")) ignoreAir = true;
            else try { rotation = Rotation.ofDegrees(Integer.parseInt(a)); } catch (IllegalArgumentException e) { p.sendMessage("Unknown option: " + a); return true; }
        }
        final Rotation rot = rotation;
        final boolean doFlip = flip, ignore = ignoreAir;
        library.load(args[1]).thenCompose(schematic -> {
            var builder = schematic.paste(where).rotate(rot).ignoreAirBlocks(ignore).undoable();
            if (doFlip) builder.flip(Axis.X);
            return builder.execute().future();               // async; FAWE places off-thread, WorldEdit on the main thread
        }).whenComplete((result, err) -> reply(p, err, () -> {
            result.undo().ifPresent(u -> { UndoHandle old = lastPaste.put(p.getUniqueId(), u); if (old != null) old.close(); });
            return "Pasted " + result.volume() + " blocks in " + result.elapsed().toMillis() + "ms";
        }));
        return true;
    }

    private boolean copy(Player p, String[] args) {
        if (args.length < 3) return false;
        final int r;
        try { r = Integer.parseInt(args[2]); } catch (NumberFormatException e) { return false; }
        if (r < 1 || r > 64) { p.sendMessage("Radius must be 1-64"); return true; }
        Location c = p.getLocation();
        Area area = Area.of(c.clone().add(-r, -r, -r), c.clone().add(r, r, r));
        area.copy().name(args[1]).origin(com.sk89q.worldedit.math.BlockVector3.at(c.getBlockX(), c.getBlockY(), c.getBlockZ()))
                .execute().future()
                .thenCompose(s -> library.save(args[1], s).future())
                .whenComplete((path, err) -> reply(p, err, () -> "Saved " + path.getFileName()));
        return true;
    }

    private boolean undo(Player p, boolean undo) {
        UndoHandle h = lastPaste.get(p.getUniqueId());
        if (h == null) { p.sendMessage("Nothing to " + (undo ? "undo" : "redo")); return true; }
        try {
            OperationHandle<EditResult> op = undo ? h.undo() : h.redo();
            op.future().whenComplete((r, err) -> reply(p, err, () -> (undo ? "Undid " : "Redid ") + r.volume() + " blocks"));
        } catch (IllegalStateException e) {
            p.sendMessage(e.getMessage());
        }
        return true;
    }

    /** Completion callbacks may run on a worker thread; hop back to the main thread before touching players. */
    private void reply(Player p, Throwable err, java.util.function.Supplier<String> ok) {
        Bukkit.getScheduler().runTask(this, () -> {
            if (err == null) { p.sendMessage(ok.get()); return; }
            Throwable cause = err.getCause() != null && err instanceof java.util.concurrent.CompletionException ? err.getCause() : err;
            p.sendMessage("Failed: " + cause.getMessage());
        });
    }
}
