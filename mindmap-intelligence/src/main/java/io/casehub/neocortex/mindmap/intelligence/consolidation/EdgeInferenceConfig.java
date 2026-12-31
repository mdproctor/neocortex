package io.casehub.neocortex.mindmap.intelligence.consolidation;

import java.util.Map;

public record EdgeInferenceConfig(
    boolean enabled,
    int degreeThreshold,
    int maxCandidates,
    boolean embeddingCandidatesEnabled,
    double embeddingSimilarityThreshold
) {
    public EdgeInferenceConfig(
            int degreeThreshold, int maxCandidates,
            boolean embeddingCandidatesEnabled, double embeddingSimilarityThreshold) {
        this(true, degreeThreshold, maxCandidates,
             embeddingCandidatesEnabled, embeddingSimilarityThreshold);
    }

    public static EdgeInferenceConfig defaults() {
        return new EdgeInferenceConfig(true, 1, 30, false, 0.7);
    }

    public Map<String, Object> toMap() {
        return Map.of("enabled", enabled, "degreeThreshold", degreeThreshold,
            "maxCandidates", maxCandidates, "embeddingCandidatesEnabled", embeddingCandidatesEnabled,
            "embeddingSimilarityThreshold", embeddingSimilarityThreshold);
    }
}
