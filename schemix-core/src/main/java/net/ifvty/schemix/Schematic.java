package net.ifvty.schemix;

import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardWriter;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.transform.AffineTransform;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.world.World;
import net.ifvty.schemix.backend.Edit;
import net.ifvty.schemix.internal.Engine;
import net.ifvty.schemix.op.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.*;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * An in-memory schematic.
 *
 * <p><b>Thread safety:</b> a Schematic is safe to share between threads. Content is copy-on-write: running
 * operations keep working on the version they started with, and {@link #rotate}/{@link #flip} only change a
 * lightweight transform that is applied lazily when pasting or saving.
 *
 * <p><b>Ownership:</b> {@link #wrap(Clipboard)} takes ownership of the clipboard; do not modify it afterwards.
 */
public final class Schematic implements Space {
    /** Immutable view of the schematic's content and pending transform, as captured at one instant. */
    public static final class Snapshot {
        private final Clipboard clipboard;
        private final AffineTransform transform;
        Snapshot(Clipboard clipboard, AffineTransform transform) { this.clipboard = clipboard; this.transform = transform; }
        public Clipboard clipboard() { return clipboard; }
        public AffineTransform transform() { return transform; }
    }

    private final SchemixContext ctx;
    private final AtomicReference<Snapshot> state;
    private final Map<String, String> attributes = new ConcurrentHashMap<>();
    private volatile String name = "unnamed";
    private volatile Path source;

    private Schematic(SchemixContext ctx, Clipboard clipboard) {
        this.ctx = ctx;
        this.state = new AtomicReference<>(new Snapshot(clipboard, new AffineTransform()));
    }

    // ------------------------------------------------------------------ creation / IO

    public static Schematic wrap(Clipboard clipboard) { return wrap(Schemix.context(), clipboard); }

    public static Schematic wrap(SchemixContext ctx, Clipboard clipboard) {
        return new Schematic(Objects.requireNonNull(ctx, "context"), Objects.requireNonNull(clipboard, "clipboard"));
    }

    /**
     * Loads a schematic, blocking. Format is detected automatically.
     * @throws ThreadingException if called on the main thread (see {@link SchemixConfig#allowMainThreadIo()}); use {@link #loadAsync}
     * @throws SchematicLoadException if the file is missing, empty, too large, unsupported or corrupted
     */
    public static Schematic load(Path path) { return load(Schemix.context(), path); }
    public static Schematic load(java.io.File file) { return load(Objects.requireNonNull(file, "file").toPath()); }

    public static Schematic load(SchemixContext ctx, Path path) {
        ctx.checkBlockingIoAllowed("Schematic.load");
        return read(ctx, path);
    }

    /** Loads on a worker thread. */
    public static OperationHandle<Schematic> loadAsync(Path path) { return loadAsync(Schemix.context(), path); }

    public static OperationHandle<Schematic> loadAsync(SchemixContext ctx, Path path) {
        Objects.requireNonNull(path, "path");
        return ctx.submitIo(tc -> { tc.stage("read", 0.3); return read(ctx, path); });
    }

    /** Reads a schematic of a known format from a stream (the stream is closed). */
    public static Schematic load(SchemixContext ctx, InputStream in, SchematicFormat format) {
        ctx.checkBlockingIoAllowed("Schematic.load");
        try (InputStream is = in; ClipboardReader reader = format.resolve().getReader(is)) {
            return wrap(ctx, reader.read());
        } catch (IOException | RuntimeException e) {
            throw new SchematicLoadException("Failed to read " + format + " schematic (corrupted or wrong format?): " + e, e);
        }
    }

    static Schematic read(SchemixContext ctx, Path path) {
        Objects.requireNonNull(path, "path");
        if (!Files.isRegularFile(path)) throw new SchematicLoadException("Schematic file not found: " + path);
        long size;
        try { size = Files.size(path); } catch (IOException e) { throw new SchematicLoadException("Cannot stat " + path + ": " + e, e); }
        if (size == 0) throw new SchematicLoadException("Schematic file is empty: " + path);
        if (size > ctx.config().maxFileBytes()) {
            throw new SchematicLoadException("Schematic file " + path + " is " + size + " bytes, above the configured limit of " + ctx.config().maxFileBytes());
        }
        if (ctx.config().verifyIntegrity()) verifyGzipIntegrity(path);
        ClipboardFormat format = null;
        try { format = ClipboardFormats.findByFile(path.toFile()); } catch (RuntimeException ignored) { /* fall back to extension */ }
        if (format == null) {
            String n = path.getFileName().toString();
            int dot = n.lastIndexOf('.');
            if (dot >= 0) format = byExtension(n.substring(dot + 1));
        }
        if (format == null) throw new SchematicLoadException("Unsupported or corrupted schematic (no format matched): " + path);
        try (InputStream in = Files.newInputStream(path); ClipboardReader reader = format.getReader(in)) {
            Schematic s = wrap(ctx, reader.read());
            s.source = path;
            String n = path.getFileName().toString();
            int dot = n.lastIndexOf('.');
            s.name = dot > 0 ? n.substring(0, dot) : n;
            return s;
        } catch (IOException | RuntimeException e) {
            throw new SchematicLoadException("Failed to read schematic " + path + " (corrupted?): " + e, e);
        }
    }

    /** Streams through a gzip file once to detect truncation/corruption; non-gzip files are skipped. */
    private static void verifyGzipIntegrity(Path path) {
        try (InputStream raw = Files.newInputStream(path)) {
            int b1 = raw.read(), b2 = raw.read();
            if (b1 != 0x1f || b2 != 0x8b) return;
        } catch (IOException e) {
            throw new SchematicLoadException("Cannot read " + path + ": " + e, e);
        }
        byte[] buf = new byte[64 * 1024];
        try (InputStream in = new java.util.zip.GZIPInputStream(new java.io.BufferedInputStream(Files.newInputStream(path), 64 * 1024))) {
            while (in.read(buf) != -1) { /* drain; the gzip layer validates length and CRC at the end */ }
        } catch (IOException e) {
            throw new SchematicLoadException("Schematic file is truncated or corrupted: " + path + " (" + e.getMessage() + ")", e);
        }
    }

    private static ClipboardFormat byExtension(String ext) {
        for (ClipboardFormat f : ClipboardFormats.getAll()) {
            if (f.getFileExtensions().contains(ext.toLowerCase(java.util.Locale.ROOT))) return f;
        }
        return null;
    }

    /** Saves using {@link SchemixConfig#defaultFormat()}; blocking and atomic (temp file + move). */
    public Path save(Path path) { return save(path, ctx.config().defaultFormat()); }
    public Path save(java.io.File file) { return save(Objects.requireNonNull(file, "file").toPath()); }

    public Path save(Path path, SchematicFormat format) {
        ctx.checkBlockingIoAllowed("Schematic.save");
        return write(path, format);
    }

    public OperationHandle<Path> saveAsync(Path path) { return saveAsync(path, ctx.config().defaultFormat()); }

    public OperationHandle<Path> saveAsync(Path path, SchematicFormat format) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(format, "format");
        return ctx.submitIo(tc -> { tc.stage("write", 0.3); return write(path, format); });
    }

    /** Writes to a stream without closing it. */
    public void write(OutputStream out, SchematicFormat format) {
        Objects.requireNonNull(out, "out");
        ctx.checkBlockingIoAllowed("Schematic.write");
        try {
            Clipboard c = bakedForWrite();
            ClipboardWriter w = format.resolve().getWriter(new NonClosing(out));
            w.write(c);
            w.close();
        } catch (Exception e) {
            throw new SchematicSaveException("Failed to write schematic: " + e, e);
        }
    }

    private Path write(Path path, SchematicFormat format) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(format, "format");
        Path abs = path.toAbsolutePath();
        Path tmp = abs.resolveSibling(abs.getFileName() + ".tmp-" + UUID.randomUUID());
        try {
            Path parent = abs.getParent();
            if (parent != null) Files.createDirectories(parent);
            Clipboard c = bakedForWrite();
            ClipboardFormat f = format.resolve();
            try (OutputStream out = Files.newOutputStream(tmp); ClipboardWriter w = f.getWriter(out)) {
                w.write(c);
            }
            try {
                Files.move(tmp, abs, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, abs, StandardCopyOption.REPLACE_EXISTING);
            }
            return abs;
        } catch (Exception e) {
            throw new SchematicSaveException("Failed to save schematic to " + abs + ": " + e, e);
        } finally {
            try { Files.deleteIfExists(tmp); } catch (IOException ignored) { /* best effort */ }
        }
    }

    private Clipboard bakedForWrite() throws WorldEditException {
        Snapshot s = state.get();
        return s.transform().isIdentity() ? s.clipboard() : Engine.bake(s.clipboard(), s.transform());
    }

    private static final class NonClosing extends java.io.FilterOutputStream {
        NonClosing(OutputStream out) { super(out); }
        @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); }
        @Override public void close() throws IOException { flush(); }
    }

    // ------------------------------------------------------------------ operations

    /** Pastes at a target. Nothing happens until {@code execute()} is called on the returned builder. */
    public PasteBuilder paste(Target target) { return new PasteBuilder(this, target); }
    public PasteBuilder paste(World world, int x, int y, int z) { return paste(Target.of(world, x, y, z)); }
    /** Bukkit/Paper convenience; requires the Bukkit API at runtime. */
    public PasteBuilder paste(org.bukkit.Location location) { return paste(Target.at(location)); }

    /** Rotates the schematic around its origin (lazy; applied when pasting or saving). Returns {@code this}. */
    public Schematic rotate(Rotation rotation) {
        Objects.requireNonNull(rotation, "rotation");
        update(s -> new Snapshot(s.clipboard, Engine.transformOf(rotation, s.transform)));
        return this;
    }

    /** Mirrors the schematic across the given axis through its origin (lazy). Returns {@code this}. */
    public Schematic flip(Axis axis) {
        Objects.requireNonNull(axis, "axis");
        update(s -> new Snapshot(s.clipboard, Engine.flipOf(axis, s.transform)));
        return this;
    }

    /** Discards pending rotations and flips. */
    public Schematic resetTransform() {
        update(s -> new Snapshot(s.clipboard, new AffineTransform()));
        return this;
    }

    /** Moves the paste anchor by an offset without touching any blocks. */
    public Schematic offsetOrigin(int dx, int dy, int dz) {
        mutateClipboard(c -> c.setOrigin(c.getOrigin().add(dx, dy, dz)));
        return this;
    }

    /** Sets the paste anchor to a position relative to the minimum corner (0,0,0 = min corner). */
    public Schematic setOriginRelative(int x, int y, int z) {
        mutateClipboard(c -> c.setOrigin(c.getRegion().getMinimumPoint().add(x, y, z)));
        return this;
    }

    /** The whole schematic as an {@link Area}, for in-place edits such as {@code replace()} or {@code clear()}. */
    public Area area() {
        CuboidRegion r = bakedRegion();
        return Area.of(this, r.getMinimumPoint(), r.getMaximumPoint());
    }

    /** A sub-area; coordinates are relative to the minimum corner (0,0,0 = min corner) and inclusive. */
    public Area area(int x1, int y1, int z1, int x2, int y2, int z2) {
        CuboidRegion r = bakedRegion();
        BlockVector3 min = r.getMinimumPoint();
        BlockVector3 a = min.add(x1, y1, z1), b = min.add(x2, y2, z2);
        CuboidRegion sub = new CuboidRegion(a, b);
        if (!r.contains(sub.getMinimumPoint()) || !r.contains(sub.getMaximumPoint())) {
            throw new IllegalArgumentException("Sub-area is outside the schematic (size " + r.getDimensions() + ")");
        }
        return Area.of(this, a, b);
    }

    /** Copies a sub-area into a new schematic. Synchronous and CPU-bound; for big regions use {@code area(...).copy().execute()}. */
    public Schematic copy(int x1, int y1, int z1, int x2, int y2, int z2) {
        return area(x1, y1, z1, x2, y2, z2).copy().sync().execute().join();
    }

    /** Removes a sub-area from this schematic and returns it as a new schematic. Synchronous. */
    public Schematic cut(int x1, int y1, int z1, int x2, int y2, int z2) {
        return area(x1, y1, z1, x2, y2, z2).cut().sync().execute().join();
    }

    /** Replaces blocks across the whole schematic. */
    public ReplaceBuilder replace() { return area().replace(); }

    /** A cheap independent handle that shares the (never mutated in place) content. */
    public Schematic copy() {
        Schematic c = new Schematic(ctx, state.get().clipboard);
        c.state.set(state.get());
        c.name = name;
        c.attributes.putAll(attributes);
        return c;
    }

    // ------------------------------------------------------------------ inspection

    public SchemixContext context() { return ctx; }
    public Snapshot snapshot() { return state.get(); }

    /** Size in blocks after pending transforms. */
    public BlockVector3 dimensions() { return bakedRegion().getDimensions(); }
    public long volume() { return bakedRegion().getVolume(); }
    /** Absolute coordinates of the minimum corner after transforms. */
    public BlockVector3 min() { return bakedRegion().getMinimumPoint(); }
    public BlockVector3 max() { return bakedRegion().getMaximumPoint(); }
    /** Absolute paste anchor. */
    public BlockVector3 origin() { return state.get().clipboard.getOrigin(); }
    /** Paste anchor relative to the minimum corner. */
    public BlockVector3 originOffset() { return origin().subtract(min()); }
    public int entityCount() { return state.get().clipboard.getEntities().size(); }
    public boolean hasBiomes() { return state.get().clipboard.hasBiomes(); }
    public String name() { return name; }
    public Schematic name(String name) { this.name = Objects.requireNonNull(name, "name"); return this; }
    /** File this schematic was loaded from, or null. */
    public Path source() { return source; }
    /** Free-form, in-memory attributes (not persisted in the file). */
    public Map<String, String> attributes() { return attributes; }
    public Map<String, String> attributesView() { return Collections.unmodifiableMap(attributes); }

    private CuboidRegion bakedRegion() {
        Snapshot s = state.get();
        return Engine.footprint(s.clipboard, s.transform, s.clipboard.getOrigin());
    }

    // ------------------------------------------------------------------ Space implementation (in-place edits on this schematic)

    @Override
    public Edit open(SchemixContext c) {
        final Snapshot s = state.get();
        final Clipboard clone;
        try {
            clone = Engine.bake(s.clipboard, s.transform);
        } catch (WorldEditException e) {
            throw new OperationFailedException("Could not prepare schematic for editing: " + e, e);
        }
        return new Edit() {
            @Override public com.sk89q.worldedit.extent.Extent extent() { return clone; }
            @Override public void close() {
                if (!state.compareAndSet(s, new Snapshot(clone, new AffineTransform()))) {
                    throw new OperationFailedException("Schematic was modified concurrently; edit discarded");
                }
            }
            @Override public void abort() { /* discard the working copy */ }
        };
    }

    @Override
    public Edit openRead(SchemixContext c) {
        Snapshot s = state.get();
        try {
            Clipboard view = s.transform.isIdentity() ? s.clipboard : Engine.bake(s.clipboard, s.transform);
            return Edit.direct(view);
        } catch (WorldEditException e) {
            throw new OperationFailedException("Could not read schematic: " + e, e);
        }
    }

    @Override public boolean touchesWorld() { return false; }

    // ------------------------------------------------------------------ internals

    private void update(java.util.function.UnaryOperator<Snapshot> f) {
        Snapshot cur;
        do { cur = state.get(); } while (!state.compareAndSet(cur, f.apply(cur)));
    }

    private interface ClipboardMutation { void apply(Clipboard c); }

    private void mutateClipboard(ClipboardMutation m) {
        Snapshot cur;
        Snapshot next;
        do {
            cur = state.get();
            try {
                Clipboard c = Engine.bake(cur.clipboard, cur.transform);
                m.apply(c);
                next = new Snapshot(c, new AffineTransform());
            } catch (WorldEditException e) {
                throw new OperationFailedException("Could not modify schematic: " + e, e);
            }
        } while (!state.compareAndSet(cur, next));
    }

    @Override
    public String toString() {
        return "Schematic[" + name + ", " + dimensions() + ", origin=" + origin() + "]";
    }
}
