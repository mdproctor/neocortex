package io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory;

import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.mindmap.MindMapStore;

import java.util.List;

interface TrajectoryExtractor {
    String type();
    List<TrajectoryResult> extract(CaseMemoryStore memory, MindMapStore mindMap,
                                   String tenantId, TrajectorySynthesisConfig config);
}
