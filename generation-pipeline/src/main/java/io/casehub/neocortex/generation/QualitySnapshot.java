package io.casehub.neocortex.generation;

import java.util.Map;

public record QualitySnapshot(
    int nodes,
    int edges,
    int memories,
    double orphanRatio,
    double entityReferenceCoverage,
    int contradictions,
    int lowConfidenceNodes,
    Map<String, Integer> nodesBySubgraph,
    Map<String, Integer> edgesByType
) {}
