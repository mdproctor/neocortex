package io.casehub.neocortex.mindmap.intelligence.scoring;

import java.util.List;
import java.util.Map;

public record ComparisonMatrix(
    List<String> subjects,
    List<String> dimensions,
    Map<String, ConnectomeReport> reports,
    List<String> noneColumns,
    List<String> thinColumns,
    Map<String, ReportSummary> perSubjectSummary
) {
    public ComparisonMatrix {
        subjects = List.copyOf(subjects);
        dimensions = List.copyOf(dimensions);
        reports = Map.copyOf(reports);
        noneColumns = List.copyOf(noneColumns);
        thinColumns = List.copyOf(thinColumns);
        perSubjectSummary = Map.copyOf(perSubjectSummary);
    }
}
