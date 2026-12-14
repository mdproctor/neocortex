package io.casehub.neocortex.generation;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class QualityComparisonTest {

    @Test
    void comparesMultipleSubjects() {
        var darwin = baseline("darwin", 100, 200, 0.3);
        var franklin = baseline("franklin", 80, 150, 0.4);

        var comparison = QualityComparison.compare(List.of(darwin, franklin));

        assertThat(comparison.baselines()).hasSize(2);
        assertThat(comparison.averageMetrics()).containsKey("preGestation.nodes");
        assertThat(comparison.averageMetrics().get("preGestation.nodes")).isEqualTo(90.0);
        assertThat(comparison.averageMetrics().get("preGestation.orphanRatio")).isEqualTo(0.35);
    }

    @Test
    void identifiesOutliers() {
        var darwin = baseline("darwin", 100, 200, 0.3);
        var franklin = baseline("franklin", 80, 150, 0.7);

        var comparison = QualityComparison.compare(List.of(darwin, franklin));

        assertThat(comparison.outlierNotes()).containsKey("franklin");
    }

    @Test
    void singleSubjectProducesNoOutliers() {
        var darwin = baseline("darwin", 100, 200, 0.3);

        var comparison = QualityComparison.compare(List.of(darwin));

        assertThat(comparison.baselines()).hasSize(1);
        assertThat(comparison.outlierNotes()).isEmpty();
    }

    private GenerationBaseline baseline(String subject, int nodes, int edges, double orphanRatio) {
        var snapshot = new QualitySnapshot(nodes, edges, 50, orphanRatio, 0.5, 10, 20,
                Map.of(), Map.of());
        return new GenerationBaseline(subject, "v2-multipass", "generation",
                Instant.now(), 26, snapshot, snapshot);
    }
}
