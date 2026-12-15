package io.casehub.neocortex.generation.bioml;

public class BiomlParseException extends RuntimeException {

    public BiomlParseException(String message) {
        super(message);
    }

    public BiomlParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
