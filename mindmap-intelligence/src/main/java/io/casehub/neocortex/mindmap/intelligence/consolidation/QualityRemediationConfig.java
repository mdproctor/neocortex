package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognition.inspection.InspectionSeverity;

import java.util.Map;

public record QualityRemediationConfig(
    boolean enabled,
    int maxPerPass,
    InspectionSeverity minSeverity
) {
    public QualityRemediationConfig(int maxPerPass, InspectionSeverity minSeverity) {
        this(true, maxPerPass, minSeverity);
    }

    public static QualityRemediationConfig defaults() {
        return new QualityRemediationConfig(true, 20, InspectionSeverity.MEDIUM);
    }

    public Map<String, Object> toMap() {
        return Map.of("enabled", enabled, "maxPerPass", maxPerPass, "minSeverity", minSeverity.name());
    }
}
