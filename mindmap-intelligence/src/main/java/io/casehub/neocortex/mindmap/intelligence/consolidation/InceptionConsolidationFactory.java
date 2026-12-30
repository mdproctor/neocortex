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

    public static SchemaDiscoveryPhase schemaDiscovery(MindMapStore mindMap) {
        return new SchemaDiscoveryPhase(mindMap,
                                        new io.casehub.neocortex.mindmap.intelligence.TypeRegistry(mindMap),
                                        0.7, 3, 0.9);
    }

    public static SubThoughtConsolidationPhase subThoughtConsolidation(
            CaseMemoryStore memory, MindMapStore mindMap) {
        return new SubThoughtConsolidationPhase(memory, mindMap, 2);
    }

    public static GoalResolutionPhase goalResolution(MindMapStore mindMap) {
        return new GoalResolutionPhase(mindMap,
                                       (goal, ctx, tenant) -> io.casehub.neocortex.mindmap.GoalDecompositionResult.EMPTY,
                                       (agent, tenant) -> java.util.Map.of());
    }

    public static GoalAffectPhase goalAffect(MindMapStore mindMap) {
        return new GoalAffectPhase(mindMap);
    }

    public static GoalPrioritizationPhase goalPrioritization(MindMapStore mindMap) {
        return new GoalPrioritizationPhase(mindMap);
    }

    public static AccessFrequencyPhase accessFrequency(MindMapStore mindMap) {
    return new AccessFrequencyPhase(mindMap, new RetrievalAccessTracker());
}

public static SurfacingAggregationPhase surfacingAggregation(
            MindMapStore mindMap, CaseMemoryStore memory) {
        return new SurfacingAggregationPhase(mindMap, memory);
    }

    public static RecurringThoughtPhase recurringThought(
            CaseMemoryStore memory, MindMapStore mindMap) {
        return new RecurringThoughtPhase(memory, mindMap, null);
    }

    public static ContradictionResolutionPhase contradictionResolution(MindMapStore store) {
        return new ContradictionResolutionPhase(store,
                (io.casehub.platform.agent.session.SessionPipeline) null);
    }

    public static KnowledgeEnrichmentPhase knowledgeEnrichment(
            MindMapStore store, io.casehub.neocortex.mindmap.intelligence.MindMapExtractor extractor) {
        var gapDetector  = new io.casehub.neocortex.mindmap.intelligence.InformationGapDetector(store);
        var typeRegistry = new io.casehub.neocortex.mindmap.intelligence.TypeRegistry(store);
        return new KnowledgeEnrichmentPhase(store, extractor, gapDetector,
                                            typeRegistry, 0.3, 20);
    }

    public static ConfidenceCalibrationPhase confidenceCalibration(
            MindMapStore store, CaseMemoryStore memory) {
        return new ConfidenceCalibrationPhase(store, memory,
                                              new ConfidenceCalibrationConfig(10, 5, 3, 0.4, 0.4, 0.2));
    }

    public static QualityInspectionPhase qualityInspection(
            MindMapStore store, CaseMemoryStore memory) {
        return new QualityInspectionPhase(store, memory,
                                          new QualityInspectionConfig(0.2, 0.3, 0.5, 50, 0.5, 2, 100));
    }

    public static QualityRemediationPhase qualityRemediation(
            QualityInspectionPhase inspection, MindMapStore store,
            io.casehub.neocortex.mindmap.intelligence.MindMapExtractor extractor) {
        return new QualityRemediationPhase(inspection, store, extractor,
                                           new QualityRemediationConfig(20,
                                                                        io.casehub.neocortex.cognition.inspection.InspectionSeverity.MEDIUM));
    }

    public static QualityRemediationPhase qualityRemediation(
            QualityInspectionPhase inspection, MindMapStore store,
            io.casehub.neocortex.mindmap.intelligence.MindMapExtractor extractor,
            ConcernWriter concernWriter) {
        return new QualityRemediationPhase(inspection, store, extractor,
                                           new QualityRemediationConfig(20,
                                                                        io.casehub.neocortex.cognition.inspection.InspectionSeverity.MEDIUM),
                                           concernWriter);
    }

    public static ConcernApplicationPhase concernApplication(
            MindMapStore store, ConcernWriter concernWriter) {
        return new ConcernApplicationPhase(store, concernWriter);
    }

    public static BehavioralSynthesisPhase behavioralSynthesis(
            MindMapStore store,
            io.casehub.neocortex.caps.CapsEngine capsEngine,
            io.casehub.neocortex.caps.SituationClassifier classifier,
            int maxPerPass) {
        return new BehavioralSynthesisPhase(store, capsEngine, classifier, maxPerPass);
    }

    public static DriveProfileDerivationPhase driveProfileDerivation(
            MindMapStore store,
            io.casehub.neocortex.caps.SituationClassifier classifier,
            io.casehub.neocortex.caps.CapsTopology topology) {
        return new DriveProfileDerivationPhase(store, classifier, topology);
    }

    public static EdgeInferencePhase edgeInference(
            MindMapStore store, CaseMemoryStore memory,
            int degreeThreshold, int maxCandidates) {
        return new EdgeInferencePhase(store, memory, degreeThreshold, maxCandidates);
    }

    public static DriveDescriptionGenerationPhase driveDescriptionGeneration(MindMapStore store) {
        return new DriveDescriptionGenerationPhase(store);
    }

    public static SelfStandardDerivationPhase selfStandardDerivation(MindMapStore store) {
        return new SelfStandardDerivationPhase(store);
    }

    public static OtherModelDerivationPhase otherModelDerivation(MindMapStore store) {
        return new OtherModelDerivationPhase(store);
    }

    public static PrioritySignatureDerivationPhase prioritySignatureDerivation(MindMapStore store) {
        return new PrioritySignatureDerivationPhase(store);
    }

    public static SearchBudgetDescriptionGenerationPhase searchBudgetDescriptionGeneration(
            MindMapStore store) {
        return new SearchBudgetDescriptionGenerationPhase(store, null,
                (io.casehub.platform.agent.session.SessionPipeline) null);
    }

    public static CuriosityDescriptionGenerationPhase curiosityDescriptionGeneration(
            MindMapStore store) {
        var gapDetector = new io.casehub.neocortex.mindmap.intelligence.InformationGapDetector(store);
        return new CuriosityDescriptionGenerationPhase(store, gapDetector, null, null);
    }

    public static CommunitySummaryPhase communitySummary(MindMapStore store) {
        return new CommunitySummaryPhase(store, 3, 3, 10);
    }

    public static CuriosityRefreshPhase curiosityRefresh(
            MindMapStore store, CaseMemoryStore memory) {
        var generator = new io.casehub.neocortex.mindmap.intelligence.CuriositySignalGenerator(
                store, memory, io.casehub.neocortex.mindmap.CuriosityConfig.defaults(), null, null);
        return new CuriosityRefreshPhase(generator);
    }

    public static GoalRecognitionPhase goalRecognition(
            MindMapStore store, CaseMemoryStore memory,
            io.casehub.neocortex.mindmap.CognitiveGoalRecognizer recognizer) {
        return new GoalRecognitionPhase(store, memory, recognizer);
    }

    public static io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory.TrajectorySynthesisPhase trajectorySynthesis(
            CaseMemoryStore memory, MindMapStore mindMap,
            io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory.TrajectorySynthesisConfig config,
            io.casehub.neocortex.memory.Subject subject) {
        return new io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory.TrajectorySynthesisPhase(memory, mindMap, config, subject);
    }


}
