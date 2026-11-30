package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GoalAffectPhaseTest {

    private InMemoryMindMapStore store;
    private String goalSubgraphId;
    private static final String TENANT = "t1";

    @BeforeEach
    void setUp() {
        store = new InMemoryMindMapStore();
        goalSubgraphId = store.createSubgraph(
                new SubgraphInput("Goals", SubgraphTypes.GOAL, null), TENANT);
    }

    @Test
    void phaseNameAndPriority() {
        var phase = new GoalAffectPhase(store);
        assertThat(phase.name()).isEqualTo("goal-affect");
    }

    @Test
    void highUrgency_increasesArousal() {
        String goalId = store.addNode(NodeInput.of("Urgent goal", goalSubgraphId)
                .withProperties(Map.of("description", "urgent",
                        "status", "active", "urgency", "0.9")), TENANT);

        new GoalAffectPhase(store).run(TENANT, List.of());

        MindMapNode goal = store.getNode(goalId, TENANT);
        assertThat(goal.arousal()).isNotNull();
        assertThat(goal.arousal()).isGreaterThan(0.0);
    }

    @Test
    void blockedGoalWithHighUrgency_causesFrustration() {
        String goalId = store.addNode(NodeInput.of("Blocked goal", goalSubgraphId)
                .withProperties(Map.of("description", "blocked",
                        "status", "blocked", "urgency", "0.9")), TENANT);

        new GoalAffectPhase(store).run(TENANT, List.of());

        MindMapNode goal = store.getNode(goalId, TENANT);
        assertThat(goal.pleasure()).isNotNull();
        assertThat(goal.pleasure()).isLessThan(0.0);
        assertThat(goal.arousal()).isNotNull();
        assertThat(goal.arousal()).isGreaterThan(0.0);
    }

    @Test
    void completedGoal_positivePleasure() {
        String goalId = store.addNode(NodeInput.of("Done goal", goalSubgraphId)
                .withProperties(Map.of("description", "done",
                        "status", "completed")), TENANT);

        new GoalAffectPhase(store).run(TENANT, List.of());

        MindMapNode goal = store.getNode(goalId, TENANT);
        assertThat(goal.pleasure()).isNotNull();
        assertThat(goal.pleasure()).isGreaterThan(0.0);
    }

    @Test
    void dormantGoal_reducedArousal() {
        String goalId = store.addNode(NodeInput.of("Dormant goal", goalSubgraphId)
                .withProperties(Map.of("description", "dormant",
                        "status", "dormant")), TENANT);

        new GoalAffectPhase(store).run(TENANT, List.of());

        MindMapNode goal = store.getNode(goalId, TENANT);
        assertThat(goal.arousal()).isNotNull();
        assertThat(goal.arousal()).isLessThanOrEqualTo(0.0);
    }

    @Test
    void noGoalSubgraph_doesNothing() {
        var emptyStore = new InMemoryMindMapStore();
        new GoalAffectPhase(emptyStore).run(TENANT, List.of());
    }

    @Test
    void dynamicUrgency_drivesArousalForActiveGoal() {
        java.time.Clock clock = java.time.Clock.fixed(
                java.time.Instant.parse("2026-09-23T12:00:00Z"),
                java.time.ZoneOffset.UTC);
        // target-date 1 day away, medium horizon → high dynamic urgency
        String goalId = store.addNode(NodeInput.of("Approaching goal", goalSubgraphId)
                                               .withProperties(Map.of("description", "approaching",
                                                                      "status", "active",
                                                                      "target-date", "2026-09-24T12:00:00Z",
                                                                      "horizon", "medium")), TENANT);

        new GoalAffectPhase(store, clock).run(TENANT, List.of());

        MindMapNode goal = store.getNode(goalId, TENANT);
        // dynamic urgency = 1.0 - (1/7) ≈ 0.857, arousal = urgency * 0.8 ≈ 0.686
        assertThat(goal.arousal()).isNotNull();
        assertThat(goal.arousal()).isGreaterThan(0.5);
    }

    @Test
    void dynamicUrgency_drivesArousalForBlockedGoal() {
        java.time.Clock clock = java.time.Clock.fixed(
                java.time.Instant.parse("2026-09-23T12:00:00Z"),
                java.time.ZoneOffset.UTC);
        // target-date 1 day away, blocked → high frustration
        String goalId = store.addNode(NodeInput.of("Blocked approaching", goalSubgraphId)
                                               .withProperties(Map.of("description", "blocked",
                                                                      "status", "blocked",
                                                                      "target-date", "2026-09-24T12:00:00Z",
                                                                      "horizon", "medium")), TENANT);

        new GoalAffectPhase(store, clock).run(TENANT, List.of());

        MindMapNode goal = store.getNode(goalId, TENANT);
        // dynamic urgency ≈ 0.857, pleasure = -0.4 - (0.857 * 0.4) ≈ -0.743
        assertThat(goal.pleasure()).isNotNull();
        assertThat(goal.pleasure()).isLessThan(-0.5);
        assertThat(goal.arousal()).isNotNull();
        assertThat(goal.arousal()).isGreaterThan(0.5);
    }

    @Test
    void staticUrgency_usedWhenNoTargetDate() {
        java.time.Clock clock = java.time.Clock.fixed(
                java.time.Instant.parse("2026-09-23T12:00:00Z"),
                java.time.ZoneOffset.UTC);
        String goalId = store.addNode(NodeInput.of("Static goal", goalSubgraphId)
                                               .withProperties(Map.of("description", "static",
                                                                      "status", "active",
                                                                      "urgency", "0.5")), TENANT);

        new GoalAffectPhase(store, clock).run(TENANT, List.of());

        MindMapNode goal = store.getNode(goalId, TENANT);
        // arousal = 0.5 * 0.8 = 0.4
        assertThat(goal.arousal()).isNotNull();
        assertThat(goal.arousal()).isCloseTo(0.4, org.assertj.core.api.Assertions.within(0.01));
    }


    @Test
    void occAppraisalStoresEmotionExperienceEvent() {
        var memoryStore = new io.casehub.neocortex.memory.inmem.InMemoryMemoryStore(new io.casehub.platform.api.identity.CurrentPrincipal() {
            @Override public String actorId() { return "test"; }
            @Override public java.util.Set<String> groups() { return java.util.Set.of(); }
            @Override public String tenancyId() { return TENANT; }
            @Override public boolean isCrossTenantAdmin() { return true; }
        });
        io.casehub.neocortex.mindmap.GoalAppraisal appraisal = (node, ctx) -> {
            var emotion = new io.casehub.neocortex.cognitive.CognitiveEmotion(
                    io.casehub.neocortex.cognitive.EmotionType.FEAR, 0.7, node.id(),
                    java.time.Instant.now(), io.casehub.neocortex.cognitive.EmotionSource.INTRINSIC,
                    io.casehub.neocortex.cognitive.AlmaPadTable.project(io.casehub.neocortex.cognitive.EmotionType.FEAR, 0.7));
            return java.util.List.of(emotion);
        };
        var phase = new GoalAffectPhase(store, appraisal, memoryStore,
                                        java.time.Clock.systemUTC());

        String goalId = store.addNode(io.casehub.neocortex.mindmap.NodeInput.of("Scary goal", goalSubgraphId)
                                                                            .withProperties(Map.of("description", "scary", "status", "active", "agent-id", "agent-1")), TENANT);

        phase.run(TENANT, List.of());

        var query = io.casehub.neocortex.memory.MemoryQuery.forSubject(
                io.casehub.neocortex.memory.Subject.of("agent", "agent-1"),
                io.casehub.neocortex.memory.experience.ExperienceEvents.DOMAIN, TENANT);
        var memories = memoryStore.query(query);
        assertThat(memories).hasSize(1);
        assertThat(memories.get(0).attributes().get("emotion-type")).isEqualTo("FEAR");
        assertThat(memories.get(0).attributes().get("emotion-intensity")).isEqualTo("0.7");
    }

    @Test
    void legacyPathDoesNotStoreEmotionEvent() {
        var memoryStore = new io.casehub.neocortex.memory.inmem.InMemoryMemoryStore(new io.casehub.platform.api.identity.CurrentPrincipal() {
            @Override public String actorId() { return "test"; }
            @Override public java.util.Set<String> groups() { return java.util.Set.of(); }
            @Override public String tenancyId() { return TENANT; }
            @Override public boolean isCrossTenantAdmin() { return true; }
        });
        var phase = new GoalAffectPhase(store, null, memoryStore,
                                        java.time.Clock.systemUTC());

        store.addNode(io.casehub.neocortex.mindmap.NodeInput.of("Simple goal", goalSubgraphId)
                                                            .withProperties(Map.of("description", "simple", "status", "active", "agent-id", "agent-1")), TENANT);

        phase.run(TENANT, List.of());

        var query = io.casehub.neocortex.memory.MemoryQuery.forSubject(
                io.casehub.neocortex.memory.Subject.of("agent", "agent-1"),
                io.casehub.neocortex.memory.experience.ExperienceEvents.DOMAIN, TENANT);
        var memories = memoryStore.query(query);
        assertThat(memories).isEmpty();
    }

    @Test
    void occAppraisalWithoutAgentIdDoesNotStoreEvent() {
        var memoryStore = new io.casehub.neocortex.memory.inmem.InMemoryMemoryStore(new io.casehub.platform.api.identity.CurrentPrincipal() {
            @Override public String actorId() { return "test"; }
            @Override public java.util.Set<String> groups() { return java.util.Set.of(); }
            @Override public String tenancyId() { return TENANT; }
            @Override public boolean isCrossTenantAdmin() { return true; }
        });
        io.casehub.neocortex.mindmap.GoalAppraisal appraisal = (node, ctx) -> {
            var emotion = new io.casehub.neocortex.cognitive.CognitiveEmotion(
                    io.casehub.neocortex.cognitive.EmotionType.JOY, 0.8, node.id(),
                    java.time.Instant.now(), io.casehub.neocortex.cognitive.EmotionSource.INTRINSIC,
                    io.casehub.neocortex.cognitive.AlmaPadTable.project(io.casehub.neocortex.cognitive.EmotionType.JOY, 0.8));
            return java.util.List.of(emotion);
        };
        var phase = new GoalAffectPhase(store, appraisal, memoryStore,
                                        java.time.Clock.systemUTC());

        store.addNode(io.casehub.neocortex.mindmap.NodeInput.of("Happy goal", goalSubgraphId)
                                                            .withProperties(Map.of("description", "happy", "status", "active")), TENANT);

        phase.run(TENANT, List.of());

        // No agent-id on node → no emotion event stored (CAPS is per-agent)
        var scan = memoryStore.scan(new io.casehub.neocortex.memory.MemoryScanRequest(
                TENANT, "experience", null, null, 10, null));
        assertThat(scan).isEmpty();
    }

    @Test
    void occAppraisal_storesOutcomeEmotionOnTerminalStatus() {
        io.casehub.neocortex.mindmap.GoalAppraisal appraisal = (node, ctx) -> {
            var emotion = new io.casehub.neocortex.cognitive.CognitiveEmotion(
                    io.casehub.neocortex.cognitive.EmotionType.SATISFACTION, 0.72, node.id(),
                    java.time.Instant.now(), io.casehub.neocortex.cognitive.EmotionSource.INTRINSIC,
                    io.casehub.neocortex.cognitive.AlmaPadTable.project(io.casehub.neocortex.cognitive.EmotionType.SATISFACTION, 0.72));
            return java.util.List.of(emotion);
        };
        var phase = new GoalAffectPhase(store, appraisal, null, java.time.Clock.systemUTC());

        String goalId = store.addNode(io.casehub.neocortex.mindmap.NodeInput.of("Completed goal", goalSubgraphId)
                                                                            .withProperties(Map.of("description", "done", "status", "completed",
                                                                                                   "initial-emotion", "HOPE", "initial-emotion-intensity", "0.85")), TENANT);

        phase.run(TENANT, List.of());

        MindMapNode goal = store.getNode(goalId, TENANT);
        assertThat(goal.property("outcome-emotion")).contains("SATISFACTION");
        assertThat(goal.property("outcome-emotion-intensity")).contains("0.72");
        assertThat(goal.property("emotion-gap")).contains("-0.13");
    }

    @Test
    void occAppraisal_doesNotOverwriteExistingOutcomeEmotion() {
        io.casehub.neocortex.mindmap.GoalAppraisal appraisal = (node, ctx) -> {
            var emotion = new io.casehub.neocortex.cognitive.CognitiveEmotion(
                    io.casehub.neocortex.cognitive.EmotionType.SATISFACTION, 0.90, node.id(),
                    java.time.Instant.now(), io.casehub.neocortex.cognitive.EmotionSource.INTRINSIC,
                    io.casehub.neocortex.cognitive.AlmaPadTable.project(io.casehub.neocortex.cognitive.EmotionType.SATISFACTION, 0.90));
            return java.util.List.of(emotion);
        };
        var phase = new GoalAffectPhase(store, appraisal, null, java.time.Clock.systemUTC());

        String goalId = store.addNode(io.casehub.neocortex.mindmap.NodeInput.of("Already recorded", goalSubgraphId)
                                                                            .withProperties(Map.of("description", "done", "status", "completed",
                                                                                                   "outcome-emotion", "SATISFACTION", "outcome-emotion-intensity", "0.72")), TENANT);

        phase.run(TENANT, List.of());

        MindMapNode goal = store.getNode(goalId, TENANT);
        assertThat(goal.property("outcome-emotion-intensity")).contains("0.72");
    }


    @Test
    void occAppraisal_emitsGoalOutcomeDetectedOnCompletion() {
        io.casehub.neocortex.mindmap.GoalAppraisal appraisal = (node, ctx) -> {
            var emotion = new io.casehub.neocortex.cognitive.CognitiveEmotion(
                    io.casehub.neocortex.cognitive.EmotionType.SATISFACTION, 0.72, node.id(),
                    java.time.Instant.now(), io.casehub.neocortex.cognitive.EmotionSource.INTRINSIC,
                    io.casehub.neocortex.cognitive.AlmaPadTable.project(
                            io.casehub.neocortex.cognitive.EmotionType.SATISFACTION, 0.72));
            return java.util.List.of(emotion);
        };
        var clock = java.time.Clock.fixed(java.time.Instant.parse("2026-11-30T12:00:00Z"),
                                          java.time.ZoneOffset.UTC);
        var phase = new GoalAffectPhase(store, appraisal, null, clock);
        phase.beginTick();

        store.addNode(io.casehub.neocortex.mindmap.NodeInput.of("Done goal", goalSubgraphId)
                                                            .withProperties(Map.of("description", "done", "status", "completed",
                                                                                   "agent-id", "agent-1")), TENANT);

        phase.run(TENANT, List.of());

        var artifacts = phase.artifacts();
        assertThat(artifacts).hasSize(1);
        var goal = (io.casehub.neocortex.mindmap.ConsolidationArtifact.GoalOutcomeDetected)
                           artifacts.get(0);
        assertThat(goal.agentId()).isEqualTo("agent-1");
        assertThat(goal.outcomeEmotion())
                .isEqualTo(io.casehub.neocortex.cognitive.EmotionType.SATISFACTION);
        assertThat(goal.goalStatus()).isEqualTo("completed");
    }

    @Test
    void occAppraisal_emitsGoalOutcomeDetectedOnAbandonment() {
        io.casehub.neocortex.mindmap.GoalAppraisal appraisal = (node, ctx) -> {
            var emotion = new io.casehub.neocortex.cognitive.CognitiveEmotion(
                    io.casehub.neocortex.cognitive.EmotionType.DISAPPOINTMENT, 0.65, node.id(),
                    java.time.Instant.now(), io.casehub.neocortex.cognitive.EmotionSource.INTRINSIC,
                    io.casehub.neocortex.cognitive.AlmaPadTable.project(
                            io.casehub.neocortex.cognitive.EmotionType.DISAPPOINTMENT, 0.65));
            return java.util.List.of(emotion);
        };
        var clock = java.time.Clock.fixed(java.time.Instant.parse("2026-11-30T12:00:00Z"),
                                          java.time.ZoneOffset.UTC);
        var phase = new GoalAffectPhase(store, appraisal, null, clock);
        phase.beginTick();

        store.addNode(io.casehub.neocortex.mindmap.NodeInput.of("Abandoned goal", goalSubgraphId)
                                                            .withProperties(Map.of("description", "gave up", "status", "abandoned",
                                                                                   "agent-id", "agent-1")), TENANT);

        phase.run(TENANT, List.of());

        var artifacts = phase.artifacts();
        assertThat(artifacts).hasSize(1);
        var goal = (io.casehub.neocortex.mindmap.ConsolidationArtifact.GoalOutcomeDetected)
                           artifacts.get(0);
        assertThat(goal.outcomeEmotion())
                .isEqualTo(io.casehub.neocortex.cognitive.EmotionType.DISAPPOINTMENT);
        assertThat(goal.goalStatus()).isEqualTo("abandoned");
    }

    @Test
    void occAppraisal_dormantGoalDoesNotEmitArtifact() {
        io.casehub.neocortex.mindmap.GoalAppraisal appraisal = (node, ctx) -> {
            var emotion = new io.casehub.neocortex.cognitive.CognitiveEmotion(
                    io.casehub.neocortex.cognitive.EmotionType.DISTRESS, 0.3, node.id(),
                    java.time.Instant.now(), io.casehub.neocortex.cognitive.EmotionSource.INTRINSIC,
                    io.casehub.neocortex.cognitive.AlmaPadTable.project(
                            io.casehub.neocortex.cognitive.EmotionType.DISTRESS, 0.3));
            return java.util.List.of(emotion);
        };
        var clock = java.time.Clock.fixed(java.time.Instant.parse("2026-11-30T12:00:00Z"),
                                          java.time.ZoneOffset.UTC);
        var phase = new GoalAffectPhase(store, appraisal, null, clock);
        phase.beginTick();

        store.addNode(io.casehub.neocortex.mindmap.NodeInput.of("Dormant goal", goalSubgraphId)
                                                            .withProperties(Map.of("description", "sleeping", "status", "dormant",
                                                                                   "agent-id", "agent-1")), TENANT);

        phase.run(TENANT, List.of());

        assertThat(phase.artifacts()).isEmpty();
    }

    @Test
    void occAppraisal_noAgentIdNoArtifact() {
        io.casehub.neocortex.mindmap.GoalAppraisal appraisal = (node, ctx) -> {
            var emotion = new io.casehub.neocortex.cognitive.CognitiveEmotion(
                    io.casehub.neocortex.cognitive.EmotionType.SATISFACTION, 0.8, node.id(),
                    java.time.Instant.now(), io.casehub.neocortex.cognitive.EmotionSource.INTRINSIC,
                    io.casehub.neocortex.cognitive.AlmaPadTable.project(
                            io.casehub.neocortex.cognitive.EmotionType.SATISFACTION, 0.8));
            return java.util.List.of(emotion);
        };
        var clock = java.time.Clock.fixed(java.time.Instant.parse("2026-11-30T12:00:00Z"),
                                          java.time.ZoneOffset.UTC);
        var phase = new GoalAffectPhase(store, appraisal, null, clock);
        phase.beginTick();

        store.addNode(io.casehub.neocortex.mindmap.NodeInput.of("Orphan goal", goalSubgraphId)
                                                            .withProperties(Map.of("description", "no owner", "status", "completed")), TENANT);

        phase.run(TENANT, List.of());

        assertThat(phase.artifacts()).isEmpty();
    }
}
