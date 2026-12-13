package io.casehub.neocortex.cognition.inspection;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public record InspectionFinding(
        FindingCategory category,
        InspectionSeverity severity,
        String description,
        List<String> affectedEntities,
        String question,
        Map<String, String> context
) {
    public InspectionFinding {
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(description, "description");
        affectedEntities = List.copyOf(affectedEntities);
        Objects.requireNonNull(question, "question");
        context = Map.copyOf(context);
    }
}
