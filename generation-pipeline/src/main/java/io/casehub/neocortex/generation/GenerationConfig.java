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

public record GenerationConfig(SubjectIdentity subject, PipelineConfig pipeline) {

    public GenerationConfig(String tenantId, String agentId,
                            String subjectName, String subjectSlug) {
        this(new SubjectIdentity(tenantId, agentId, subjectName, subjectSlug),
             PipelineConfig.defaults());
    }

    public GenerationConfig(String tenantId, String agentId,
                            String subjectName, String subjectSlug,
                            int consolidationPasses, boolean enrichmentEnabled,
                            boolean gestationEnabled) {
        this(new SubjectIdentity(tenantId, agentId, subjectName, subjectSlug),
             new PipelineConfig(
                 InventoryConfig.defaults(), AuthoringConfig.defaults(),
                 ExtractionConfig.defaults(),
                 new GestationConfig(gestationEnabled, consolidationPasses, enrichmentEnabled,
                     ExperienceConsolidationConfig.defaults(), RetokenisationConfig.defaults(),
                     SchemaDiscoveryConfig.defaults(), SubThoughtConsolidationConfig.defaults(),
                     BehavioralSynthesisConfig.defaults(), EdgeInferenceConfig.defaults(),
                     MergeDetectionConfig.defaults(), KnowledgeEnrichmentConfig.defaults(),
                     ConfidenceCalibrationConfig.defaults(), QualityInspectionConfig.defaults(),
                     QualityRemediationConfig.defaults(), CommunitySummaryConfig.defaults(),
                     ConcernSnapshotConfig.defaults(), ContradictionResolutionConfig.defaults(),
                     TrajectorySynthesisConfig.defaults()),
                 AssemblyConfig.defaults()));
    }

    public String tenantId() { return subject.tenantId(); }
    public String agentId() { return subject.agentId(); }
    public String subjectName() { return subject.subjectName(); }
    public String subjectSlug() { return subject.subjectSlug(); }
    public int consolidationPasses() { return pipeline.gestation().consolidationPasses(); }
    public boolean enrichmentEnabled() { return pipeline.gestation().enrichmentEnabled(); }
    public boolean gestationEnabled() { return pipeline.gestation().enabled(); }
}
