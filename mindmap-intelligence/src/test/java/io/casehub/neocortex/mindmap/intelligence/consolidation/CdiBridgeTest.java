package io.casehub.neocortex.mindmap.intelligence.consolidation;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CdiBridgeTest {

    @Test
    void behavioralSynthesisDefaults() {
        var config = BehavioralSynthesisConfig.defaults();
        assertThat(config.enabled()).isTrue();
        assertThat(config.maxPerPass()).isEqualTo(50);
        assertThat(config.emaRetention()).isEqualTo(0.5);
        assertThat(config.reinforcementBoostCap()).isEqualTo(0.5);
        assertThat(config.reinforcementScale()).isEqualTo(20);
        assertThat(config.promptTopK()).isEqualTo(5);
        assertThat(config.displacementDecay()).isEqualTo(0.95);
        assertThat(config.outcomeFeedbackEnabled()).isFalse();
        assertThat(config.outcomeEmaRetention()).isEqualTo(0.8);
        assertThat(config.cautionFloor()).isEqualTo(0.5);
    }

    @Test
    void behavioralSynthesisToMap() {
        var map = BehavioralSynthesisConfig.defaults().toMap();
        assertThat(map).hasSize(10);
        assertThat(map).containsEntry("maxPerPass", 50);
        assertThat(map).containsEntry("outcomeFeedbackEnabled", false);
        assertThat(map).containsEntry("enabled", true);
    }

    @Test
    void experienceConsolidationDefaults() {
        var config = ExperienceConsolidationConfig.defaults();
        assertThat(config.enabled()).isTrue();
        assertThat(config.threshold()).isEqualTo(0.3);
        assertThat(config.maxPerPass()).isEqualTo(50);
        assertThat(config.minCorroboration()).isEqualTo(2);
        assertThat(config.llmNaming()).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void experienceConsolidationToMapIncludesNestedTextSimilarity() {
        var map = ExperienceConsolidationConfig.defaults().toMap();
        assertThat(map).containsKey("textSimilarity");
        var ts = (Map<String, Object>) map.get("textSimilarity");
        assertThat(ts).containsEntry("enabled", false);
        assertThat(ts).containsEntry("embeddingThreshold", 0.8);
        assertThat(ts).containsEntry("keywordThreshold", 0.5);
    }

    @Test
    void edgeInferenceDefaultsEnabledIsTrue() {
        var config = EdgeInferenceConfig.defaults();
        assertThat(config.enabled()).isTrue();
        assertThat(config.degreeThreshold()).isEqualTo(1);
        assertThat(config.maxCandidates()).isEqualTo(30);
    }

    @Test
    void schemaDiscoveryDefaults() {
        var config = SchemaDiscoveryConfig.defaults();
        assertThat(config.enabled()).isTrue();
        assertThat(config.threshold()).isEqualTo(0.7);
        assertThat(config.minSamples()).isEqualTo(3);
        assertThat(config.requiredThreshold()).isEqualTo(0.9);
    }

    @Test
    void mergeDetectionDefaults() {
        var map = MergeDetectionConfig.defaults().toMap();
        assertThat(map).hasSize(9);
        assertThat(map).containsEntry("nameThreshold", 0.85);
        assertThat(map).containsEntry("maxPerPass", 10);
        assertThat(map).containsEntry("enabled", true);
    }

    @Test
    void contradictionResolutionDefaults() {
        var config = ContradictionResolutionConfig.defaults();
        assertThat(config.enabled()).isTrue();
        assertThat(config.maxPerPass()).isEqualTo(20);
    }

    @Test
    void backwardCompatConstructorsDefaultEnabledTrue() {
        assertThat(new BehavioralSynthesisConfig(0.5, 0.5, 20, 50, 5, 0.95, false, 0.8, 0.5).enabled()).isTrue();
        assertThat(new EdgeInferenceConfig(1, 30, false, 0.7).enabled()).isTrue();
        assertThat(new SchemaDiscoveryConfig(0.7, 3, 0.9).enabled()).isTrue();
        assertThat(new MergeDetectionConfig(0.85, 0.3, 0.9, 0.7, 0.6, 0.4, 10, 0.6).enabled()).isTrue();
        assertThat(new ContradictionResolutionConfig(20).enabled()).isTrue();
    }
}
