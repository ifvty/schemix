package net.ifvty.schemix;

/** Immutable runtime configuration. Build one with {@link #builder()} or use {@link #defaults()}. */
public final class SchemixConfig {
    private final int asyncThreads;
    private final int queueCapacity;
    private final long maxFileBytes;
    private final long maxVolume;
    private final boolean allowMainThreadIo;
    private final boolean fastMode;
    private final SchematicFormat defaultFormat;
    private final int maxLoadedSchematics;
    private final boolean verifyIntegrity;

    private SchemixConfig(Builder b) {
        this.asyncThreads = b.asyncThreads;
        this.queueCapacity = b.queueCapacity;
        this.maxFileBytes = b.maxFileBytes;
        this.maxVolume = b.maxVolume;
        this.allowMainThreadIo = b.allowMainThreadIo;
        this.fastMode = b.fastMode;
        this.defaultFormat = b.defaultFormat;
        this.maxLoadedSchematics = b.maxLoadedSchematics;
        this.verifyIntegrity = b.verifyIntegrity;
    }

    public static SchemixConfig defaults() { return builder().build(); }
    public static Builder builder() { return new Builder(); }

    /** Worker threads used for IO and (with FAWE) world editing. */
    public int asyncThreads() { return asyncThreads; }
    /** Max queued tasks; submissions beyond this are rejected with a {@link SchemixException}. */
    public int queueCapacity() { return queueCapacity; }
    /** Files larger than this are refused when loading (protects memory). */
    public long maxFileBytes() { return maxFileBytes; }
    /** Operations touching more blocks than this are refused before they start. */
    public long maxVolume() { return maxVolume; }
    /** If false (default), blocking file IO on the server's main thread throws {@link ThreadingException}. */
    public boolean allowMainThreadIo() { return allowMainThreadIo; }
    /** Ask FAWE for fast mode (skips some side effects). Ignored on plain WorldEdit. */
    public boolean fastMode() { return fastMode; }
    public SchematicFormat defaultFormat() { return defaultFormat; }
    /** LRU bound for {@link SchematicLibrary}; 0 = unbounded. */
    public int maxLoadedSchematics() { return maxLoadedSchematics; }

    /**
     * If true (default), compressed schematic files are fully decompressed once before parsing so that truncated or
     * damaged files are rejected. Needed because WorldEdit/FAWE readers can swallow decompression errors and return
     * a partial clipboard. Costs one extra streaming pass over the file.
     */
    public boolean verifyIntegrity() { return verifyIntegrity; }

    public static final class Builder {
        private int asyncThreads = Math.max(2, Runtime.getRuntime().availableProcessors() / 2);
        private int queueCapacity = 1024;
        private long maxFileBytes = 128L * 1024 * 1024;
        private long maxVolume = 100_000_000L;
        private boolean allowMainThreadIo = false;
        private boolean fastMode = true;
        private SchematicFormat defaultFormat = SchematicFormat.SPONGE_V2;
        private int maxLoadedSchematics = 0;
        private boolean verifyIntegrity = true;

        public Builder asyncThreads(int v) { if (v < 1) throw new IllegalArgumentException("asyncThreads < 1"); asyncThreads = v; return this; }
        public Builder queueCapacity(int v) { if (v < 1) throw new IllegalArgumentException("queueCapacity < 1"); queueCapacity = v; return this; }
        public Builder maxFileBytes(long v) { if (v < 1) throw new IllegalArgumentException("maxFileBytes < 1"); maxFileBytes = v; return this; }
        public Builder maxVolume(long v) { if (v < 1) throw new IllegalArgumentException("maxVolume < 1"); maxVolume = v; return this; }
        public Builder allowMainThreadIo(boolean v) { allowMainThreadIo = v; return this; }
        public Builder fastMode(boolean v) { fastMode = v; return this; }
        public Builder defaultFormat(SchematicFormat v) { defaultFormat = java.util.Objects.requireNonNull(v); return this; }
        public Builder maxLoadedSchematics(int v) { if (v < 0) throw new IllegalArgumentException("maxLoadedSchematics < 0"); maxLoadedSchematics = v; return this; }
        public Builder verifyIntegrity(boolean v) { verifyIntegrity = v; return this; }
        public SchemixConfig build() { return new SchemixConfig(this); }
    }
}
