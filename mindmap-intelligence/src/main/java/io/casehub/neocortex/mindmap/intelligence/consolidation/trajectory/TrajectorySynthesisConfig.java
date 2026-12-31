package io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public record TrajectorySynthesisConfig(
        boolean enabled,
        Set<String> enabledTypes,
        int minPoints,
        double trendThreshold,
        Map<String, GroupingStrategy> groupingStrategies
) {
    public static final Set<String> ALL_TYPES = Set.of(
            "habituation", "defense-patterns", "belief-evolution",
            "relationship-trajectories", "theory-of-mind", "affect-pad",
            "drive", "goal-progress");

    public TrajectorySynthesisConfig {
        enabledTypes = Set.copyOf(enabledTypes);
        groupingStrategies = Map.copyOf(groupingStrategies);
        if (minPoints < 1) throw new IllegalArgumentException("minPoints must be >= 1");
        if (trendThreshold < 0) throw new IllegalArgumentException("trendThreshold must be >= 0");
    }

    public TrajectorySynthesisConfig(Set<String> enabledTypes, int minPoints,
                                      double trendThreshold, Map<String, GroupingStrategy> groupingStrategies) {
        this(true, enabledTypes, minPoints, trendThreshold, groupingStrategies);
    }

    public static TrajectorySynthesisConfig defaults() {
        return new TrajectorySynthesisConfig(true, ALL_TYPES, 2, 0.1, Map.of());
    }

    public boolean isEnabled(String type) {
        return enabledTypes.contains(type);
    }

    public GroupingStrategy groupingFor(String type) {
        return groupingStrategies.getOrDefault(type, GroupingStrategy.PER_ENTITY);
    }

    public Map<String, String> toAttributes() {
        return Map.of(
                "trajectory-config-min-points", String.valueOf(minPoints),
                "trajectory-config-trend-threshold", String.format("%.2f", trendThreshold),
                "trajectory-config-grouping", GroupingStrategy.PER_ENTITY.name());
    }

    public Map<String, String> toAttributes(GroupingStrategy strategy) {
        return Map.of(
                "trajectory-config-min-points", String.valueOf(minPoints),
                "trajectory-config-trend-threshold", String.format("%.2f", trendThreshold),
                "trajectory-config-grouping", strategy.name());
    }

    public Map<String, Object> toMap() {
        var map = new LinkedHashMap<String, Object>();
        map.put("enabled", enabled);
        map.put("enabledTypes", List.copyOf(enabledTypes));
        map.put("minPoints", minPoints);
        map.put("trendThreshold", trendThreshold);
        Map<String, String> strategies = new LinkedHashMap<>();
        groupingStrategies.forEach((k, v) -> strategies.put(k, v.name()));
        map.put("groupingStrategies", strategies);
        return Collections.unmodifiableMap(map);
    }
}
