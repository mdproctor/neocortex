package io.casehub.neocortex.generation.bioml;

public class BiomlGenerationException extends RuntimeException {

    private final String lastResponse;
    private final boolean truncated;
    private final int attempts;

    public BiomlGenerationException(String message, String lastResponse, boolean truncated, int attempts) {
        super(message);
        this.lastResponse = lastResponse;
        this.truncated = truncated;
        this.attempts = attempts;
    }

    public String lastResponse() { return lastResponse; }
    public boolean truncated() { return truncated; }
    public int attempts() { return attempts; }
}
