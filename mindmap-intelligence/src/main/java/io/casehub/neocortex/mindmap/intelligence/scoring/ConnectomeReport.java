package io.casehub.neocortex.mindmap.intelligence.scoring;

import java.util.List;

public record ConnectomeReport(
    String subject,
    int totalMemories,
    int totalNodes,
    int totalEdges,
    List<DimensionScore> dimensions,
    ReportSummary summary
) {
    public ConnectomeReport {
        dimensions = List.copyOf(dimensions);
    }
}
