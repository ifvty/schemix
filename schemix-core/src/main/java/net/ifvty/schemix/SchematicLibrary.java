package net.ifvty.schemix;

import net.ifvty.schemix.op.OperationHandle;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A directory of schematics with explicit load/unload and an optional LRU bound
 * ({@link SchemixConfig#maxLoadedSchematics()}). Concurrent requests for the same name share one load.
 * Names are plain file names (no path separators), which also prevents path traversal.
 */
public final class SchematicLibrary {
    private static final Pattern VALID_NAME = Pattern.compile("[A-Za-z0-9 _\\-][A-Za-z0-9 _.\\-]*");
    private static final String[] EXTENSIONS = {".schem", ".schematic"};

    private final SchemixContext ctx;
    private final Path directory;
    private final int maxLoaded;
    private final LinkedHashMap<String, CompletableFuture<Schematic>> cache = new LinkedHashMap<>(16, 0.75f, true);

    private SchematicLibrary(SchemixContext ctx, Path directory) {
        this.ctx = ctx;
        this.directory = directory.toAbsolutePath().normalize();
        this.maxLoaded = ctx.config().maxLoadedSchematics();
    }

    public static SchematicLibrary of(Path directory) { return of(Schemix.context(), directory); }

    public static SchematicLibrary of(SchemixContext ctx, Path directory) {
        return new SchematicLibrary(Objects.requireNonNull(ctx, "context"), Objects.requireNonNull(directory, "directory"));
    }

    public Path directory() { return directory; }

    /** Lists schematic names (without extension) on a worker thread. */
    public OperationHandle<List<String>> availableAsync() {
        return ctx.submitIo(tc -> {
            if (!Files.isDirectory(directory)) return Collections.<String>emptyList();
            try (Stream<Path> files = Files.list(directory)) {
                return files.filter(Files::isRegularFile)
                        .map(p -> p.getFileName().toString())
                        .filter(n -> Arrays.stream(EXTENSIONS).anyMatch(n::endsWith))
                        .map(n -> n.substring(0, n.lastIndexOf('.')))
                        .distinct().sorted().collect(Collectors.toList());
            } catch (IOException e) {
                throw new SchemixException("Cannot list " + directory + ": " + e, e);
            }
        });
    }

    /**
     * Loads (or returns the already loaded / loading) schematic. The future fails with
     * {@link SchematicLoadException} if the file is missing or corrupted; failed loads are not cached.
     */
    public CompletableFuture<Schematic> load(String name) {
        validateName(name);
        CompletableFuture<Schematic> created;
        synchronized (cache) {
            CompletableFuture<Schematic> existing = cache.get(name);
            if (existing != null) return existing;
            created = new CompletableFuture<>();
            cache.put(name, created);
            evictIfNeeded(name);
        }
        final CompletableFuture<Schematic> mine = created;
        try {
            OperationHandle<Schematic> h = ctx.submitIo(tc -> Schematic.read(ctx, resolve(name)));
            h.future().whenComplete((s, err) -> {
                if (err != null) {
                    synchronized (cache) { cache.remove(name, mine); }
                    mine.completeExceptionally(err);
                } else {
                    s.name(name);
                    mine.complete(s);
                }
            });
        } catch (RuntimeException e) {
            synchronized (cache) { cache.remove(name, mine); }
            mine.completeExceptionally(e);
        }
        return mine;
    }

    /** @return the schematic if it is fully loaded right now */
    public Optional<Schematic> get(String name) {
        validateName(name);
        CompletableFuture<Schematic> f;
        synchronized (cache) { f = cache.get(name); }
        if (f == null || !f.isDone() || f.isCompletedExceptionally()) return Optional.empty();
        return Optional.of(f.join());
    }

    /** Names currently loaded or loading. */
    public Set<String> loaded() { synchronized (cache) { return new LinkedHashSet<>(cache.keySet()); } }

    /** Drops a schematic from memory. Existing references stay valid. */
    public boolean unload(String name) {
        validateName(name);
        synchronized (cache) { return cache.remove(name) != null; }
    }

    public void unloadAll() { synchronized (cache) { cache.clear(); } }

    /** Saves under the given name in this library's directory (default format) and caches the schematic. */
    public OperationHandle<Path> save(String name, Schematic schematic) {
        validateName(name);
        Objects.requireNonNull(schematic, "schematic");
        SchematicFormat f = ctx.config().defaultFormat();
        Path target = directory.resolve(name + "." + f.extension()).normalize();
        ensureInside(target);
        OperationHandle<Path> h = schematic.saveAsync(target, f);
        h.future().thenRun(() -> {
            synchronized (cache) {
                cache.put(name, CompletableFuture.completedFuture(schematic));
                evictIfNeeded(name);
            }
        });
        return h;
    }

    private void evictIfNeeded(String keep) {
        if (maxLoaded <= 0) return;
        Iterator<Map.Entry<String, CompletableFuture<Schematic>>> it = cache.entrySet().iterator();
        while (cache.size() > maxLoaded && it.hasNext()) {
            Map.Entry<String, CompletableFuture<Schematic>> e = it.next();
            if (!e.getKey().equals(keep) && e.getValue().isDone()) it.remove();
        }
    }

    private Path resolve(String name) {
        for (String ext : EXTENSIONS) {
            Path p = directory.resolve(name + ext).normalize();
            ensureInside(p);
            if (Files.isRegularFile(p)) return p;
        }
        throw new SchematicLoadException("No schematic named '" + name + "' in " + directory);
    }

    private void ensureInside(Path p) {
        if (!p.startsWith(directory)) throw new IllegalArgumentException("Path escapes the library directory: " + p);
    }

    private static void validateName(String name) {
        Objects.requireNonNull(name, "name");
        if (!VALID_NAME.matcher(name).matches() || name.contains("..")) {
            throw new IllegalArgumentException("Invalid schematic name '" + name + "' (letters, digits, space, '_', '-', '.' only; no path separators)");
        }
    }
}
