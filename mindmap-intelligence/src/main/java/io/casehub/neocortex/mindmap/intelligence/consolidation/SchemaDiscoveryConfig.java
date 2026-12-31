package io.casehub.neocortex.mindmap.intelligence.consolidation;

import java.util.Map;

public record SchemaDiscoveryConfig(
    boolean enabled,
    double threshold,
    int minSamples,
    double requiredThreshold
) {
    public SchemaDiscoveryConfig(double threshold, int minSamples, double requiredThreshold) {
        this(true, threshold, minSamples, requiredThreshold);
    }

    public static SchemaDiscoveryConfig defaults() {
        return new SchemaDiscoveryConfig(true, 0.7, 3, 0.9);
    }

    public Map<String, Object> toMap() {
        return Map.of("enabled", enabled, "threshold", threshold,
                       "minSamples", minSamples, "requiredThreshold", requiredThreshold);
    }
}
