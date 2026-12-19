package net.ifvty.schemix;

/** A schematic could not be read: missing, empty, too large, unsupported or corrupted. */
public class SchematicLoadException extends SchemixException {
    private static final long serialVersionUID = 1L;
    public SchematicLoadException(String message) { super(message); }
    public SchematicLoadException(String message, Throwable cause) { super(message, cause); }
}
