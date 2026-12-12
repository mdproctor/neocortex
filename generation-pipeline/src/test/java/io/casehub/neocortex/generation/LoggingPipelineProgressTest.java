package io.casehub.neocortex.generation;

import io.casehub.neocortex.cognition.progress.ProgressScope;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LoggingPipelineProgressTest {

    @Test
    void beginStageReturnsUsableScope() {
        var progress = new LoggingPipelineProgress();
        try (var scope = progress.beginStage("generation", "Processing passages", 10)) {
            assertThat(scope).isNotNull();
            assertThat(scope).isNotSameAs(ProgressScope.NOOP);
        }
    }

    @Test
    void subStagesNestWithoutError() {
        var progress = new LoggingPipelineProgress();
        try (var stage = progress.beginStage("gestation", "Consolidation", 14)) {
            try (var sub = stage.beginSubStage("merge-detection", "Detecting merges", 0)) {
                try (var inner = sub.beginSubStage("discover", "Scanning", 0)) {
                    inner.item(1, 5, 0, "found 5 candidates");
                }
            }
        }
    }

    @Test
    void itemReportsWithoutError() {
        var progress = new LoggingPipelineProgress();
        try (var scope = progress.beginStage("generation", "Processing", 3)) {
            scope.item(1, 1, 0, "passage 1");
            scope.item(2, 2, 0, "passage 2");
            scope.item(3, 2, 1, "passage 3 (failed)");
        }
    }
}
