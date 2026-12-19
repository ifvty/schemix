package net.ifvty.schemix;

/** The requested feature is not supported by the active backend or WorldEdit build. */
public class UnsupportedFeatureException extends SchemixException {
    private static final long serialVersionUID = 1L;
    public UnsupportedFeatureException(String message) { super(message); }
    public UnsupportedFeatureException(String message, Throwable cause) { super(message, cause); }
}
