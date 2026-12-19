package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.memory.MemoryInput;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.memory.experience.ExperienceAttributeKeys;
import io.casehub.neocortex.memory.experience.ExperienceEvents;
import io.casehub.neocortex.memory.experience.SubThoughtAttributeKeys;
import io.casehub.neocortex.memory.experience.SubThoughtTypes;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.ConsolidationTraits;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.SubThoughtRef;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.TranscriptRef;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.platform.api.identity.CurrentPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class SubThoughtConsolidationPhaseTest {

    private static final String TENANT = "test-tenant";
    private static final Subject SUBJECT = Subject.of("agent", "a1");

    private InMemoryMemoryStore memoryStore;
    private InMemoryMindMapStore mindMapStore;
    private SubThoughtConsolidationPhase phase;

    private final CurrentPrincipal principal = new CurrentPrincipal() {
        @Override public String actorId() { return "a1"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return TENANT; }
        @Override public boolean isCrossTenantAdmin() { return true; }
    };

    @BeforeEach
    void setUp() {
        memoryStore = new InMemoryMemoryStore(principal);
        mindMapStore = new InMemoryMindMapStore();
        phase = new SubThoughtConsolidationPhase(memoryStore, mindMapStore, 3);
    }

    @Test
    void graduatesWhenThresholdCrossed() {
        for (int i = 0; i < 3; i++) {
            storeMemoryWithSubThought(SubThoughtTypes.CAUSAL_INFERENCE,
                "Inference " + i, "Sarah");
        }

        phase.run(TENANT, List.of(SubgraphTypes.COGNITIVE));

        var nodes = mindMapStore.search(
            MindMapQuery.of(TENANT, 100).withTraits(Set.of(ConsolidationTraits.GRADUATED_SUB_THOUGHT)));
        assertThat(nodes).hasSize(1);
        var node = nodes.getFirst();
        assertThat(node.properties()).containsEntry("cognitiveKind", "causal-inference");
        assertThat(node.properties()).containsEntry("source-count", "3");
        assertThat(node.refs()).hasSize(3);
        assertThat(node.refs()).allMatch(r -> SubThoughtRef.SCHEME.equals(r.scheme()));
    }

    @Test
    void doesNotGraduateBelowThreshold() {
        for (int i = 0; i < 2; i++) {
            storeMemoryWithSubThought(SubThoughtTypes.CAUSAL_INFERENCE,
                "Inference " + i, "Sarah");
        }

        phase.run(TENANT, List.of(SubgraphTypes.COGNITIVE));

        var nodes = mindMapStore.search(
            MindMapQuery.of(TENANT, 100).withTraits(Set.of(ConsolidationTraits.GRADUATED_SUB_THOUGHT)));
        assertThat(nodes).isEmpty();
    }

    @Test
    void skipsBiographicalImportMemories() {
        for (int i = 0; i < 3; i++) {
            var attrs = subThoughtAttrs(SubThoughtTypes.EVALUATIVE, "Eval " + i, "Place");
            attrs.put("provenance", "biographical-import");
            storeMemoryWithAttrs("Bio memory " + i, attrs);
        }

        phase.run(TENANT, List.of(SubgraphTypes.COGNITIVE));

        var nodes = mindMapStore.search(
            MindMapQuery.of(TENANT, 100).withTraits(Set.of(ConsolidationTraits.GRADUATED_SUB_THOUGHT)));
        assertThat(nodes).isEmpty();
    }

    @Test
    void marksGraduatedSubThoughts() {
        for (int i = 0; i < 3; i++) {
            storeMemoryWithSubThought(SubThoughtTypes.CONCERN,
                "Concern " + i, "Sarah");
        }

        phase.run(TENANT, List.of(SubgraphTypes.COGNITIVE));

        var memories = memoryStore.scan(new io.casehub.neocortex.memory.MemoryScanRequest(
            TENANT, ExperienceEvents.DOMAIN.name(), null, null, 50, null));
        long graduatedCount = memories.stream()
            .filter(m -> "true".equals(m.attributes().get(SubThoughtAttributeKeys.graduated(0))))
            .count();
        assertThat(graduatedCount).isEqualTo(3);
    }

    // --- isolation between agents (audit U5) ---

    private void storeFor(String agentId, String type, String text, String entity) {
        memoryStore.store(new MemoryInput(
            Subject.of("agent", agentId), ExperienceEvents.DOMAIN, TENANT,
            null, "Experience about " + entity, subThoughtAttrs(type, text, entity),
            null, null, null, null, io.casehub.platform.api.identity.PrincipalId.agent(agentId), null));
    }

    @Test
    void concernsOfTwoAgents_areNotCountedTogether() {
        // threshold is 3: two from ava and one from ben must not add up
        storeFor("ava", SubThoughtTypes.CONCERN, "worry 1", "carol");
        storeFor("ava", SubThoughtTypes.CONCERN, "worry 2", "carol");
        storeFor("ben", SubThoughtTypes.CONCERN, "worry 3", "carol");

        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.signals()).isEmpty();
        assertThat(mindMapStore.search(
            MindMapQuery.of(TENANT, 100).withTraits(Set.of(ConsolidationTraits.GRADUATED_SUB_THOUGHT)))).isEmpty();
    }

    @Test
    void escalationSignalAndGraduatedNode_belongToTheAgentWhoseSubThoughtsTheyAre() {
        for (int i = 0; i < 3; i++) storeFor("ava", SubThoughtTypes.CONCERN, "worry " + i, "carol");
        storeFor("ben", SubThoughtTypes.CONCERN, "ben's worry", "carol");

        phase.beginTick();
        phase.run(TENANT, List.of());

        var signals = phase.signals();
        assertThat(signals).isNotEmpty().allSatisfy(s -> assertThat(s.principalId()).isEqualTo("ava"));
        var nodes = mindMapStore.search(
            MindMapQuery.of(TENANT, 100).withTraits(Set.of(ConsolidationTraits.GRADUATED_SUB_THOUGHT)));
        assertThat(nodes).hasSize(1);
        assertThat(nodes.getFirst().properties()).containsEntry("agent-id", "ava").containsEntry("source-count", "3");
        assertThat(io.casehub.neocortex.mindmap.NodeOwnership.visibleTo(nodes.getFirst(), "ben")).isFalse();
    }

    @Test
    void unresolvedIntentions_areKeptPerAgent() {
        storeFor("ava", SubThoughtTypes.INTENTION, "I will confront him", "Penelope");
        storeFor("ava", SubThoughtTypes.INTENTION, "I will confront him again", "Penelope");
        storeFor("ben", SubThoughtTypes.INTENTION, "maybe", "Penelope");

        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.unresolvedIntentionsOf("ava")).containsExactly("Penelope");
        assertThat(phase.unresolvedIntentionsOf("ben")).isEmpty();
    }

    private void storeMemoryWithSubThought(String type, String text, String entity) {
        storeMemoryWithAttrs("Experience about " + entity, subThoughtAttrs(type, text, entity));
    }

    private HashMap<String, String> subThoughtAttrs(String type, String text, String entity) {
        var attrs = new HashMap<String, String>();
        attrs.put("event-type", "observation");
        attrs.put(SubThoughtAttributeKeys.COUNT, "1");
        attrs.put(SubThoughtAttributeKeys.type(0), type);
        attrs.put(SubThoughtAttributeKeys.text(0), text);
        if (entity != null) attrs.put(SubThoughtAttributeKeys.entity(0), entity);
        return attrs;
    }


    @Test
    void signals_drainsAfterRead() {
        for (int i = 0; i < 3; i++) {
            storeMemoryWithSubThought(SubThoughtTypes.CONCERN,
                                      "Worried about " + i, "DrainTest");
        }

        phase.beginTick();
        phase.run(TENANT, List.of());

        var first = phase.signals();
        assertThat(first).as("Should have signals after run").isNotEmpty();

        var second = phase.signals();
        assertThat(second).as("signals() should drain on read").isEmpty();
    }

    @Test
    void concernEscalation_emitsUrgencySpike() {
        for (int i = 0; i < 3; i++) {
            storeMemoryWithSubThought(SubThoughtTypes.CONCERN,
                "Worried about " + i, "Sneekly");
        }

        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.signals()).anyMatch(s ->
            s.category() == io.casehub.neocortex.mindmap.SignalCategory.URGENCY_SPIKE
            && "Sneekly".equals(s.sourceName()));
    }

    @Test
    void contradictorySubThoughts_emitsMergeCandidate() {
        storeMemoryWithSubThought(SubThoughtTypes.AFFECT_OBSERVATION,
            "Sneekly seemed helpful", "Sneekly");
        storeMemoryWithSubThought(SubThoughtTypes.AFFECT_OBSERVATION,
            "Sneekly seemed helpful again", "Sneekly");
        storeMemoryWithSubThought(SubThoughtTypes.CONCERN,
            "Something off about Sneekly", "Sneekly");

        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.signals()).anyMatch(s ->
            s.category() == io.casehub.neocortex.mindmap.SignalCategory.MERGE_CANDIDATE
            && "Sneekly".equals(s.sourceName()));
    }

    @Test
    void unresolvedIntentions_tracked() {
        storeMemoryWithSubThought(SubThoughtTypes.INTENTION,
            "Should check on Penelope", "Penelope");
        storeMemoryWithSubThought(SubThoughtTypes.INTENTION,
            "Need to talk to Penelope", "Penelope");

        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.unresolvedIntentions()).contains("Penelope");
    }

    @Test
    void affectPolarityShift_emitsAffectChange() {
        storeMemoryWithSubThought(SubThoughtTypes.AFFECT_OBSERVATION,
            "Sneekly was very helpful", "Sneekly");

        phase.beginTick();
        phase.run(TENANT, List.of());

        storeMemoryWithSubThought(SubThoughtTypes.CONCERN,
            "Something wrong about Sneekly", "Sneekly");

        phase.beginTick();
        phase.run(TENANT, List.of());

        assertThat(phase.signals()).anyMatch(s ->
            s.category() == io.casehub.neocortex.mindmap.SignalCategory.AFFECT_CHANGE
            && "Sneekly".equals(s.sourceName()));
    }

    @Test
    void causalChainGraduation_linksCoGraduatedCausalNodes() {
        for (int i = 0; i < 3; i++) {
            storeMemoryWithSubThought(SubThoughtTypes.CAUSAL_INFERENCE,
                "Because of Sarah " + i, "Sarah");
        }
        for (int i = 0; i < 3; i++) {
            storeMemoryWithSubThought(SubThoughtTypes.CAUSAL_INFERENCE,
                "Led to Tom " + i, "Tom");
        }

        phase.beginTick();
        phase.run(TENANT, List.of());

        var graduatedNodes = mindMapStore.search(
            MindMapQuery.of(TENANT, 100).withTraits(Set.of(ConsolidationTraits.GRADUATED_SUB_THOUGHT)));
        assertThat(graduatedNodes).hasSize(2);

        var sarahNode = graduatedNodes.stream()
            .filter(n -> n.name().contains("Sarah")).findFirst().orElseThrow();
        var edges = mindMapStore.neighbors(sarahNode.id(), "causal-link", TENANT);
        assertThat(edges)
            .as("Co-graduated causal-inference nodes should be linked with causal-link edges")
            .isNotEmpty();
    }

    @Test
    void staleAccumulationPropertiesCleanedAfterGraduation() {
        storeMemoryWithSubThought(SubThoughtTypes.CAUSAL_INFERENCE,
            "Inference 0", "Sarah");
        storeMemoryWithSubThought(SubThoughtTypes.CAUSAL_INFERENCE,
            "Inference 1", "Sarah");

        phase.run(TENANT, List.of());

        var sentinel = mindMapStore.search(
            MindMapQuery.of(TENANT, 100).withType(SubgraphTypes.TYPE_SYSTEM))
            .stream().filter(n -> n.name().contains("cursor")).findFirst();
        assertThat(sentinel).isPresent();
        assertThat(sentinel.get().properties().keySet().stream()
            .filter(k -> k.startsWith("accum.")).toList())
            .as("below-threshold accumulation persisted")
            .isNotEmpty();

        storeMemoryWithSubThought(SubThoughtTypes.CAUSAL_INFERENCE,
            "Inference 2", "Sarah");

        phase.run(TENANT, List.of());

        var sentinelAfter = mindMapStore.search(
            MindMapQuery.of(TENANT, 100).withType(SubgraphTypes.TYPE_SYSTEM))
            .stream().filter(n -> n.name().contains("cursor")).findFirst();
        assertThat(sentinelAfter).isPresent();
        assertThat(sentinelAfter.get().properties().keySet().stream()
            .filter(k -> k.startsWith("accum.")).toList())
            .as("graduated entity accumulation cleaned from sentinel")
            .isEmpty();
    }

    private void storeMemoryWithAttrs(String desc, Map<String, String> attrs) {
        memoryStore.store(new MemoryInput(
            SUBJECT, ExperienceEvents.DOMAIN, TENANT,
            null, desc, attrs, null, null, null, null, null, null));
    }

    @Test
    void graduatedSubThought_propagatesTranscriptRef() {
        for (int i = 0; i < 3; i++) {
            var attrs = subThoughtAttrs(SubThoughtTypes.CAUSAL_INFERENCE,
                                        "Inference " + i, "Sarah");
            attrs.put(ExperienceAttributeKeys.TRANSCRIPT_REF,
                      "ticks/a1/tick-" + (42 + i) + ".json");
            storeMemoryWithAttrs("Experience about Sarah", attrs);
        }

        phase.run(TENANT, List.of(SubgraphTypes.COGNITIVE));

        var nodes = mindMapStore.search(
                MindMapQuery.of(TENANT, 100).withTraits(Set.of(ConsolidationTraits.GRADUATED_SUB_THOUGHT)));
        assertThat(nodes).hasSize(1);
        assertThat(TranscriptRef.entryPath(nodes.getFirst())).isPresent();
    }


    @Test
    void reRunProducesZeroDelta() {
        for (int i = 0; i < 3; i++) {
            storeMemoryWithSubThought(SubThoughtTypes.CAUSAL_INFERENCE,
                                      "Inference " + i, "Sarah");
        }

        phase.beginTick();
        var firstOutcome = phase.runWithOutcome(TENANT, List.of());
        assertThat(firstOutcome.nodesAdded()).as("first run graduates").isGreaterThan(0);

        int nodeCount = mindMapStore.search(
                MindMapQuery.of(TENANT, 100).withTraits(Set.of(ConsolidationTraits.GRADUATED_SUB_THOUGHT))).size();

        var freshPhase = new SubThoughtConsolidationPhase(memoryStore, mindMapStore, 3);
        freshPhase.beginTick();
        var secondOutcome = freshPhase.runWithOutcome(TENANT, List.of());

        int nodeCountAfter = mindMapStore.search(
                MindMapQuery.of(TENANT, 100).withTraits(Set.of(ConsolidationTraits.GRADUATED_SUB_THOUGHT))).size();

        assertThat(secondOutcome.nodesAdded()).as("second run adds no new nodes").isZero();
        assertThat(nodeCountAfter).as("node count unchanged").isEqualTo(nodeCount);
    }

    @Test
    void graduatedSubThought_noTranscriptRef_noRefAdded() {
        for (int i = 0; i < 3; i++) {
            storeMemoryWithSubThought(SubThoughtTypes.CAUSAL_INFERENCE,
                                      "Inference " + i, "Tom");
        }

        phase.run(TENANT, List.of(SubgraphTypes.COGNITIVE));

        var nodes = mindMapStore.search(
                MindMapQuery.of(TENANT, 100).withTraits(Set.of(ConsolidationTraits.GRADUATED_SUB_THOUGHT)));
        assertThat(nodes).hasSize(1);
        assertThat(nodes.getFirst().refs().stream()
                        .filter(r -> "transcript".equals(r.scheme())).toList()).isEmpty();
    }

}
