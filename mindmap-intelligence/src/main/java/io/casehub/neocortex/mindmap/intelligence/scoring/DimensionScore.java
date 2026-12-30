package io.casehub.neocortex.mindmap.intelligence.scoring;

public record DimensionScore(
    String dimension,
    RichnessGrade grade,
    int evidenceCount,
    int totalApplicable,
    double coveragePct,
    String detail
) {}
