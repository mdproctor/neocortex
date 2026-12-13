package io.casehub.neocortex.mindmap.intelligence.consolidation;

import java.time.Instant;
import java.util.Map;

public record PassResult(
        int passNumber,
        PhaseOutcome totalOutcome,
        Map<String, PhaseOutcome> perPhase,
        Instant completedAt
) {
    public int totalMutations() {
        return totalOutcome.totalMutations();
    }
}
