package io.casehub.neocortex.mindmap.intelligence.consolidation;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ConvergenceResultTest {

    @Test
    void passResultReportsTotalMutations() {
        var outcome = new PhaseOutcome(5, 3, 10, 2, 1);
        var pass = new PassResult(0, outcome, Map.of("test", outcome), Instant.now());
        assertThat(pass.totalMutations()).isEqualTo(21);
    }

    @Test
    void convergedResultReportsTrue() {
        var pass0 = new PassResult(0, new PhaseOutcome(10, 0, 5, 0, 0), Map.of(), Instant.now());
        var pass1 = new PassResult(1, PhaseOutcome.ZERO, Map.of(), Instant.now());
        var result = new ConvergenceResult(List.of(pass0, pass1), true, 2, "threshold_reached");
        assertThat(result.converged()).isTrue();
        assertThat(result.totalPasses()).isEqualTo(2);
    }

    @Test
    void notConvergedWhenMaxPassesReached() {
        var pass = new PassResult(0, new PhaseOutcome(10, 0, 5, 0, 0), Map.of(), Instant.now());
        var result = new ConvergenceResult(List.of(pass), false, 1, "max_passes");
        assertThat(result.converged()).isFalse();
        assertThat(result.reason()).isEqualTo("max_passes");
    }
}
