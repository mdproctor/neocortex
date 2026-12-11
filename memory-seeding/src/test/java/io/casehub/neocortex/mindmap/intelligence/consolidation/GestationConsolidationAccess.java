package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.mindmap.MindMapStore;

/**
 * Reaches the package-private constructors so consolidation phases can run
 * in the gestation pipeline test without CDI.
 */
public final class GestationConsolidationAccess {

    private GestationConsolidationAccess() {}

    public static ExperienceConsolidationPhase experienceConsolidation(
            CaseMemoryStore memory, MindMapStore mindMap) {
        return new ExperienceConsolidationPhase(memory, mindMap,
                new DefaultGraduationScorer(2),
                new DefaultGraduationClassifier(), 0.3, 50, 2);
    }

    public static MergeDetectionPhase mergeDetection(MindMapStore store) {
        return new MergeDetectionPhase(store, null);
    }
}
