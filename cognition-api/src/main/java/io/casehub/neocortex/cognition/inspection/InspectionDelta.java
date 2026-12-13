package io.casehub.neocortex.cognition.inspection;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

public record InspectionDelta(
        Map<FindingCategory, Integer> previousCounts,
        Map<FindingCategory, Integer> currentCounts,
        Instant previousInspection
) {
    public InspectionDelta {
        previousCounts = Map.copyOf(previousCounts);
        currentCounts = Map.copyOf(currentCounts);
        Objects.requireNonNull(previousInspection, "previousInspection");
    }
}
