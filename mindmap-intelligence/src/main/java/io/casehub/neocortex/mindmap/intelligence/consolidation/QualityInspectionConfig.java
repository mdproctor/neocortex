package io.casehub.neocortex.mindmap.intelligence.consolidation;

public record QualityInspectionConfig(
    double noiseConfidenceThreshold,
    double weakEdgeConfidenceThreshold,
    double gapIntensityThreshold,
    int maxGapsPerPass,
    double clusteringDefaultRatio,
    int kCoreMinK,
    int maxFindingsPerCategory
) {}
