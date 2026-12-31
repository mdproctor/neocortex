package io.casehub.neocortex.generation;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PipelineConfigTest {

    @Test
    void pipelineConfigDefaultsHasAllStages() {
        var config = PipelineConfig.defaults();
        assertThat(config.inventory()).isNotNull();
        assertThat(config.authoring()).isNotNull();
        assertThat(config.extraction()).isNotNull();
        assertThat(config.gestation()).isNotNull();
        assertThat(config.assembly()).isNotNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void pipelineConfigToMapContainsAllStages() {
        var map = PipelineConfig.defaults().toMap();
        assertThat(map).containsKeys("inventory", "authoring", "extraction", "gestation", "assembly");
        var gestation = (Map<String, Object>) map.get("gestation");
        assertThat(gestation).containsKeys("enabled", "consolidationPasses", "enrichmentEnabled");
    }

    @Test
    void gestationConfigDefaultsHasAllPhaseConfigs() {
        var map = PipelineConfig.defaults().gestation().toMap();
        assertThat(map).containsKeys(
            "experienceConsolidation", "retokenisation", "schemaDiscovery",
            "subThoughtConsolidation", "behavioralSynthesis", "edgeInference",
            "mergeDetection", "knowledgeEnrichment", "confidenceCalibration",
            "qualityInspection", "qualityRemediation", "communitySummary",
            "concernSnapshot", "contradictionResolution", "trajectorySynthesis");
    }

    @Test
    void generationConfigConvenienceConstructor() {
        var gc = new GenerationConfig("t1", "a1", "Darwin", "darwin");
        assertThat(gc.subject().tenantId()).isEqualTo("t1");
        assertThat(gc.pipeline()).isEqualTo(PipelineConfig.defaults());
    }

    @Test
    void generationConfigSevenArgConstructorBackwardCompat() {
        var gc = new GenerationConfig("t1", "a1", "Darwin", "darwin", 5, false, false);
        assertThat(gc.pipeline().gestation().consolidationPasses()).isEqualTo(5);
        assertThat(gc.pipeline().gestation().enrichmentEnabled()).isFalse();
        assertThat(gc.pipeline().gestation().enabled()).isFalse();
    }

    @Test
    void generationConfigDelegateAccessors() {
        var gc = new GenerationConfig("t1", "a1", "Darwin", "darwin");
        assertThat(gc.tenantId()).isEqualTo("t1");
        assertThat(gc.agentId()).isEqualTo("a1");
        assertThat(gc.subjectName()).isEqualTo("Darwin");
        assertThat(gc.subjectSlug()).isEqualTo("darwin");
        assertThat(gc.consolidationPasses()).isEqualTo(3);
        assertThat(gc.enrichmentEnabled()).isTrue();
        assertThat(gc.gestationEnabled()).isTrue();
    }

    @Test
    void subjectIdentityFields() {
        var si = new SubjectIdentity("t1", "a1", "Darwin", "darwin");
        assertThat(si.tenantId()).isEqualTo("t1");
        assertThat(si.subjectSlug()).isEqualTo("darwin");
    }
}
