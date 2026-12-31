package io.casehub.neocortex.generation;

import java.util.Map;

public record AuthoringConfig(boolean enabled, int concurrency, int maxRetries) implements PipelineConfigNode {

    public static AuthoringConfig defaults() {
        return new AuthoringConfig(true, 10, 3);
    }

    @Override
    public Map<String, Object> toMap() {
        return Map.of("enabled", enabled, "concurrency", concurrency, "maxRetries", maxRetries);
    }
}
