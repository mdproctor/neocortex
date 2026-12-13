package io.casehub.neocortex.mindmap.intelligence.consolidation;

public record ConfidenceCalibrationConfig(
    int edgeSaturation,
    int mentionSaturation,
    int sourceSaturation,
    double edgeWeight,
    double mentionWeight,
    double diversityWeight
) {}
