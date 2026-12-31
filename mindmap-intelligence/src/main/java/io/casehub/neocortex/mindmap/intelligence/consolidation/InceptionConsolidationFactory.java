package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.mindmap.MindMapStore;

public final class InceptionConsolidationFactory {

    private InceptionConsolidationFactory() {}

    public static ExperienceConsolidationPhase experienceConsolidation(
            CaseMemoryStore memory, MindMapStore mindMap) {
        return experienceConsolidation(memory, mindMap, ExperienceConsolidationConfig.defaults());
    }

    public static ExperienceConsolidationPhase experienceConsolidation(
            CaseMemoryStore memory, MindMapStore mindMap, ExperienceConsolidationConfig config) {
        return new ExperienceConsolidationPhase(memory, mindMap,
                new DefaultGraduationScorer(config.minCorroboration()), new DefaultGraduationClassifier(),
                config.threshold(), config.maxPerPass(), config.minCorroboration());
    }

    public static MergeDetectionPhase mergeDetection(MindMapStore store) {
        return new MergeDetectionPhase(store, null);
    }

    public static RetokenisationPhase retokenisation(CaseMemoryStore memory, MindMapStore mindMap) {
        return retokenisation(memory, mindMap, RetokenisationConfig.defaults());
    }

    public static RetokenisationPhase retokenisation(CaseMemoryStore memory, MindMapStore mindMap,
                                                      RetokenisationConfig config) {
        return new RetokenisationPhase(memory, mindMap,
                                       tenantId -> RetokenisationPhase.buildTrieFromGraph(mindMap, tenantId),
                                       config.maxPerPass());
    }

    public static SchemaDiscoveryPhase schemaDiscovery(MindMapStore mindMap) {
        return schemaDiscovery(mindMap, SchemaDiscoveryConfig.defaults());
    }

    public static SchemaDiscoveryPhase schemaDiscovery(MindMapStore mindMap, SchemaDiscoveryConfig config) {
        return new SchemaDiscoveryPhase(mindMap,
                                        new io.casehub.neocortex.mindmap.intelligence.TypeRegistry(mindMap),
                                        config.threshold(), config.minSamples(), config.requiredThreshold());
    }

    public static SubThoughtConsolidationPhase subThoughtConsolidation(
            CaseMemoryStore memory, MindMapStore mindMap) {
        return subThoughtConsolidation(memory, mindMap, SubThoughtConsolidationConfig.defaults());
    }

    public static SubThoughtConsolidationPhase subThoughtConsolidation(
            CaseMemoryStore memory, MindMapStore mindMap, SubThoughtConsolidationConfig config) {
        return new SubThoughtConsolidationPhase(memory, mindMap, config.minCorroboration());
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

    public static ContradictionResolutionPhase contradictionResolution(MindMapStore store,
                                                                        ContradictionResolutionConfig config) {
        return new ContradictionResolutionPhase(store,
                (io.casehub.platform.agent.session.SessionPipeline) null);
    }

    public static KnowledgeEnrichmentPhase knowledgeEnrichment(
            MindMapStore store, io.casehub.neocortex.mindmap.intelligence.MindMapExtractor extractor) {
        return knowledgeEnrichment(store, extractor, KnowledgeEnrichmentConfig.defaults());
    }

    public static KnowledgeEnrichmentPhase knowledgeEnrichment(
            MindMapStore store, io.casehub.neocortex.mindmap.intelligence.MindMapExtractor extractor,
            KnowledgeEnrichmentConfig config) {
        var gapDetector  = new io.casehub.neocortex.mindmap.intelligence.InformationGapDetector(store);
        var typeRegistry = new io.casehub.neocortex.mindmap.intelligence.TypeRegistry(store);
        return new KnowledgeEnrichmentPhase(store, extractor, gapDetector,
                                            typeRegistry, config.gapIntensityThreshold(), config.maxPerPass());
    }

    public static ConfidenceCalibrationPhase confidenceCalibration(
            MindMapStore store, CaseMemoryStore memory) {
        return confidenceCalibration(store, memory, ConfidenceCalibrationConfig.defaults());
    }

    public static ConfidenceCalibrationPhase confidenceCalibration(
            MindMapStore store, CaseMemoryStore memory, ConfidenceCalibrationConfig config) {
        return new ConfidenceCalibrationPhase(store, memory, config);
    }

    public static QualityInspectionPhase qualityInspection(
            MindMapStore store, CaseMemoryStore memory) {
        return qualityInspection(store, memory, QualityInspectionConfig.defaults());
    }

    public static QualityInspectionPhase qualityInspection(
            MindMapStore store, CaseMemoryStore memory, QualityInspectionConfig config) {
        return new QualityInspectionPhase(store, memory, config);
    }

    public static QualityRemediationPhase qualityRemediation(
            QualityInspectionPhase inspection, MindMapStore store,
            io.casehub.neocortex.mindmap.intelligence.MindMapExtractor extractor) {
        return qualityRemediation(inspection, store, extractor, QualityRemediationConfig.defaults());
    }

    public static QualityRemediationPhase qualityRemediation(
            QualityInspectionPhase inspection, MindMapStore store,
            io.casehub.neocortex.mindmap.intelligence.MindMapExtractor extractor,
            QualityRemediationConfig config) {
        return new QualityRemediationPhase(inspection, store, extractor, config);
    }

    public static QualityRemediationPhase qualityRemediation(
            QualityInspectionPhase inspection, MindMapStore store,
            io.casehub.neocortex.mindmap.intelligence.MindMapExtractor extractor,
            ConcernWriter concernWriter) {
        return qualityRemediation(inspection, store, extractor, concernWriter, QualityRemediationConfig.defaults());
    }

    public static QualityRemediationPhase qualityRemediation(
            QualityInspectionPhase inspection, MindMapStore store,
            io.casehub.neocortex.mindmap.intelligence.MindMapExtractor extractor,
            ConcernWriter concernWriter, QualityRemediationConfig config) {
        return new QualityRemediationPhase(inspection, store, extractor,
                                           config,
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

    public static BehavioralSynthesisPhase behavioralSynthesis(
            MindMapStore store,
            io.casehub.neocortex.caps.CapsEngine capsEngine,
            io.casehub.neocortex.caps.SituationClassifier classifier,
            BehavioralSynthesisConfig config) {
        return new BehavioralSynthesisPhase(store, capsEngine, classifier, config.maxPerPass());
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

    public static EdgeInferencePhase edgeInference(
            MindMapStore store, CaseMemoryStore memory, EdgeInferenceConfig config) {
        return new EdgeInferencePhase(store, memory, config.degreeThreshold(), config.maxCandidates());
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
        return communitySummary(store, CommunitySummaryConfig.defaults());
    }

    public static CommunitySummaryPhase communitySummary(MindMapStore store, CommunitySummaryConfig config) {
        return new CommunitySummaryPhase(store, config.k(), config.minClusterSize(), config.maxPerPass());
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
