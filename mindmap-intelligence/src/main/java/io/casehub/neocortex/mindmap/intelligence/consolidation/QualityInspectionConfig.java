package io.casehub.neocortex.mindmap.intelligence.consolidation;

import java.util.LinkedHashMap;
import java.util.Map;

public record QualityInspectionConfig(
    boolean enabled,
    double noiseConfidenceThreshold,
    double weakEdgeConfidenceThreshold,
    double gapIntensityThreshold,
    int maxGapsPerPass,
    double clusteringDefaultRatio,
    int kCoreMinK,
    int maxFindingsPerCategory
) {
    public QualityInspectionConfig(
            double noiseConfidenceThreshold, double weakEdgeConfidenceThreshold,
            double gapIntensityThreshold, int maxGapsPerPass,
            double clusteringDefaultRatio, int kCoreMinK, int maxFindingsPerCategory) {
        this(true, noiseConfidenceThreshold, weakEdgeConfidenceThreshold,
             gapIntensityThreshold, maxGapsPerPass, clusteringDefaultRatio,
             kCoreMinK, maxFindingsPerCategory);
    }

    public static QualityInspectionConfig defaults() {
        return new QualityInspectionConfig(true, 0.2, 0.3, 0.5, 50, 0.5, 2, 100);
    }

    public Map<String, Object> toMap() {
        var map = new LinkedHashMap<String, Object>();
        map.put("enabled", enabled);
        map.put("noiseConfidenceThreshold", noiseConfidenceThreshold);
        map.put("weakEdgeConfidenceThreshold", weakEdgeConfidenceThreshold);
        map.put("gapIntensityThreshold", gapIntensityThreshold);
        map.put("maxGapsPerPass", maxGapsPerPass);
        map.put("clusteringDefaultRatio", clusteringDefaultRatio);
        map.put("kCoreMinK", kCoreMinK);
        map.put("maxFindingsPerCategory", maxFindingsPerCategory);
        return map;
    }
}
