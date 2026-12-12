package io.casehub.neocortex.cognition.progress;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PipelineProgressTest {

    @Test
    void noopScopeIgnoresAllCalls() {
        var scope = ProgressScope.NOOP;
        scope.item(1, 1, 0, "test");
        var sub = scope.beginSubStage("sub", "sub stage", 5);
        assertThat(sub).isSameAs(ProgressScope.NOOP);
        scope.close();
    }

    @Test
    void noopProgressReturnsNoopScope() {
        var progress = PipelineProgress.NOOP;
        var scope = progress.beginStage("test", "test stage", 10);
        assertThat(scope).isSameAs(ProgressScope.NOOP);
    }

    @Test
    void noopNestsArbitrarilyDeep() {
        var scope = PipelineProgress.NOOP.beginStage("root", "root", 1);
        var sub1 = scope.beginSubStage("a", "a", 0);
        var sub2 = sub1.beginSubStage("b", "b", 0);
        sub2.item(1, 1, 0, "deep");
        assertThat(sub2).isSameAs(ProgressScope.NOOP);
        sub2.close();
        sub1.close();
        scope.close();
    }
}
