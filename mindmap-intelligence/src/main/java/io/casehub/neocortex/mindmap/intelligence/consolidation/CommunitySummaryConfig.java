package io.casehub.neocortex.mindmap.intelligence.consolidation;

import java.util.Map;

public record CommunitySummaryConfig(boolean enabled, int k, int minClusterSize, int maxPerPass) {

    public CommunitySummaryConfig(int k, int minClusterSize, int maxPerPass) {
        this(true, k, minClusterSize, maxPerPass);
    }

    public static CommunitySummaryConfig defaults() {
        return new CommunitySummaryConfig(true, 3, 3, 10);
    }

    public Map<String, Object> toMap() {
        return Map.of("enabled", enabled, "k", k, "minClusterSize", minClusterSize, "maxPerPass", maxPerPass);
    }
}
