package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.mindmap.MindMapStore;

public final class InceptionConsolidationFactory {

    private InceptionConsolidationFactory() {}

    public static ExperienceConsolidationPhase experienceConsolidation(
            CaseMemoryStore memory, MindMapStore mindMap) {
        return new ExperienceConsolidationPhase(memory, mindMap,
                new DefaultGraduationScorer(2), new DefaultGraduationClassifier(),
                0.3, 50, 2);
    }

    public static MergeDetectionPhase mergeDetection(MindMapStore store) {
        return new MergeDetectionPhase(store, null);
    }

    public static RetokenisationPhase retokenisation(CaseMemoryStore memory, MindMapStore mindMap) {
        return new RetokenisationPhase(memory, mindMap,
                                       tenantId -> RetokenisationPhase.buildTrieFromGraph(mindMap, tenantId), 50);
    }

}
