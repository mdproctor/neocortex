package io.casehub.neocortex.mindmap.intelligence.consolidation;

import java.util.Map;

public record ContradictionResolutionConfig(
    boolean enabled,
    int maxPerPass
) {
    public ContradictionResolutionConfig(int maxPerPass) {
        this(true, maxPerPass);
    }

    public static ContradictionResolutionConfig defaults() {
        return new ContradictionResolutionConfig(true, 20);
    }

    public Map<String, Object> toMap() {
        return Map.of("enabled", enabled, "maxPerPass", maxPerPass);
    }
}
