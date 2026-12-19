import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.World;
import net.ifvty.schemix.*;
import net.ifvty.schemix.op.OperationHandle;
import org.bukkit.Location;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.CompletableFuture;

/** Every snippet shown in README.md lives here so the build proves it compiles. Not shipped. */
final class ReadmeSnippets {
    void quickStart(Location location, Path file) {
        Schematic schematic = Schematic.load(file);                 // blocking IO: call from a worker thread

        schematic.paste(location)
                .rotate(Rotation.CLOCKWISE_90)
                .ignoreAirBlocks(true)
                .async()                                            // default; shown for clarity
                .execute();

        schematic.rotate(Rotation.CLOCKWISE_180);
        schematic.flip(Axis.X);
        schematic.save(file);
    }

    void asyncLoad(Path file, Location location) {
        Schematic.loadAsync(file).future()
                .thenCompose(s -> s.paste(location).execute().future())
                .thenAccept(result -> System.out.println("Pasted " + result.volume() + " blocks"))
                .exceptionally(t -> { t.printStackTrace(); return null; });
    }

    void subRegions(Schematic schematic, Path file) {
        Schematic tower = schematic.copy(0, 0, 0, 7, 15, 7);       // coordinates relative to the min corner
        tower.save(file);
        Schematic removed = schematic.cut(0, 0, 0, 3, 3, 3);       // removed from `schematic`, returned
    }

    void worldRegions(Location a, Location b, Location dest, Path file) {
        Area area = Area.of(a, b);

        Schematic copy = area.copy().execute().join();               // never block the main thread with join()!
        area.cut().execute();
        area.replace().from("stone", "cobblestone").to("deepslate").execute();
        area.fill().with("glass").execute();
        area.clear().execute();
        area.cloneTo(Target.at(dest)).execute();
        area.move(0, 10, 0).execute();
    }

    void undo(Schematic schematic, Location location) {
        schematic.paste(location).undoable().execute().future().thenAccept(result -> {
            UndoHandle undo = result.undo().orElseThrow();
            undo.undo();            // later: restore the previous blocks
            undo.redo();
            undo.close();           // free the snapshot memory
        });
    }

    void controlAndProgress(Schematic schematic, Location location) {
        OperationHandle<EditResult> op = schematic.paste(location).execute();
        op.onProgress(h -> System.out.println(h.stage() + " " + (int) (h.progress() * 100) + "%"));
        boolean cancelled = op.cancel();                            // false once the apply stage has started
    }

    void configuration() {
        SchemixConfig config = SchemixConfig.builder()
                .asyncThreads(4)
                .queueCapacity(512)
                .maxVolume(10_000_000)
                .maxFileBytes(32L * 1024 * 1024)
                .defaultFormat(SchematicFormat.SPONGE_V3)
                .maxLoadedSchematics(64)
                .build();
    }

    void library(Path dir, Location location) {
        SchematicLibrary library = SchematicLibrary.of(dir);
        CompletableFuture<Schematic> castle = library.load("castle");
        castle.thenAccept(s -> s.paste(location).execute());
        library.unload("castle");
    }

    void nonBukkit(World world, Schematic schematic) {
        schematic.paste(Target.of(world, 100, 64, -20)).execute();
        Area.of(world, BlockVector3.at(0, 0, 0), BlockVector3.at(10, 10, 10)).clear().execute();
    }

    void errors(Path file) {
        try {
            Schematic.load(file);
        } catch (SchematicLoadException e) {
            // missing, empty, too large, unsupported, truncated or corrupted
        } catch (ThreadingException e) {
            // blocking IO attempted on the main thread
        }
    }
}
