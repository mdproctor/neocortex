package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.mindmap.MindMapStore;

import java.util.Objects;

public record ScoringContext(
    MindMapStore mindMap,
    CaseMemoryStore memory,
    String tenantId
) {
    public ScoringContext {
        Objects.requireNonNull(mindMap, "mindMap");
        Objects.requireNonNull(memory, "memory");
        Objects.requireNonNull(tenantId, "tenantId");
    }
}
