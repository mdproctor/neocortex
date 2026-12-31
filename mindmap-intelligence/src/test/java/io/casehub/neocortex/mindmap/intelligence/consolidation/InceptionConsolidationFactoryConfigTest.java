package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory.TrajectorySynthesisConfig;
import io.casehub.platform.api.identity.CurrentPrincipal;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class InceptionConsolidationFactoryConfigTest {

    private final CurrentPrincipal principal = new CurrentPrincipal() {
        @Override public String actorId() { return "actor"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return "test-tenant"; }
        @Override public boolean isCrossTenantAdmin() { return true; }
    };
    private final InMemoryMindMapStore mindMap = new InMemoryMindMapStore();
    private final InMemoryMemoryStore memory = new InMemoryMemoryStore(principal);

    @Test
    void experienceConsolidationAcceptsConfig() {
        var phase = InceptionConsolidationFactory.experienceConsolidation(
                memory, mindMap, ExperienceConsolidationConfig.defaults());
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("experience-consolidation");
    }

    @Test
    void experienceConsolidationDefaultsDelegates() {
        var phase = InceptionConsolidationFactory.experienceConsolidation(memory, mindMap);
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("experience-consolidation");
    }

    @Test
    void schemaDiscoveryAcceptsConfig() {
        var phase = InceptionConsolidationFactory.schemaDiscovery(
                mindMap, SchemaDiscoveryConfig.defaults());
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("schema-discovery");
    }

    @Test
    void retokenisationAcceptsConfig() {
        var phase = InceptionConsolidationFactory.retokenisation(
                memory, mindMap, RetokenisationConfig.defaults());
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("retokenisation");
    }

    @Test
    void subThoughtConsolidationAcceptsConfig() {
        var phase = InceptionConsolidationFactory.subThoughtConsolidation(
                memory, mindMap, SubThoughtConsolidationConfig.defaults());
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("sub-thought-graduation");
    }

    @Test
    void behavioralSynthesisAcceptsConfig() {
        var phase = InceptionConsolidationFactory.behavioralSynthesis(
                mindMap, null, null, BehavioralSynthesisConfig.defaults());
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("behavioral-synthesis");
    }

    @Test
    void edgeInferenceAcceptsConfig() {
        var phase = InceptionConsolidationFactory.edgeInference(
                mindMap, memory, EdgeInferenceConfig.defaults());
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("edge-inference");
    }

    @Test
    void knowledgeEnrichmentAcceptsConfig() {
        var phase = InceptionConsolidationFactory.knowledgeEnrichment(
                mindMap, null, KnowledgeEnrichmentConfig.defaults());
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("knowledge-enrichment");
    }

    @Test
    void confidenceCalibrationAcceptsConfig() {
        var phase = InceptionConsolidationFactory.confidenceCalibration(
                mindMap, memory, ConfidenceCalibrationConfig.defaults());
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("confidence-calibration");
    }

    @Test
    void qualityInspectionAcceptsConfig() {
        var phase = InceptionConsolidationFactory.qualityInspection(
                mindMap, memory, QualityInspectionConfig.defaults());
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("quality-inspection");
    }

    @Test
    void qualityRemediationAcceptsConfig() {
        var inspection = InceptionConsolidationFactory.qualityInspection(mindMap, memory);
        var phase = InceptionConsolidationFactory.qualityRemediation(
                inspection, mindMap, null, QualityRemediationConfig.defaults());
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("quality-remediation");
    }

    @Test
    void communitySummaryAcceptsConfig() {
        var phase = InceptionConsolidationFactory.communitySummary(
                mindMap, CommunitySummaryConfig.defaults());
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("community-summary");
    }

    @Test
    void contradictionResolutionAcceptsConfig() {
        var phase = InceptionConsolidationFactory.contradictionResolution(
                mindMap, ContradictionResolutionConfig.defaults());
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("contradiction-resolution");
    }

    @Test
    void trajectorySynthesisAlreadyAcceptsConfig() {
        var phase = InceptionConsolidationFactory.trajectorySynthesis(
                memory, mindMap, TrajectorySynthesisConfig.defaults(),
                Subject.of("person", "Darwin"));
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("trajectory-synthesis");
    }
}
