package io.casehub.neocortex.cognition.inspection;

import java.util.Map;
import java.util.Objects;

public record CategorySummary(
        FindingCategory category,
        int count,
        Map<InspectionSeverity, Integer> severityDistribution
) {
    public CategorySummary {
        Objects.requireNonNull(category, "category");
        severityDistribution = Map.copyOf(severityDistribution);
    }
}
