package net.ifvty.schemix;

import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat;

/**
 * Supported schematic file formats. Formats are resolved lazily so that a format missing from
 * an older WorldEdit build fails with a clear {@link UnsupportedFeatureException} instead of a linkage error.
 */
public enum SchematicFormat {
    /** Sponge schematic v3 (".schem"). Requires a WorldEdit/FAWE build that supports it. */
    SPONGE_V3("SPONGE_V3_SCHEMATIC", "schem"),
    /** Sponge schematic v2 (".schem"). Supported by every WorldEdit 7.x build. Default for writing. */
    SPONGE_V2("SPONGE_V2_SCHEMATIC", "schem"),
    /** Legacy MCEdit format (".schematic"). Numeric block IDs; prefer Sponge formats. */
    MCEDIT_LEGACY("MCEDIT_SCHEMATIC", "schematic");

    private final String builtInName;
    private final String extension;

    SchematicFormat(String builtInName, String extension) {
        this.builtInName = builtInName;
        this.extension = extension;
    }

    /** @return the conventional file extension without the dot */
    public String extension() { return extension; }

    /** @throws UnsupportedFeatureException if the installed WorldEdit does not provide this format */
    public ClipboardFormat resolve() {
        try {
            return BuiltInClipboardFormat.valueOf(builtInName);
        } catch (IllegalArgumentException e) {
            throw new UnsupportedFeatureException("Format " + name() + " is not supported by the installed WorldEdit/FAWE");
        }
    }
}
