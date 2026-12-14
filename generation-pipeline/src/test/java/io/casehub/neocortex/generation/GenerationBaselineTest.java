package io.casehub.neocortex.generation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GenerationBaselineTest {

    @Test
    void baselineRoundTrips(@TempDir Path tmp) throws Exception {
        var snapshot = new QualitySnapshot(100, 200, 50, 0.3, 0.6, 10, 25,
                Map.of("person", 40, "concept", 60),
                Map.of("influenced-by", 80, "created", 120));
        var baseline = new GenerationBaseline("darwin", "v1-monolithic", "generation",
                Instant.parse("2026-12-14T00:00:00Z"), 26, snapshot, snapshot);

        Path file = tmp.resolve("generation-baseline.json");
        BaselineIO.write(baseline, file);
        var loaded = BaselineIO.read(file);

        assertThat(loaded.subject()).isEqualTo("darwin");
        assertThat(loaded.promptVersion()).isEqualTo("v1-monolithic");
        assertThat(loaded.pipeline()).isEqualTo("generation");
        assertThat(loaded.passagesProcessed()).isEqualTo(26);
        assertThat(loaded.preGestation().nodes()).isEqualTo(100);
        assertThat(loaded.preGestation().orphanRatio()).isEqualTo(0.3);
        assertThat(loaded.postGestation().edgesByType()).containsEntry("influenced-by", 80);
    }

    @Test
    void snapshotFieldsAccessible() {
        var snapshot = new QualitySnapshot(10, 20, 5, 0.5, 0.25, 3, 7,
                Map.of("person", 10), Map.of("knows", 20));
        assertThat(snapshot.nodes()).isEqualTo(10);
        assertThat(snapshot.orphanRatio()).isEqualTo(0.5);
        assertThat(snapshot.entityReferenceCoverage()).isEqualTo(0.25);
        assertThat(snapshot.nodesBySubgraph()).containsEntry("person", 10);
    }
}
