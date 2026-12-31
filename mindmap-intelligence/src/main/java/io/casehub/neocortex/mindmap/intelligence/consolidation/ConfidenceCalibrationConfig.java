package io.casehub.neocortex.mindmap.intelligence.consolidation;

import java.util.LinkedHashMap;
import java.util.Map;

public record ConfidenceCalibrationConfig(
    boolean enabled,
    int edgeSaturation,
    int mentionSaturation,
    int sourceSaturation,
    double edgeWeight,
    double mentionWeight,
    double diversityWeight
) {
    public ConfidenceCalibrationConfig(
            int edgeSaturation, int mentionSaturation, int sourceSaturation,
            double edgeWeight, double mentionWeight, double diversityWeight) {
        this(true, edgeSaturation, mentionSaturation, sourceSaturation,
             edgeWeight, mentionWeight, diversityWeight);
    }

    public static ConfidenceCalibrationConfig defaults() {
        return new ConfidenceCalibrationConfig(true, 10, 5, 3, 0.4, 0.4, 0.2);
    }

    public Map<String, Object> toMap() {
        var map = new LinkedHashMap<String, Object>();
        map.put("enabled", enabled);
        map.put("edgeSaturation", edgeSaturation);
        map.put("mentionSaturation", mentionSaturation);
        map.put("sourceSaturation", sourceSaturation);
        map.put("edgeWeight", edgeWeight);
        map.put("mentionWeight", mentionWeight);
        map.put("diversityWeight", diversityWeight);
        return map;
    }
}
