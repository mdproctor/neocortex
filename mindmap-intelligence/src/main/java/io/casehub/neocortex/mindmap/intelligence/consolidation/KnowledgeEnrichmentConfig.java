package io.casehub.neocortex.mindmap.intelligence.consolidation;

import java.util.Map;

public record KnowledgeEnrichmentConfig(boolean enabled, double gapIntensityThreshold, int maxPerPass) {

    public KnowledgeEnrichmentConfig(double gapIntensityThreshold, int maxPerPass) {
        this(true, gapIntensityThreshold, maxPerPass);
    }

    public static KnowledgeEnrichmentConfig defaults() {
        return new KnowledgeEnrichmentConfig(true, 0.3, 20);
    }

    public Map<String, Object> toMap() {
        return Map.of("enabled", enabled, "gapIntensityThreshold", gapIntensityThreshold, "maxPerPass", maxPerPass);
    }
}
