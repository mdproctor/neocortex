package io.casehub.neocortex.mindmap.intelligence.consolidation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class NewPhaseConfigTest {

    @Test
    void retokenisationDefaults() {
        var config = RetokenisationConfig.defaults();
        assertThat(config.enabled()).isTrue();
        assertThat(config.maxPerPass()).isEqualTo(50);
    }

    @Test
    void subThoughtConsolidationDefaults() {
        var config = SubThoughtConsolidationConfig.defaults();
        assertThat(config.enabled()).isTrue();
        assertThat(config.minCorroboration()).isEqualTo(2);
    }

    @Test
    void knowledgeEnrichmentDefaults() {
        var config = KnowledgeEnrichmentConfig.defaults();
        assertThat(config.enabled()).isTrue();
        assertThat(config.gapIntensityThreshold()).isEqualTo(0.3);
        assertThat(config.maxPerPass()).isEqualTo(20);
    }

    @Test
    void communitySummaryDefaults() {
        var config = CommunitySummaryConfig.defaults();
        assertThat(config.enabled()).isTrue();
        assertThat(config.k()).isEqualTo(3);
        assertThat(config.minClusterSize()).isEqualTo(3);
        assertThat(config.maxPerPass()).isEqualTo(10);
    }

    @Test
    void allToMapsReturnExpectedSizes() {
        assertThat(RetokenisationConfig.defaults().toMap()).hasSize(2);
        assertThat(SubThoughtConsolidationConfig.defaults().toMap()).hasSize(2);
        assertThat(KnowledgeEnrichmentConfig.defaults().toMap()).hasSize(3);
        assertThat(CommunitySummaryConfig.defaults().toMap()).hasSize(4);
    }

    @Test
    void backwardCompatConstructors() {
        assertThat(new RetokenisationConfig(50).enabled()).isTrue();
        assertThat(new SubThoughtConsolidationConfig(2).enabled()).isTrue();
        assertThat(new KnowledgeEnrichmentConfig(0.3, 20).enabled()).isTrue();
        assertThat(new CommunitySummaryConfig(3, 3, 10).enabled()).isTrue();
    }
}
