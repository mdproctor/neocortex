package io.casehub.neocortex.cognition.inspection;

import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public record InspectionReport(
        String tenantId,
        Instant inspectedAt,
        List<InspectionFinding> findings,
        Map<FindingCategory, CategorySummary> summaries,
        @Nullable InspectionDelta delta
) {
    public InspectionReport {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(inspectedAt, "inspectedAt");
        findings = List.copyOf(findings);
        summaries = Map.copyOf(summaries);
    }
}
