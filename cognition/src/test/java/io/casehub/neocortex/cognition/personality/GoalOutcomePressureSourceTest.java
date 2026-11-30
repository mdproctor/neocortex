package io.casehub.neocortex.cognition.personality;

import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.AgentDisposition;
import io.casehub.eidos.api.DispositionValue;
import io.casehub.neocortex.cognitive.EmotionType;
import io.casehub.neocortex.mindmap.ConsolidationArtifact;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GoalOutcomePressureSourceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    private static final List<DispositionValue> TI_NE = List.of(
            new DispositionValue("Ti", 0.35), new DispositionValue("Ne", 0.20));

    private final GoalOutcomePressureSource source = new GoalOutcomePressureSource();

    @Test
    void satisfactionActivatesDominant() {
        var event = new ConsolidationArtifact.GoalOutcomeDetected(
                "t1", "agent-1", "g1", "Learn Spanish",
                EmotionType.SATISFACTION, 0.72, "completed", NOW);
        var activations = source.translate(event, descriptor(TI_NE));
        assertThat(activations).hasSize(1);
        assertThat(activations.get(0).functionTerm()).isEqualTo("Ti");
    }

    @Test
    void reliefActivatesAuxiliary() {
        var event = new ConsolidationArtifact.GoalOutcomeDetected(
                "t1", "agent-1", "g1", "Pass exam",
                EmotionType.RELIEF, 0.6, "completed", NOW);
        var activations = source.translate(event, descriptor(TI_NE));
        assertThat(activations).hasSize(1);
        assertThat(activations.get(0).functionTerm()).isEqualTo("Ne");
    }

    @Test
    void disappointmentActivatesAuxiliary() {
        var event = new ConsolidationArtifact.GoalOutcomeDetected(
                "t1", "agent-1", "g1", "Ship feature",
                EmotionType.DISAPPOINTMENT, 0.65, "abandoned", NOW);
        var activations = source.translate(event, descriptor(TI_NE));
        assertThat(activations).hasSize(1);
        assertThat(activations.get(0).functionTerm()).isEqualTo("Ne");
    }

    @Test
    void distressActivatesAuxiliary() {
        var event = new ConsolidationArtifact.GoalOutcomeDetected(
                "t1", "agent-1", "g1", "Survive deadline",
                EmotionType.DISTRESS, 0.8, "abandoned", NOW);
        var activations = source.translate(event, descriptor(TI_NE));
        assertThat(activations).hasSize(1);
        assertThat(activations.get(0).functionTerm()).isEqualTo("Ne");
    }

    @Test
    void unknownEmotionFallsBackToBinary_completedIsDominant() {
        var event = new ConsolidationArtifact.GoalOutcomeDetected(
                "t1", "agent-1", "g1", "Build thing",
                EmotionType.JOY, 0.9, "completed", NOW);
        var activations = source.translate(event, descriptor(TI_NE));
        assertThat(activations.get(0).functionTerm()).isEqualTo("Ti");
    }

    @Test
    void unknownEmotionFallsBackToBinary_abandonedIsAuxiliary() {
        var event = new ConsolidationArtifact.GoalOutcomeDetected(
                "t1", "agent-1", "g1", "Build thing",
                EmotionType.FEAR, 0.5, "abandoned", NOW);
        var activations = source.translate(event, descriptor(TI_NE));
        assertThat(activations.get(0).functionTerm()).isEqualTo("Ne");
    }

    @Test
    void emptyProfileReturnsNoActivations() {
        var event = new ConsolidationArtifact.GoalOutcomeDetected(
                "t1", "agent-1", "g1", "Goal",
                EmotionType.SATISFACTION, 0.7, "completed", NOW);
        var activations = source.translate(event, descriptor(List.of()));
        assertThat(activations).isEmpty();
    }

    @Test
    void singleTermProfile_bothPathsReturnSameTerm() {
        var single = List.of(new DispositionValue("Fi", 0.40));
        var completed = new ConsolidationArtifact.GoalOutcomeDetected(
                "t1", "agent-1", "g1", "Goal",
                EmotionType.SATISFACTION, 0.7, "completed", NOW);
        assertThat(source.translate(completed, descriptor(single)).get(0).functionTerm())
                .isEqualTo("Fi");
        var abandoned = new ConsolidationArtifact.GoalOutcomeDetected(
                "t1", "agent-1", "g1", "Goal",
                EmotionType.DISAPPOINTMENT, 0.5, "abandoned", NOW);
        assertThat(source.translate(abandoned, descriptor(single)).get(0).functionTerm())
                .isEqualTo("Fi");
    }

    private AgentDescriptor descriptor(List<DispositionValue> profile) {
        var disposition = mock(AgentDisposition.class);
        when(disposition.dispositionProfile()).thenReturn(profile);
        var descriptor = mock(AgentDescriptor.class);
        when(descriptor.disposition()).thenReturn(disposition);
        return descriptor;
    }
}
