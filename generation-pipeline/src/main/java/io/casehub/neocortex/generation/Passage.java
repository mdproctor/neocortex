package io.casehub.neocortex.generation;

import java.time.Instant;

public record Passage(
    String text,
    String source,
    String category,
    Instant dateHint
) {
    public Passage {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("text must not be blank");
        }
    }

    public Passage(String text) {
        this(text, null, null, null);
    }
}
