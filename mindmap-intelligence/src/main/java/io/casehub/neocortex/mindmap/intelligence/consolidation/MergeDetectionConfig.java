package io.casehub.neocortex.mindmap.intelligence.consolidation;

import java.util.LinkedHashMap;
import java.util.Map;

public record MergeDetectionConfig(
    boolean enabled,
    double nameThreshold,
    double neighborThreshold,
    double autoMergeThreshold,
    double reviewThreshold,
    double nameWeight,
    double neighborWeight,
    int maxPerPass,
    double candidateMinScore
) {
    public MergeDetectionConfig(
            double nameThreshold, double neighborThreshold, double autoMergeThreshold,
            double reviewThreshold, double nameWeight, double neighborWeight,
            int maxPerPass, double candidateMinScore) {
        this(true, nameThreshold, neighborThreshold, autoMergeThreshold,
             reviewThreshold, nameWeight, neighborWeight, maxPerPass, candidateMinScore);
    }

    public static MergeDetectionConfig defaults() {
        return new MergeDetectionConfig(true, 0.85, 0.3, 0.9, 0.7, 0.6, 0.4, 10, 0.6);
    }

    public Map<String, Object> toMap() {
        var map = new LinkedHashMap<String, Object>();
        map.put("enabled", enabled);
        map.put("nameThreshold", nameThreshold);
        map.put("neighborThreshold", neighborThreshold);
        map.put("autoMergeThreshold", autoMergeThreshold);
        map.put("reviewThreshold", reviewThreshold);
        map.put("nameWeight", nameWeight);
        map.put("neighborWeight", neighborWeight);
        map.put("maxPerPass", maxPerPass);
        map.put("candidateMinScore", candidateMinScore);
        return map;
    }
}
