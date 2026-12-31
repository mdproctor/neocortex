package io.casehub.neocortex.mindmap.intelligence.consolidation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record ExperienceConsolidationConfig(
    boolean enabled,
    double threshold,
    int maxPerPass,
    int minCorroboration,
    boolean llmNaming,
    double evidenceEdgeWeight,
    double evidenceMentionWeight,
    int evidenceEdgeSaturation,
    int evidenceMentionSaturation,
    TextSimilarityConfig textSimilarity
) {
    public record TextSimilarityConfig(boolean enabled, double embeddingThreshold, double keywordThreshold) {
        public static TextSimilarityConfig defaults() {
            return new TextSimilarityConfig(false, 0.8, 0.5);
        }

        public Map<String, Object> toMap() {
            return Map.of("enabled", enabled, "embeddingThreshold", embeddingThreshold,
                          "keywordThreshold", keywordThreshold);
        }
    }

    public ExperienceConsolidationConfig(
            double threshold, int maxPerPass, int minCorroboration, boolean llmNaming,
            double evidenceEdgeWeight, double evidenceMentionWeight,
            int evidenceEdgeSaturation, int evidenceMentionSaturation,
            TextSimilarityConfig textSimilarity) {
        this(true, threshold, maxPerPass, minCorroboration, llmNaming,
             evidenceEdgeWeight, evidenceMentionWeight,
             evidenceEdgeSaturation, evidenceMentionSaturation, textSimilarity);
    }

    public static ExperienceConsolidationConfig defaults() {
        return new ExperienceConsolidationConfig(true, 0.3, 50, 2, false, 0.5, 0.5, 5, 10,
                                                  TextSimilarityConfig.defaults());
    }

    public Map<String, Object> toMap() {
        var map = new LinkedHashMap<String, Object>();
        map.put("enabled", enabled);
        map.put("threshold", threshold);
        map.put("maxPerPass", maxPerPass);
        map.put("minCorroboration", minCorroboration);
        map.put("llmNaming", llmNaming);
        map.put("evidenceEdgeWeight", evidenceEdgeWeight);
        map.put("evidenceMentionWeight", evidenceMentionWeight);
        map.put("evidenceEdgeSaturation", evidenceEdgeSaturation);
        map.put("evidenceMentionSaturation", evidenceMentionSaturation);
        map.put("textSimilarity", textSimilarity.toMap());
        return Collections.unmodifiableMap(map);
    }
}
