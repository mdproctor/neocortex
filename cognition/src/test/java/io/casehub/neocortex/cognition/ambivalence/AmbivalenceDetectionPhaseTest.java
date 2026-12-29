package io.casehub.neocortex.cognition.ambivalence;

import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AmbivalenceDetectionPhaseTest {

    private InMemoryMindMapStore store;
    private AmbivalenceDetectionPhase phase;
    private static final String TENANT = "test-tenant";
    private static final String AGENT = "agent-1";
    private String cognitiveSubgraphId;

    @BeforeEach
    void setUp() {
        store = new InMemoryMindMapStore();
        var config = AmbivalenceDetectionConfig.defaults();
        phase = new AmbivalenceDetectionPhase(store,
                new AmbivalenceDetectionConfig(true, 0.3, 0.1, 0.15, 0.3, 3));
        cognitiveSubgraphId = store.createSubgraph(
            new SubgraphInput("Cognitive", SubgraphTypes.COGNITIVE, null), TENANT);
    }

    @Test
    void producesSnapshotFromExistingStancePair() {
        String subjectId = seedSubjectNode("publishing");
        seedStance("approach", "Scientific ambition", subjectId, 0.7, 0.8, 0.5);
        seedStance("avoidance", "Fear of backlash", subjectId, -0.3, 0.6, -0.2);

        phase.run(TENANT, List.of());

        var snapshots = phase.cachedAmbivalenceSnapshots(AGENT, TENANT);
        assertEquals(1, snapshots.size());
        var s = snapshots.getFirst();
        assertEquals("approach-avoidance", s.tensionType());
        assertEquals("Scientific ambition", s.elementAText());
        assertEquals("Fear of backlash", s.elementBText());
        assertTrue(s.strength() > 0.3, "Ambivalence strength should exceed minimum threshold");
    }

    @Test
    void noSnapshotWhenOnlyOneDirection() {
        String subjectId = seedSubjectNode("career");
        seedStance("approach", "Career drive", subjectId, 0.8, 0.5, 0.6);

        phase.run(TENANT, List.of());

        var snapshots = phase.cachedAmbivalenceSnapshots(AGENT, TENANT);
        assertTrue(snapshots.isEmpty());
    }

    @Test
    void skipsWhenDisabled() {
        var disabled = new AmbivalenceDetectionPhase(store, AmbivalenceDetectionConfig.defaults());
        String subjectId = seedSubjectNode("publishing");
        seedStance("approach", "Ambition", subjectId, 0.7, 0.8, 0.5);
        seedStance("avoidance", "Dread", subjectId, -0.3, 0.6, -0.2);

        disabled.run(TENANT, List.of());
        assertTrue(disabled.cachedAmbivalenceSnapshots(AGENT, TENANT).isEmpty());
    }

    @Test
    void groupsBySubjectId() {
        String subject1 = seedSubjectNode("publishing");
        String subject2 = seedSubjectNode("emma");
        seedStance("approach", "Scientific ambition", subject1, 0.7, 0.8, 0.5);
        seedStance("avoidance", "Fear of backlash", subject1, -0.3, 0.6, -0.2);
        seedStance("approach", "Deep love", subject2, 0.8, 0.4, 0.3);
        seedStance("avoidance", "Religious pain", subject2, -0.5, 0.5, -0.4);

        phase.run(TENANT, List.of());

        var snapshots = phase.cachedAmbivalenceSnapshots(AGENT, TENANT);
        assertEquals(2, snapshots.size());
    }

    @Test
    void nameIsAmbivalenceDetection() {
        assertEquals("ambivalence-detection", phase.name());
    }

    @Test
    void createsEmergentStancesFromConflictingPadSignals() {
        String subjectId = seedSubjectNode("publishing");
        seedPadNode("scientific ambition", subjectId, "relates-to", 0.7, 0.8, 0.5);
        seedPadNode("fear of backlash", subjectId, "relates-to", -0.5, 0.6, -0.3);

        phase.run(TENANT, List.of());

        var snapshots = phase.cachedAmbivalenceSnapshots(AGENT, TENANT);
        assertEquals(1, snapshots.size());
        var s = snapshots.getFirst();
        assertEquals("approach-avoidance", s.tensionType());
        assertTrue(s.strength() > 0.3);
    }

    @Test
    void noEmergentStancesWhenSignalsAgree() {
        String subjectId = seedSubjectNode("career");
        seedPadNode("ambition", subjectId, "relates-to", 0.7, 0.5, 0.6);
        seedPadNode("drive", subjectId, "relates-to", 0.5, 0.4, 0.3);

        phase.run(TENANT, List.of());

        assertTrue(phase.cachedAmbivalenceSnapshots(AGENT, TENANT).isEmpty());
    }

    @Test
    void noEmergentStancesWhenBelowThreshold() {
        String subjectId = seedSubjectNode("hobby");
        seedPadNode("mild interest", subjectId, "relates-to", 0.1, 0.05, 0.05);
        seedPadNode("mild annoyance", subjectId, "relates-to", -0.1, 0.05, 0.05);

        phase.run(TENANT, List.of());

        assertTrue(phase.cachedAmbivalenceSnapshots(AGENT, TENANT).isEmpty());
    }

    @Test
    void skipsEntitiesWithAuthoredStances() {
        String subjectId = seedSubjectNode("emma");
        seedStance("approach", "Deep love", subjectId, 0.8, 0.4, 0.3);
        seedStance("avoidance", "Religious pain", subjectId, -0.5, 0.5, -0.4);
        seedPadNode("affection", subjectId, "relates-to", 0.6, 0.3, 0.2);
        seedPadNode("frustration", subjectId, "relates-to", -0.4, 0.5, -0.2);

        phase.run(TENANT, List.of());

        var snapshots = phase.cachedAmbivalenceSnapshots(AGENT, TENANT);
        assertEquals(1, snapshots.size());
    }

    @Test
    void groupsEmergentSignalsByAgentId() {
        String subjectId = seedSubjectNode("publishing");
        seedPadNodeForAgent("agent1 positive", subjectId, "relates-to", 0.7, 0.8, 0.5, AGENT);
        seedPadNodeForAgent("agent1 negative", subjectId, "relates-to", -0.5, 0.6, -0.3, AGENT);
        seedPadNodeForAgent("agent2 positive", subjectId, "relates-to", 0.6, 0.4, 0.3, "agent-2");

        phase.run(TENANT, List.of());

        assertFalse(phase.cachedAmbivalenceSnapshots(AGENT, TENANT).isEmpty());
        assertTrue(phase.cachedAmbivalenceSnapshots("agent-2", TENANT).isEmpty());
    }

    @Test
    void skipsNodesWithoutAgentId() {
        String subjectId = seedSubjectNode("orphan");
        String nodeId = store.addNode(
                NodeInput.of("orphan signal", cognitiveSubgraphId)
                         .withPad(0.7, 0.5, 0.3)
                         .withProvenance("test"),
                TENANT);
        store.addEdge(EdgeInput.of(nodeId, subjectId, "relates-to")
                               .withProvenance("test"), TENANT);

        phase.run(TENANT, List.of());

        assertTrue(phase.cachedAmbivalenceSnapshots(AGENT, TENANT).isEmpty());
    }

    @Test
    void updatesExistingEmergentStancesOnRerun() {
        String subjectId = seedSubjectNode("publishing");
        seedPadNode("ambition", subjectId, "relates-to", 0.7, 0.8, 0.5);
        seedPadNode("fear", subjectId, "relates-to", -0.5, 0.6, -0.3);

        phase.run(TENANT, List.of());
        int nodeCountAfterFirstRun = store.nodesIn(cognitiveSubgraphId, TENANT).size();

        seedPadNode("more ambition", subjectId, "relates-to", 0.6, 0.7, 0.4);
        phase.run(TENANT, List.of());
        int nodeCountAfterSecondRun = store.nodesIn(cognitiveSubgraphId, TENANT).size();

        assertEquals(nodeCountAfterFirstRun + 1, nodeCountAfterSecondRun);
    }

    @Test
    void emergentStancePadReflectsWeightedAggregate() {
        String subjectId = seedSubjectNode("publishing");
        seedPadNode("strong ambition", subjectId, "relates-to", 0.8, 0.6, 0.4);
        seedPadNode("mild interest", subjectId, "relates-to", 0.4, 0.2, 0.1);
        seedPadNode("fear", subjectId, "relates-to", -0.6, 0.5, -0.3);

        phase.run(TENANT, List.of());

        var stances = store.search(MindMapQuery.of(TENANT, 10)
                                               .withTraits(Set.of(StanceConstants.STANCE_TRAIT, StanceConstants.APPROACH_TRAIT))
                                               .withPropertyFilter(StanceConstants.AMBIVALENCE_SOURCE_PROP,
                                                                   StanceConstants.SOURCE_EMERGENT));
        assertEquals(1, stances.size());
        var approachStance = stances.getFirst();
        assertNotNull(approachStance.pleasure());
        assertTrue(approachStance.pleasure() > 0, "Approach stance should have positive pleasure");
    }

    @Test
    void supersedesEmergentStanceWhenSignalsConverge() {
        String subjectId = seedSubjectNode("hobby");
        seedPadNode("enthusiasm", subjectId, "relates-to", 0.7, 0.6, 0.4);
        String negativeId = seedPadNode("frustration", subjectId, "relates-to", -0.5, 0.5, -0.3);

        phase.run(TENANT, List.of());
        assertFalse(phase.cachedAmbivalenceSnapshots(AGENT, TENANT).isEmpty());

        store.eraseNode(negativeId, TENANT);
        phase.run(TENANT, List.of());

        var snapshots = phase.cachedAmbivalenceSnapshots(AGENT, TENANT);
        assertTrue(snapshots.isEmpty(), "Should have no ambivalence after signals converge");

        var avoidanceStances = store.search(MindMapQuery.of(TENANT, 10)
                                                        .withTraits(Set.of(StanceConstants.STANCE_TRAIT, StanceConstants.AVOIDANCE_TRAIT))
                                                        .withPropertyFilter(StanceConstants.AMBIVALENCE_SOURCE_PROP,
                                                                            StanceConstants.SOURCE_EMERGENT)
                                                        .withIncludeSuperseded(true));
        if (!avoidanceStances.isEmpty()) {
            var status = store.getSupersessionStatus(avoidanceStances.getFirst().id(), TENANT);
            assertTrue(status.superseded(), "Avoidance stance should be superseded");
        }
    }

    @Test
    void reinstatesEmergentStanceWhenSignalsReturn() {
        String subjectId = seedSubjectNode("travel");
        seedPadNode("wanderlust", subjectId, "relates-to", 0.7, 0.6, 0.4);
        String negativeId = seedPadNode("homesickness", subjectId, "relates-to", -0.5, 0.5, -0.3);

        phase.run(TENANT, List.of());
        assertFalse(phase.cachedAmbivalenceSnapshots(AGENT, TENANT).isEmpty());

        store.eraseNode(negativeId, TENANT);
        phase.run(TENANT, List.of());
        assertTrue(phase.cachedAmbivalenceSnapshots(AGENT, TENANT).isEmpty());

        seedPadNode("travel anxiety", subjectId, "relates-to", -0.6, 0.7, -0.4);
        phase.run(TENANT, List.of());
        assertFalse(phase.cachedAmbivalenceSnapshots(AGENT, TENANT).isEmpty(),
                    "Should have ambivalence again after opposing signals return");
    }

    @Test
    void authoredStanceSupersedesExistingEmergent() {
        String subjectId = seedSubjectNode("work");
        seedPadNode("ambition", subjectId, "relates-to", 0.7, 0.6, 0.4);
        seedPadNode("stress", subjectId, "relates-to", -0.5, 0.5, -0.3);

        phase.run(TENANT, List.of());
        assertFalse(phase.cachedAmbivalenceSnapshots(AGENT, TENANT).isEmpty());

        seedStance("approach", "Career drive", subjectId, 0.8, 0.7, 0.5);
        seedStance("avoidance", "Work-life strain", subjectId, -0.4, 0.6, -0.3);

        phase.run(TENANT, List.of());

        var snapshots = phase.cachedAmbivalenceSnapshots(AGENT, TENANT);
        assertEquals(1, snapshots.size(), "Should have exactly one ambivalence (from authored)");
    }


    private String seedSubjectNode(String name) {
        return store.addNode(
            NodeInput.of(name, cognitiveSubgraphId)
                .withProvenance("test"),
            TENANT);
    }

    private void seedStance(String direction, String description,
                             String subjectId, double p, double a, double d) {
        var props = Map.of(
            "subject-id", subjectId,
            "subject-name", "test-subject",
            "description", description,
            "agent-id", AGENT,
            "ambivalence-source", "authored");
        String stanceId = store.addNode(
            NodeInput.of(description, cognitiveSubgraphId)
                .withTraits(Set.of("evaluative-stance", direction))
                .withPad(p, a, d)
                .withProvenance("test")
                .withProperties(props),
            TENANT);
        store.addEdge(EdgeInput.of(stanceId, subjectId, "evaluates")
            .withProvenance("test"), TENANT);
    }

    private String seedPadNode(String name, String subjectId, String edgeType,
                               double p, double a, double d) {
        return seedPadNodeForAgent(name, subjectId, edgeType, p, a, d, AGENT);
    }

    private String seedPadNodeForAgent(String name, String subjectId, String edgeType,
                                       double p, double a, double d, String agentId) {
        var props = Map.of("agent-id", agentId);
        String nodeId = store.addNode(
                NodeInput.of(name, cognitiveSubgraphId)
                         .withPad(p, a, d)
                         .withProvenance("test")
                         .withProperties(props),
                TENANT);
        store.addEdge(EdgeInput.of(nodeId, subjectId, edgeType)
                               .withProvenance("test"), TENANT);
        return nodeId;
    }


}
