package io.casehub.neocortex.generation;

import io.casehub.neocortex.mindmap.intelligence.consolidation.BehavioralSynthesisConfig;
import io.casehub.neocortex.mindmap.intelligence.consolidation.CommunitySummaryConfig;
import io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernSnapshotConfig;
import io.casehub.neocortex.mindmap.intelligence.consolidation.ConfidenceCalibrationConfig;
import io.casehub.neocortex.mindmap.intelligence.consolidation.ContradictionResolutionConfig;
import io.casehub.neocortex.mindmap.intelligence.consolidation.EdgeInferenceConfig;
import io.casehub.neocortex.mindmap.intelligence.consolidation.ExperienceConsolidationConfig;
import io.casehub.neocortex.mindmap.intelligence.consolidation.KnowledgeEnrichmentConfig;
import io.casehub.neocortex.mindmap.intelligence.consolidation.MergeDetectionConfig;
import io.casehub.neocortex.mindmap.intelligence.consolidation.QualityInspectionConfig;
import io.casehub.neocortex.mindmap.intelligence.consolidation.QualityRemediationConfig;
import io.casehub.neocortex.mindmap.intelligence.consolidation.RetokenisationConfig;
import io.casehub.neocortex.mindmap.intelligence.consolidation.SchemaDiscoveryConfig;
import io.casehub.neocortex.mindmap.intelligence.consolidation.SubThoughtConsolidationConfig;
import io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory.TrajectorySynthesisConfig;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record GestationConfig(
    boolean enabled,
    int consolidationPasses,
    boolean enrichmentEnabled,
    ExperienceConsolidationConfig experienceConsolidation,
    RetokenisationConfig retokenisation,
    SchemaDiscoveryConfig schemaDiscovery,
    SubThoughtConsolidationConfig subThoughtConsolidation,
    BehavioralSynthesisConfig behavioralSynthesis,
    EdgeInferenceConfig edgeInference,
    MergeDetectionConfig mergeDetection,
    KnowledgeEnrichmentConfig knowledgeEnrichment,
    ConfidenceCalibrationConfig confidenceCalibration,
    QualityInspectionConfig qualityInspection,
    QualityRemediationConfig qualityRemediation,
    CommunitySummaryConfig communitySummary,
    ConcernSnapshotConfig concernSnapshot,
    ContradictionResolutionConfig contradictionResolution,
    TrajectorySynthesisConfig trajectorySynthesis
) implements PipelineConfigNode {

    public static GestationConfig defaults() {
        return new GestationConfig(
            true, 3, true,
            ExperienceConsolidationConfig.defaults(),
            RetokenisationConfig.defaults(),
            SchemaDiscoveryConfig.defaults(),
            SubThoughtConsolidationConfig.defaults(),
            BehavioralSynthesisConfig.defaults(),
            EdgeInferenceConfig.defaults(),
            MergeDetectionConfig.defaults(),
            KnowledgeEnrichmentConfig.defaults(),
            ConfidenceCalibrationConfig.defaults(),
            QualityInspectionConfig.defaults(),
            QualityRemediationConfig.defaults(),
            CommunitySummaryConfig.defaults(),
            ConcernSnapshotConfig.defaults(),
            ContradictionResolutionConfig.defaults(),
            TrajectorySynthesisConfig.defaults());
    }

    @Override
    public Map<String, Object> toMap() {
        var map = new LinkedHashMap<String, Object>();
        map.put("enabled", enabled);
        map.put("consolidationPasses", consolidationPasses);
        map.put("enrichmentEnabled", enrichmentEnabled);
        map.put("experienceConsolidation", experienceConsolidation.toMap());
        map.put("retokenisation", retokenisation.toMap());
        map.put("schemaDiscovery", schemaDiscovery.toMap());
        map.put("subThoughtConsolidation", subThoughtConsolidation.toMap());
        map.put("behavioralSynthesis", behavioralSynthesis.toMap());
        map.put("edgeInference", edgeInference.toMap());
        map.put("mergeDetection", mergeDetection.toMap());
        map.put("knowledgeEnrichment", knowledgeEnrichment.toMap());
        map.put("confidenceCalibration", confidenceCalibration.toMap());
        map.put("qualityInspection", qualityInspection.toMap());
        map.put("qualityRemediation", qualityRemediation.toMap());
        map.put("communitySummary", communitySummary.toMap());
        map.put("concernSnapshot", concernSnapshot.toMap());
        map.put("contradictionResolution", contradictionResolution.toMap());
        map.put("trajectorySynthesis", trajectorySynthesis.toMap());
        return Collections.unmodifiableMap(map);
    }
}
