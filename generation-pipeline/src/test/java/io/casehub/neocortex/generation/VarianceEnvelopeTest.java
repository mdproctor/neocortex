package io.casehub.neocortex.generation;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class VarianceEnvelopeTest {

    @Test
    void computesMetricRanges() {
        var baselines = List.of(
                baseline(100, 200, 0.3),
                baseline(110, 220, 0.28),
                baseline(105, 210, 0.31),
                baseline(95, 190, 0.33),
                baseline(100, 200, 0.29));

        var envelope = VarianceEnvelope.compute("darwin", "v1-monolithic", baselines);

        assertThat(envelope.sampleSize()).isEqualTo(5);
        assertThat(envelope.metrics()).containsKey("preGestation.nodes");
        var nodesRange = envelope.metrics().get("preGestation.nodes");
        assertThat(nodesRange.mean()).isEqualTo(102.0);
        assertThat(nodesRange.min()).isEqualTo(95.0);
        assertThat(nodesRange.max()).isEqualTo(110.0);
        assertThat(nodesRange.stdDev()).isGreaterThan(0);
    }

    @Test
    void significanceDetectsRealImprovement() {
        var old = new MetricRange(100.0, 5.0, 90, 110, 0.05);
        var improved = new MetricRange(120.0, 5.0, 110, 130, 0.04);
        assertThat(VarianceEnvelope.isSignificant(old, improved, 5)).isTrue();
    }

    @Test
    void significanceRejectsNoise() {
        var old = new MetricRange(100.0, 5.0, 90, 110, 0.05);
        var noise = new MetricRange(103.0, 5.0, 93, 113, 0.05);
        assertThat(VarianceEnvelope.isSignificant(old, noise, 5)).isFalse();
    }

    private GenerationBaseline baseline(int nodes, int edges, double orphanRatio) {
        var snapshot = new QualitySnapshot(nodes, edges, 50, orphanRatio, 0.5, 10, 20,
                Map.of(), Map.of());
        return new GenerationBaseline("darwin", "v1-monolithic", "generation",
                Instant.now(), 26, snapshot, snapshot);
    }
}
