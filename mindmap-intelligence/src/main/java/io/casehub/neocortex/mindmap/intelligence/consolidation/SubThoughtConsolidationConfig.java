package io.casehub.neocortex.mindmap.intelligence.consolidation;

import java.util.Map;

public record SubThoughtConsolidationConfig(boolean enabled, int minCorroboration) {

    public SubThoughtConsolidationConfig(int minCorroboration) {
        this(true, minCorroboration);
    }

    public static SubThoughtConsolidationConfig defaults() {
        return new SubThoughtConsolidationConfig(true, 2);
    }

    public Map<String, Object> toMap() {
        return Map.of("enabled", enabled, "minCorroboration", minCorroboration);
    }
}
