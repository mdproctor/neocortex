package io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory;

import java.util.Map;

public record TrajectoryResult(
        String type,
        String groupKey,
        TrendDirection trend,
        int dataPoints,
        Map<String, String> attributes
) {
    public TrajectoryResult {
        attributes = Map.copyOf(attributes);
    }
}
