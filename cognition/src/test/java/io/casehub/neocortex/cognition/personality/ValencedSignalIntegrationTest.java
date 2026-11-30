package io.casehub.neocortex.cognition.personality;

import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.AgentDisposition;
import io.casehub.eidos.api.AgentRegistry;
import io.casehub.eidos.api.DispositionSignalStore;
import io.casehub.eidos.api.DispositionValue;
import io.casehub.neocortex.cognitive.AlmaPadTable;
import io.casehub.neocortex.cognitive.CognitiveEmotion;
import io.casehub.neocortex.cognitive.EmotionSource;
import io.casehub.neocortex.cognitive.EmotionType;
import io.casehub.neocortex.cognition.situational.PersonalityState;
import io.casehub.neocortex.cognition.situational.PersonalityStateService;
import io.casehub.neocortex.memory.relationship.QualitySignal;
import io.casehub.neocortex.mindmap.ConsolidationArtifact;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.neocortex.mindmap.intelligence.consolidation.GoalAffectPhase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ValencedSignalIntegrationTest {

    private static final String TENANT = "t1";
    private static final String AGENT = "agent-1";
    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");

    private DispositionSignalWriter signalWriter;
    private DispositionSignalRecorder recorder;
    private InMemoryMindMapStore mindMapStore;

    @BeforeEach
    void setUp() {
        mindMapStore = new InMemoryMindMapStore();

        var stateService = mock(PersonalityStateService.class);
        when(stateService.read(any(), any(), any())).thenReturn(
                PersonalityState.initial(Set.of("Anxiousness"), NOW));

        var agentRegistry = mock(AgentRegistry.class);
        var descriptor = AgentDescriptor.builder()
                .agentId(AGENT).name("Test").slot("test").tenancyId(TENANT)
                .disposition(AgentDisposition.builder()
                        .socialOrient("cooperative")
                        .dispositionProfile(List.of(
                                new DispositionValue("Ti", 0.35),
                                new DispositionValue("Ne", 0.20)))
                        .build())
                .build();
        when(agentRegistry.findById(AGENT, TENANT)).thenReturn(Optional.of(descriptor));

        var signalStore = mock(DispositionSignalStore.class);
        signalWriter = spy(new DispositionSignalWriter(signalStore, Runnable::run));

        var sources = List.<TraitPressureSource<?>>of(
                new InteractionPressureSource(),
                new GoalOutcomePressureSource());
        recorder = new DispositionSignalRecorder(sources, stateService, agentRegistry, signalWriter);
    }

    @Test
    void interactionSequenceProducesNonZeroActivations() {
        recorder.onInteractionAppraised(new InteractionAppraised(
                TENANT, AGENT, "subject-1", QualitySignal.POSITIVE, NOW));
        recorder.onInteractionAppraised(new InteractionAppraised(
                TENANT, AGENT, "subject-2", QualitySignal.NEGATIVE, NOW.plusSeconds(60)));
        recorder.onInteractionAppraised(new InteractionAppraised(
                TENANT, AGENT, "subject-1", QualitySignal.POSITIVE, NOW.plusSeconds(120)));

        verify(signalWriter, times(3)).enqueue(eq(TENANT), eq(AGENT), any());
        verify(signalWriter, times(2)).enqueue(TENANT, AGENT, List.of("Ti"));
        verify(signalWriter, times(1)).enqueue(TENANT, AGENT, List.of("Ne"));
    }

    @Test
    void goalOutcomeProducesNonZeroActivations() {
        var goalAppraisal = new io.casehub.neocortex.mindmap.GoalAppraisal() {
            @Override
            public List<CognitiveEmotion> appraise(
                    io.casehub.neocortex.mindmap.MindMapNode node,
                    io.casehub.neocortex.mindmap.AppraisalContext ctx) {
                String status = node.property("status").orElse("active");
                EmotionType type = "completed".equals(status)
                        ? EmotionType.SATISFACTION : EmotionType.DISAPPOINTMENT;
                double intensity = 0.72;
                return List.of(new CognitiveEmotion(type, intensity, node.id(),
                        Instant.now(), EmotionSource.INTRINSIC,
                        AlmaPadTable.project(type, intensity)));
            }
        };
        var clock = Clock.fixed(NOW, ZoneOffset.UTC);
        var phase = new GoalAffectPhase(mindMapStore, goalAppraisal, null, clock);

        var sgId = mindMapStore.createSubgraph(
                new SubgraphInput("Goals", SubgraphTypes.GOAL, null), TENANT);
        mindMapStore.addNode(NodeInput.of("Learn Spanish", sgId)
                .withProperties(Map.of("description", "language",
                        "status", "completed", "agent-id", AGENT)), TENANT);
        mindMapStore.addNode(NodeInput.of("Ship feature", sgId)
                .withProperties(Map.of("description", "feature",
                        "status", "abandoned", "agent-id", AGENT)), TENANT);

        phase.beginTick();
        phase.run(TENANT, List.of());
        var artifacts = phase.artifacts();

        assertThat(artifacts).hasSize(2);
        for (var artifact : artifacts) {
            recorder.onGoalOutcome(
                    (ConsolidationArtifact.GoalOutcomeDetected) artifact);
        }

        verify(signalWriter).enqueue(TENANT, AGENT, List.of("Ti"));
        verify(signalWriter).enqueue(TENANT, AGENT, List.of("Ne"));
    }
}
