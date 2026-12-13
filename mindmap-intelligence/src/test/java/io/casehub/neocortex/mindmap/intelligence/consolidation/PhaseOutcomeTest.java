package io.casehub.neocortex.mindmap.intelligence.consolidation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PhaseOutcomeTest {

    @Test
    void zeroHasNoMutations() {
        assertThat(PhaseOutcome.ZERO.totalMutations()).isZero();
    }

    @Test
    void totalMutationsSumsAllFields() {
        var outcome = new PhaseOutcome(1, 2, 3, 4, 5);
        assertThat(outcome.totalMutations()).isEqualTo(15);
    }

    @Test
    void plusCombinesOutcomes() {
        var a = new PhaseOutcome(1, 0, 2, 0, 0);
        var b = new PhaseOutcome(0, 3, 0, 1, 0);
        var sum = a.plus(b);
        assertThat(sum.nodesAdded()).isEqualTo(1);
        assertThat(sum.nodesUpdated()).isEqualTo(3);
        assertThat(sum.edgesAdded()).isEqualTo(2);
        assertThat(sum.nodesMerged()).isEqualTo(1);
        assertThat(sum.nodesRemoved()).isZero();
        assertThat(sum.totalMutations()).isEqualTo(7);
    }
}
