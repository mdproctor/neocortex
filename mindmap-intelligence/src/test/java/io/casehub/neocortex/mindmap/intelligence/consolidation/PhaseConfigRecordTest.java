package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognition.inspection.InspectionSeverity;
import io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory.TrajectorySynthesisConfig;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PhaseConfigRecordTest {

    @Test
    void qualityInspectionDefaults() {
        var config = QualityInspectionConfig.defaults();
        assertThat(config.enabled()).isTrue();
        assertThat(config.noiseConfidenceThreshold()).isEqualTo(0.2);
        assertThat(config.weakEdgeConfidenceThreshold()).isEqualTo(0.3);
        assertThat(config.gapIntensityThreshold()).isEqualTo(0.5);
        assertThat(config.maxGapsPerPass()).isEqualTo(50);
        assertThat(config.clusteringDefaultRatio()).isEqualTo(0.5);
        assertThat(config.kCoreMinK()).isEqualTo(2);
        assertThat(config.maxFindingsPerCategory()).isEqualTo(100);
    }

    @Test
    void qualityInspectionToMap() {
        var map = QualityInspectionConfig.defaults().toMap();
        assertThat(map).containsEntry("enabled", true);
        assertThat(map).containsEntry("noiseConfidenceThreshold", 0.2);
        assertThat(map).containsEntry("maxGapsPerPass", 50);
        assertThat(map).hasSize(8);
    }

    @Test
    void qualityInspectionBackwardCompatConstructor() {
        var config = new QualityInspectionConfig(0.2, 0.3, 0.5, 50, 0.5, 2, 100);
        assertThat(config.enabled()).isTrue();
    }

    @Test
    void qualityRemediationDefaults() {
        var config = QualityRemediationConfig.defaults();
        assertThat(config.enabled()).isTrue();
        assertThat(config.maxPerPass()).isEqualTo(20);
        assertThat(config.minSeverity()).isEqualTo(InspectionSeverity.MEDIUM);
    }

    @Test
    void qualityRemediationToMapSerializesEnum() {
        var map = QualityRemediationConfig.defaults().toMap();
        assertThat(map).containsEntry("enabled", true);
        assertThat(map).containsEntry("minSeverity", "MEDIUM");
        assertThat(map).containsEntry("maxPerPass", 20);
    }

    @Test
    void confidenceCalibrationDefaults() {
        var config = ConfidenceCalibrationConfig.defaults();
        assertThat(config.enabled()).isTrue();
        assertThat(config.edgeSaturation()).isEqualTo(10);
        assertThat(config.mentionSaturation()).isEqualTo(5);
        assertThat(config.sourceSaturation()).isEqualTo(3);
        assertThat(config.edgeWeight()).isEqualTo(0.4);
        assertThat(config.mentionWeight()).isEqualTo(0.4);
        assertThat(config.diversityWeight()).isEqualTo(0.2);
    }

    @Test
    void confidenceCalibrationToMap() {
        var map = ConfidenceCalibrationConfig.defaults().toMap();
        assertThat(map).containsEntry("enabled", true);
        assertThat(map).containsEntry("edgeSaturation", 10);
        assertThat(map).hasSize(7);
    }

    @Test
    void concernSnapshotDefaults() {
        var config = ConcernSnapshotConfig.defaults();
        assertThat(config.enabled()).isTrue();
        assertThat(config.depth()).isEqualTo(ConcernSnapshotDepth.CURRENT_ONLY);
        assertThat(config.maxSnapshotRetention()).isEqualTo(10);
    }

    @Test
    void concernSnapshotToMapSerializesEnum() {
        var map = ConcernSnapshotConfig.defaults().toMap();
        assertThat(map).containsEntry("enabled", true);
        assertThat(map).containsEntry("depth", "CURRENT_ONLY");
    }

    @Test
    void concernSnapshotBackwardCompatConstructor() {
        var config = new ConcernSnapshotConfig(ConcernSnapshotDepth.FULL, 5);
        assertThat(config.enabled()).isTrue();
    }

    @Test
    void trajectorySynthesisToMap() {
        var map = TrajectorySynthesisConfig.defaults().toMap();
        assertThat(map.get("enabledTypes")).isInstanceOf(List.class);
        assertThat((List<?>) map.get("enabledTypes")).hasSize(8);
        assertThat(map).containsEntry("minPoints", 2);
        assertThat(map).containsEntry("trendThreshold", 0.1);
        assertThat(map.get("groupingStrategies")).isInstanceOf(Map.class);
        assertThat(map).containsEntry("enabled", true);
    }

    @Test
    void trajectorySynthesisToAttributesUnchanged() {
        var attrs = TrajectorySynthesisConfig.defaults().toAttributes();
        assertThat(attrs).containsKey("trajectory-config-min-points");
        assertThat(attrs).containsKey("trajectory-config-trend-threshold");
    }

    @Test
    void trajectorySynthesisBackwardCompatConstructor() {
        var config = new TrajectorySynthesisConfig(
                TrajectorySynthesisConfig.ALL_TYPES, 2, 0.1, Map.of());
        assertThat(config.enabled()).isTrue();
    }
}
