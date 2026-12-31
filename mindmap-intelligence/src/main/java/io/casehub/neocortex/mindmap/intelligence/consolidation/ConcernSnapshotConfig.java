package io.casehub.neocortex.mindmap.intelligence.consolidation;

import java.util.Map;

public record ConcernSnapshotConfig(
    boolean enabled,
    ConcernSnapshotDepth depth,
    int maxSnapshotRetention
) {
    public ConcernSnapshotConfig {
        if (maxSnapshotRetention < 1) {
            throw new IllegalArgumentException("maxSnapshotRetention must be >= 1");
        }
    }

    public ConcernSnapshotConfig(ConcernSnapshotDepth depth, int maxSnapshotRetention) {
        this(true, depth, maxSnapshotRetention);
    }

    public static ConcernSnapshotConfig defaults() {
        return new ConcernSnapshotConfig(true, ConcernSnapshotDepth.CURRENT_ONLY, 10);
    }

    public Map<String, Object> toMap() {
        return Map.of("enabled", enabled, "depth", depth.name(), "maxSnapshotRetention", maxSnapshotRetention);
    }
}
