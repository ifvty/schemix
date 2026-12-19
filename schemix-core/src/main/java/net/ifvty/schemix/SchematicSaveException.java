package net.ifvty.schemix;

/** A schematic could not be written. */
public class SchematicSaveException extends SchemixException {
    private static final long serialVersionUID = 1L;
    public SchematicSaveException(String message) { super(message); }
    public SchematicSaveException(String message, Throwable cause) { super(message, cause); }
}
