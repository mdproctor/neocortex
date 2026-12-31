package io.casehub.neocortex.generation;

import java.util.Map;

public record ExtractionConfig(boolean enabled, int searchLimit) implements PipelineConfigNode {

    public static ExtractionConfig defaults() {
        return new ExtractionConfig(true, 10000);
    }

    @Override
    public Map<String, Object> toMap() {
        return Map.of("enabled", enabled, "searchLimit", searchLimit);
    }
}
