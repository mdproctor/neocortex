package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.memory.MemoryInput;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.memory.experience.ExperienceAttributeKeys;
import io.casehub.neocortex.memory.experience.ExperienceEvents;
import io.casehub.neocortex.memory.experience.GraduationScorer;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.MindMapEdge;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.TranscriptRef;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.platform.api.identity.CurrentPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExperienceConsolidationPhaseTest {

    private static final String TENANT = "test-tenant";

    private InMemoryMemoryStore memoryStore;
    private InMemoryMindMapStore mindMapStore;
    private ExperienceConsolidationPhase phase;
    private DefaultGraduationScorer scorer;
    private DefaultGraduationClassifier classifier;

    private final CurrentPrincipal principal = new CurrentPrincipal() {
        @Override public String actorId() { return "actor"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return TENANT; }
        @Override public boolean isCrossTenantAdmin() { return true; }
    };

    @BeforeEach
    void setUp() {
        memoryStore = new InMemoryMemoryStore(principal);
        mindMapStore = new InMemoryMindMapStore();
        // No corroboration required for the basic tests (corroboration counts other memories).
        scorer = new DefaultGraduationScorer(0);
        classifier = new DefaultGraduationClassifier();
        phase = new ExperienceConsolidationPhase(
            memoryStore, mindMapStore, scorer, classifier, 0.5, 20, 0);
    }

    private String storeExperience(String agentId, String eventType,
                                    String description, Map<String, String> extraAttrs,
                                    Double confidence) {
        var attrs = new HashMap<>(extraAttrs);
        attrs.put(ExperienceAttributeKeys.EVENT_TYPE, eventType);
        return memoryStore.store(new MemoryInput(
            Subject.of("agent", agentId),
            ExperienceEvents.DOMAIN,
            TENANT, null, description, attrs,
            confidence != null ? Confidence.unknown(confidence) : null,
            null, null, null, null, null));
    }

    private String storeFormativeMemory(String agentId, String description,
                                        Double confidence, double salience,
                                        Double pleasure, Double arousal, Double dominance) {
        var attrs = new HashMap<String, String>();
        attrs.put(ExperienceAttributeKeys.EVENT_TYPE, "formative");
        attrs.put(io.casehub.neocortex.memory.experience.FormativeAttributeKeys.SALIENCE_MULTIPLIER, String.valueOf(salience));
        attrs.put(io.casehub.neocortex.memory.experience.FormativeAttributeKeys.CATALOGUE_ENTRY_ID, "test-entry");
        attrs.put(io.casehub.neocortex.memory.experience.FormativeAttributeKeys.SITUATION_TYPES, "formation");
        attrs.put(io.casehub.neocortex.memory.experience.FormativeAttributeKeys.DEVELOPMENTAL_PERIOD, "childhood");
        return memoryStore.store(new MemoryInput(
                Subject.of("agent", agentId),
                ExperienceEvents.DOMAIN,
                TENANT, null, description, attrs,
                confidence != null ? Confidence.unknown(confidence) : null,
                pleasure, arousal, dominance, null, null));
    }


    private List<MindMapNode> cognitiveNodes() {
        return mindMapStore.search(
            MindMapQuery.of(TENANT, 1000).withType(SubgraphTypes.COGNITIVE));
    }

    private String createEntityNode(String name, String subgraphType) {
        String sgId = mindMapStore.listSubgraphs(TENANT).stream()
                                  .filter(s -> subgraphType.equals(s.type()))
                                  .map(s -> s.id())
                                  .findFirst()
                                  .orElseGet(() -> mindMapStore.createSubgraph(
                                          new SubgraphInput(subgraphType, subgraphType, null), TENANT));
        return mindMapStore.addNode(NodeInput.of(name, sgId), TENANT);
    }

    private List<MindMapEdge> edgesOf(String nodeId) {
        return mindMapStore.neighbors(nodeId, TENANT);
    }


    @Test
    void graduatedEvent_producesCognitiveNode() {
        storeExperience("a1", "observation", "Bob looks worried",
            Map.of("subject", "Bob"), 0.8);

        phase.run(TENANT, List.of());

        var nodes = cognitiveNodes();
        assertEquals(1, nodes.size());
        MindMapNode node = nodes.get(0);
        assertEquals("belief", node.property("cognitiveKind").orElse(""));
        assertTrue(node.property("source-memory-id").isPresent());
        assertEquals("experience-consolidation", node.provenance());
    }

    @Test
    void scoreBelowThreshold_notGraduated() {
        storeExperience("a1", "observation", "trivial event",
            Map.of("subject", "X"), 0.1);

        phase.run(TENANT, List.of());

        assertEquals(0, cognitiveNodes().size());
    }

    @Test
    void maxPerPass_capsProcessing() {
        for (int i = 0; i < 5; i++) {
            storeExperience("a1", "observation", "event " + i,
                Map.of("subject", "S"), 0.8);
        }

        var cappedPhase = new ExperienceConsolidationPhase(
            memoryStore, mindMapStore, scorer, classifier, 0.5, 3);
        cappedPhase.run(TENANT, List.of());

        // One proposition (same agent, subject, kind, valence): one node, counting its evidence.
        assertEquals(1, cognitiveNodes().size());
        assertEquals("3", observations(cognitiveNodes().get(0)));

        cappedPhase.run(TENANT, List.of());
        assertEquals(1, cognitiveNodes().size());
        assertEquals("5", observations(cognitiveNodes().get(0)));
    }

    @Test
    void cursorPersistence_secondRunSkipsProcessed() {
        storeExperience("a1", "observation", "first event",
            Map.of("subject", "A"), 0.8);
        phase.run(TENANT, List.of());
        assertEquals(1, cognitiveNodes().size());

        storeExperience("a1", "observation", "second event",
            Map.of("subject", "B"), 0.8);
        phase.run(TENANT, List.of());
        assertEquals(2, cognitiveNodes().size());
    }

    @Test
    void dedupGuard_reprocessedMemoryNotDuplicated() {
        storeExperience("a1", "observation", "same event",
            Map.of("subject", "A"), 0.8);
        phase.run(TENANT, List.of());
        assertEquals(1, cognitiveNodes().size());

        var freshPhase = new ExperienceConsolidationPhase(
            memoryStore, mindMapStore, scorer, classifier, 0.5, 20);
        freshPhase.run(TENANT, List.of());
        assertEquals(1, cognitiveNodes().size());
    }

    @Test
    void errorIsolation_failedMemoryDoesNotBlockOthers() {
        String id1 = storeExperience("a1", "observation", "good event",
            Map.of("subject", "A"), 0.8);
        storeExperience("a1", "observation", "another good",
            Map.of("subject", "B"), 0.8);

        GraduationScorer failOnFirst = (m, ctx) -> {
            if (m.text().equals("good event")) throw new RuntimeException("scorer failed");
            return 0.8;
        };
        var phaseWithFailingScorer = new ExperienceConsolidationPhase(
            memoryStore, mindMapStore, failOnFirst, classifier, 0.5, 20);
        phaseWithFailingScorer.run(TENANT, List.of());

        assertEquals(1, cognitiveNodes().size());
    }

    @Test
    void nodeProperties_allFieldsSet() {
        storeExperience("a1", "observation", "Bob is worried",
            Map.of("subject", "Bob"), 0.8);
        phase.run(TENANT, List.of());

        MindMapNode node = cognitiveNodes().get(0);
        assertTrue(node.property("source-memory-id").isPresent());
        assertEquals("observation", node.property("event-type").orElse(""));
        assertEquals("a1", node.property("agent-id").orElse(""));
        assertEquals("belief", node.property("cognitiveKind").orElse(""));
        assertTrue(node.property("graduation-score").isPresent());
        assertEquals("experience-consolidation", node.provenance());
        assertEquals("Bob", node.property("subject").orElse(""));
        assertEquals("active", node.property("status").orElse(""));
    }

    @Test
    void emptyExperienceSet_noNodesCreated() {
        phase.run(TENANT, List.of());
        assertEquals(0, cognitiveNodes().size());
    }

    @Test
    void multiTenant_independentProcessing() {
        var tenant2Principal = new CurrentPrincipal() {
            @Override public String actorId() { return "actor"; }
            @Override public Set<String> groups() { return Set.of(); }
            @Override public String tenancyId() { return "tenant-2"; }
            @Override public boolean isCrossTenantAdmin() { return true; }
        };
        var tenant2Store = new InMemoryMemoryStore(tenant2Principal);

        storeExperience("a1", "observation", "t1 event",
            Map.of("subject", "A"), 0.8);
        tenant2Store.store(new MemoryInput(
            Subject.of("agent", "a1"), ExperienceEvents.DOMAIN,
            "tenant-2", null, "t2 event",
            Map.of("event-type", "observation", "subject", "B"),
            Confidence.unknown(0.8), null, null, null, null, null));

        phase.run(TENANT, List.of());
        assertEquals(1, cognitiveNodes().size());
        assertEquals(0, mindMapStore.search(
            MindMapQuery.of("tenant-2", 100).withType(SubgraphTypes.COGNITIVE)).size());

        var phase2 = new ExperienceConsolidationPhase(
            tenant2Store, mindMapStore, scorer, classifier, 0.5, 20);
        phase2.run("tenant-2", List.of());
        assertEquals(1, mindMapStore.search(
            MindMapQuery.of("tenant-2", 100).withType(SubgraphTypes.COGNITIVE)).size());
    }

    @Test
    void actionEvent_producesIntentionNode() {
        storeExperience("a1", "action", "used persuade",
            Map.of("capability", "persuade"), 0.8);
        phase.run(TENANT, List.of());

        MindMapNode node = cognitiveNodes().get(0);
        assertEquals("intention", node.property("cognitiveKind").orElse(""));
        assertEquals("persuade", node.property("goal").orElse(""));
    }

    @Test
    void outcomeEvent_producesJudgmentNode() {
        storeExperience("a1", "outcome", "it worked",
            Map.of("result", "success"), 0.8);
        phase.run(TENANT, List.of());

        MindMapNode node = cognitiveNodes().get(0);
        assertEquals("judgment", node.property("cognitiveKind").orElse(""));
        assertEquals("success", node.property("target").orElse(""));
    }

    @Test
    void nodeName_isAShortPropositionAndFullTextIsKept() {
        String longDesc = "Bob kept checking his phone during the whole meeting and barely said a word to anyone "
                          + "who tried to talk to him. Later he left early.";
        storeExperience("a1", "observation", longDesc,
            Map.of("subject", "Bob"), 0.8);
        phase.run(TENANT, List.of());

        MindMapNode node = cognitiveNodes().get(0);
        assertTrue(node.name().length() <= ExperienceConsolidationPhase.MAX_NAME_LENGTH + 1, node.name());
        assertTrue(node.name().startsWith("Bob kept checking his phone"), node.name());
        assertTrue(node.name().endsWith("…"), node.name());
        assertTrue(!node.name().contains("Later he left"), "only the first sentence: " + node.name());
        assertEquals(longDesc, node.property("source-text").orElse(""));
    }

    @Test
    void singleObservation_notGraduated_whenCorroborationRequired() {
        storeExperience("a1", "observation", "Bob looks worried",
                        Map.of("subject", "Bob"), 0.8);

        var corroboratingPhase = new ExperienceConsolidationPhase(
                memoryStore, mindMapStore, new DefaultGraduationScorer(3),
                classifier, 0.5, 20, 3);
        corroboratingPhase.run(TENANT, List.of());

        assertEquals(0, cognitiveNodes().size());
    }

    @Test
    void fourConvergingObservations_graduateWithThreeOthersEach() {
        storeExperience("a1", "observation", "Bob looks tense",
                        Map.of("subject", "Bob"), 0.8);
        storeExperience("a1", "observation", "Bob looks worried",
                        Map.of("subject", "Bob"), 0.8);
        storeExperience("a1", "observation", "Bob seems stressed",
                        Map.of("subject", "Bob"), 0.7);
        storeExperience("a1", "observation", "Bob is anxious",
                        Map.of("subject", "Bob"), 0.9);

        var corroboratingPhase = new ExperienceConsolidationPhase(
                memoryStore, mindMapStore, new DefaultGraduationScorer(3),
                classifier, 0.5, 20, 3);
        corroboratingPhase.run(TENANT, List.of());

        // The corroborated cluster is one node; its evidence is counted once.
        assertEquals(1, cognitiveNodes().size());
        assertEquals("4", observations(cognitiveNodes().get(0)));
    }

    private static String observations(MindMapNode node) {
        return node.property(io.casehub.neocortex.mindmap.NodeActivity.OBSERVATION_COUNT).orElse("");
    }

    @Test
    void memoryDoesNotCorroborateItself() {
        storeExperience("a1", "observation", "Bob looks worried",
                        Map.of("subject", "Bob"), 0.8);
        storeExperience("a1", "observation", "Bob seems stressed",
                        Map.of("subject", "Bob"), 0.8);

        // Each memory has exactly one other: enough for minCorroboration 1, not for 2.
        new ExperienceConsolidationPhase(memoryStore, mindMapStore, new DefaultGraduationScorer(2),
                                         classifier, 0.5, 20, 2).run(TENANT, List.of());
        assertEquals(0, cognitiveNodes().size());

        var other = new InMemoryMindMapStore();
        new ExperienceConsolidationPhase(memoryStore, other, new DefaultGraduationScorer(1),
                                         classifier, 0.5, 20, 1).run(TENANT, List.of());
        var graduated = other.search(MindMapQuery.of(TENANT, 100).withType(SubgraphTypes.COGNITIVE));
        assertEquals(1, graduated.size());
        assertEquals("2", observations(graduated.get(0)));
    }

    @Test
    void otherAgentsMemoriesDoNotCorroborate() {
        storeExperience("a1", "observation", "Bob looks worried",
                        Map.of("subject", "Bob"), 0.8);
        for (int i = 0; i < 5; i++) {
            storeExperience("a2", "observation", "Bob observed by a2 " + i,
                            Map.of("subject", "Bob"), 0.8);
        }

        new ExperienceConsolidationPhase(memoryStore, mindMapStore, new DefaultGraduationScorer(2),
                                         classifier, 0.5, 20, 2).run(TENANT, List.of());

        var graduatedAgents = cognitiveNodes().stream().map(n -> n.property("agent-id").orElse("")).toList();
        assertEquals(List.of("a2"), graduatedAgents, "a2's five form one node; a1 has none");
        assertEquals("5", observations(cognitiveNodes().get(0)));
    }

    @Test
    void differentSubjects_doNotCorroborate() {
        storeExperience("a1", "observation", "Bob looks worried",
                        Map.of("subject", "Bob"), 0.8);
        storeExperience("a1", "observation", "Alice is happy",
                        Map.of("subject", "Alice"), 0.8);
        storeExperience("a1", "observation", "Charlie is tired",
                        Map.of("subject", "Charlie"), 0.8);

        var corroboratingPhase = new ExperienceConsolidationPhase(
                memoryStore, mindMapStore, new DefaultGraduationScorer(3),
                classifier, 0.5, 20, 3);
        corroboratingPhase.run(TENANT, List.of());

        assertEquals(0, cognitiveNodes().size());
    }

    @Test
    void retroactiveCorroboration_graduatesOnSubsequentPass() {
        storeExperience("a1", "observation", "Bob event 1",
                        Map.of("subject", "Bob"), 0.8);
        storeExperience("a1", "observation", "Bob event 2",
                        Map.of("subject", "Bob"), 0.8);

        var corroboratingPhase = new ExperienceConsolidationPhase(
                memoryStore, mindMapStore, new DefaultGraduationScorer(3),
                classifier, 0.5, 20, 3);
        corroboratingPhase.run(TENANT, List.of());
        assertEquals(0, cognitiveNodes().size());

        storeExperience("a1", "observation", "Bob event 3",
                        Map.of("subject", "Bob"), 0.8);
        storeExperience("a1", "observation", "Bob event 4",
                        Map.of("subject", "Bob"), 0.8);

        // A fresh instance: the pending set lives on the sentinel node, not in memory.
        var freshPhase = new ExperienceConsolidationPhase(
                memoryStore, mindMapStore, new DefaultGraduationScorer(3),
                classifier, 0.5, 20, 3);
        freshPhase.run(TENANT, List.of());
        assertEquals(1, cognitiveNodes().size());
        assertEquals("4", observations(cognitiveNodes().get(0)));
    }

    @Test
    void formativeMemory_graduatesAsCognitiveNode() {
        storeFormativeMemory("a1", "childhood experience shaped distrust",
                             0.9, 1.5, null, null, null);

        phase.run(TENANT, List.of());

        var nodes = cognitiveNodes();
        assertEquals(1, nodes.size());
        MindMapNode node = nodes.get(0);
        assertTrue(node.property("source-memory-id").isPresent());
        assertEquals("formative", node.property("event-type").orElse(""));
        assertEquals("a1", node.property("agent-id").orElse(""));
        assertEquals("formative-experience", node.property("cognitiveKind").orElse(""));
        assertEquals("experience-consolidation", node.provenance());
    }

    @Test
    void formativeMemory_graduatesWithoutCorroboration() {
        storeFormativeMemory("a1", "early loss experience",
                             0.9, 1.5, null, null, null);

        var strictPhase = new ExperienceConsolidationPhase(
                memoryStore, mindMapStore, scorer, classifier, 0.5, 20, 3);
        strictPhase.run(TENANT, List.of());

        assertEquals(1, cognitiveNodes().size(),
                     "Formative memories have no subject — corroboration is irrelevant");
    }

    @Test
    void formativeMemory_padTransfersToNode() {
        storeFormativeMemory("a1", "trauma with emotional valence",
                             0.9, 1.5, -0.5, 0.3, -0.2);

        phase.run(TENANT, List.of());

        MindMapNode node = cognitiveNodes().get(0);
        assertEquals(-0.5, node.pleasure(), 0.01);
        assertEquals(0.3, node.arousal(), 0.01);
        assertEquals(-0.2, node.dominance(), 0.01);
    }

    @Test
    void multipleFormativeMemories_allGraduateIndependently() {
        storeFormativeMemory("a1", "memory one", 0.8, 1.5, null, null, null);
        storeFormativeMemory("a1", "memory two", 0.9, 1.5, null, null, null);
        storeFormativeMemory("a2", "memory three", 0.7, 1.5, null, null, null);

        phase.run(TENANT, List.of());

        assertEquals(3, cognitiveNodes().size());
    }

    @Test
    void blockedMemoryDoesNotStallTheCursor() {
        storeExperience("a1", "observation", "rare entity sighting",
                        Map.of("subject", "rare-entity"), 0.8);
        for (int i = 0; i < 6; i++) {
            storeExperience("a1", "observation", "common observation " + i,
                            Map.of("subject", "common"), 0.8);
        }
        var corroboratingPhase = new ExperienceConsolidationPhase(
                memoryStore, mindMapStore, new DefaultGraduationScorer(3),
                classifier, 0.5, 3, 3);

        // Window of 3: the blocked memory and two common ones; the cursor must still move on.
        corroboratingPhase.run(TENANT, List.of());
        corroboratingPhase.run(TENANT, List.of());
        corroboratingPhase.run(TENANT, List.of());

        var common = cognitiveNodes().stream().filter(n -> n.name().contains("common")).toList();
        assertEquals(1, common.size());
        assertEquals("6", observations(common.get(0)), "every common observation is counted within three windows");
        assertTrue(cognitiveNodes().stream().noneMatch(n -> n.name().contains("rare")));
    }

    @Test
    void pendingMemoryGraduatesWhenNewEvidenceForTheSameSubjectArrives() {
        storeExperience("a1", "observation", "rare entity sighting",
                        Map.of("subject", "rare-entity"), 0.8);
        for (int i = 0; i < 25; i++) {
            storeExperience("a1", "observation", "filler " + i, Map.of("subject", "filler-" + i), 0.8);
        }
        var corroboratingPhase = new ExperienceConsolidationPhase(
                memoryStore, mindMapStore, new DefaultGraduationScorer(2),
                classifier, 0.5, 10, 2);
        for (int tick = 0; tick < 12; tick++) {
            corroboratingPhase.run(TENANT, List.of());
        }
        assertEquals(0, cognitiveNodes().size());

        // Much later, two more sightings by the same agent: the parked memory is re-checked.
        storeExperience("a1", "observation", "rare entity again", Map.of("subject", "rare-entity"), 0.8);
        storeExperience("a1", "observation", "rare entity a third time", Map.of("subject", "rare-entity"), 0.8);
        corroboratingPhase.run(TENANT, List.of());

        var rare = cognitiveNodes().stream().filter(n -> n.name().contains("rare entity")).toList();
        assertEquals(1, rare.size());
        assertEquals("3", observations(rare.get(0)));
    }


    @Test
    void graduatedNodeName_beliefIncludesSubject() {
        storeExperience("a1", "observation", "Alice seemed frustrated about the deadline",
                        Map.of("subject", "Alice"), 0.9);
        phase.run(TENANT, List.of());

        var nodes = cognitiveNodes();
        assertEquals(1, nodes.size());
        assertEquals("Alice seemed frustrated about the deadline", nodes.get(0).name());
        assertEquals("belief", nodes.get(0).property("cognitiveKind").orElse(""));
    }

    @Test
    void graduatedNodeName_intentionIncludesCapability() {
        storeExperience("a1", "action", "used persuade ability on target",
                        Map.of("capability", "persuade"), 0.9);
        phase.run(TENANT, List.of());

        var nodes = cognitiveNodes();
        assertEquals(1, nodes.size());
        assertEquals("used persuade ability on target", nodes.get(0).name());

        storeExperience("a1", "action", "talked the guard round", Map.of("capability", "deceive"), 0.9);
        phase.run(TENANT, List.of());
        assertTrue(cognitiveNodes().stream().anyMatch(n -> n.name().equals("deceive: talked the guard round")),
                   "anchor prefixed when the sentence does not mention it");
    }


    @Test
    void formativeMemory_scoreDerivedFromConfidenceTimesSalience() {
        storeFormativeMemory("a1", "high salience memory",
                             0.8, 1.5, null, null, null);

        phase.run(TENANT, List.of());

        MindMapNode node  = cognitiveNodes().get(0);
        double      score = Double.parseDouble(node.property("graduation-score").orElse("0"));
        assertEquals(1.0, score, 0.01, "min(1.0, 0.8 * 1.5) = 1.0");
    }


    @Test
    void graduatedNode_propagatesTranscriptRefFromSeedMemory() {
        storeExperience("a1", "observation", "Bob looks worried",
                        Map.of("subject", "Bob",
                               ExperienceAttributeKeys.TRANSCRIPT_REF, "ticks/a1/tick-42.json"),
                        0.8);

        phase.run(TENANT, List.of());

        var nodes = cognitiveNodes();
        assertEquals(1, nodes.size());
        assertThat(TranscriptRef.entryPath(nodes.get(0)))
                .isEqualTo(Optional.of("ticks/a1/tick-42.json"));
        assertThat(TranscriptRef.isRange(nodes.get(0))).isFalse();
    }

    @Test
    void graduatedNode_computesRangeFromMultipleSources() {
        storeExperience("a1", "observation", "Bob looks worried",
                        Map.of("subject", "Bob",
                               ExperienceAttributeKeys.TRANSCRIPT_REF, "ticks/a1/tick-42.json",
                               ExperienceAttributeKeys.TIMESTAMP, "2026-01-01T10:00:00Z"),
                        0.8);
        storeExperience("a1", "observation", "Bob looks worried again",
                        Map.of("subject", "Bob",
                               ExperienceAttributeKeys.TRANSCRIPT_REF, "ticks/a1/tick-78.json",
                               ExperienceAttributeKeys.TIMESTAMP, "2026-01-01T11:00:00Z"),
                        0.8);

        phase.run(TENANT, List.of());

        var nodes = cognitiveNodes();
        assertEquals(1, nodes.size());
        assertThat(TranscriptRef.entryPath(nodes.get(0)))
                .isEqualTo(Optional.of("ticks/a1/tick-42.json"));
        assertThat(TranscriptRef.endPath(nodes.get(0)))
                .isEqualTo(Optional.of("ticks/a1/tick-78.json"));
    }

    @Test
    void graduatedNode_noTranscriptRef_noRefAdded() {
        storeExperience("a1", "observation", "Bob looks worried",
                        Map.of("subject", "Bob"), 0.8);

        phase.run(TENANT, List.of());

        var nodes = cognitiveNodes();
        assertEquals(1, nodes.size());
        assertThat(TranscriptRef.entryPath(nodes.get(0))).isEmpty();
    }

    @Test
    void graduatedNode_createsEdgesToRelatedEntities() {
        String bobId   = createEntityNode("Bob", SubgraphTypes.PERSON);
        String aliceId = createEntityNode("Alice", SubgraphTypes.PERSON);

        storeExperience("a1", "observation", "Bob talked to Alice about the project",
                        Map.of("subject", "Bob", "related-entities", "Bob,Alice"), 0.8);

        phase.run(TENANT, List.of());

        var nodes = cognitiveNodes();
        assertEquals(1, nodes.size());
        var edges = edgesOf(nodes.get(0).id());
        assertThat(edges).as("edges from graduated node to related entities")
                         .hasSizeGreaterThanOrEqualTo(2);
        var targetIds = edges.stream().map(MindMapEdge::targetNodeId).toList();
        assertThat(targetIds).contains(bobId, aliceId);
        assertThat(edges).allMatch(e -> "about".equals(e.edgeType()));
    }

    @Test
    void graduatedNode_createsEdgesFromMentionedEntities() {
        String projectId = createEntityNode("The Project", SubgraphTypes.PROJECT);

        storeExperience("a1", "observation", "Discussed The Project deadline",
                        Map.of("subject", "Team", "mentioned-entities", "The Project"), 0.8);

        phase.run(TENANT, List.of());

        var nodes = cognitiveNodes();
        assertEquals(1, nodes.size());
        var edges     = edgesOf(nodes.get(0).id());
        var targetIds = edges.stream().map(MindMapEdge::targetNodeId).toList();
        assertThat(targetIds).as("edge to mentioned entity").contains(projectId);
    }

    @Test
    void graduatedNode_resolvesEntityByAlias() {
        String rsId = createEntityNode("The Royal Society of London", SubgraphTypes.ORGANISATION);
        mindMapStore.addAlias(rsId, "RSL", TENANT);

        storeExperience("a1", "observation", "Paper presented to RSL",
                        Map.of("subject", "Darwin", "related-entities", "RSL"), 0.8);

        phase.run(TENANT, List.of());

        var nodes = cognitiveNodes();
        assertEquals(1, nodes.size());
        var edges     = edgesOf(nodes.get(0).id());
        var targetIds = edges.stream().map(MindMapEdge::targetNodeId).toList();
        assertThat(targetIds).as("alias 'RSL' should resolve to The Royal Society of London")
                             .contains(rsId);
    }


    @Test
    void graduatedNode_noEntitiesInGraph_flaggedAsUnresolved() {
        storeExperience("a1", "observation", "Unknown person did something",
                        Map.of("subject", "Unknown", "related-entities", "NonExistent"), 0.8);

        phase.run(TENANT, List.of());

        var nodes = cognitiveNodes();
        assertEquals(1, nodes.size());
        assertThat(nodes.get(0).property("unresolved-entities"))
                .as("flag for unresolved entities").isPresent();
    }

    @Test
    void graduatedNode_noEntityAttributes_noEdgesNoFlag() {
        storeExperience("a1", "observation", "Something happened",
                        Map.of("subject", "X"), 0.8);

        phase.run(TENANT, List.of());

        var nodes = cognitiveNodes();
        assertEquals(1, nodes.size());
        var edges = edgesOf(nodes.get(0).id());
        assertThat(edges).as("no entity attributes means no edges expected").isEmpty();
        assertThat(nodes.get(0).property("unresolved-entities"))
                .as("no flag when no entity attributes").isEmpty();
    }

    @Test
    void strengthenedNode_addsEdgesForNewEntities() {
        String bobId   = createEntityNode("Bob", SubgraphTypes.PERSON);
        String aliceId = createEntityNode("Alice", SubgraphTypes.PERSON);

        storeExperience("a1", "observation", "Bob is busy",
                        Map.of("subject", "Bob", "related-entities", "Bob"), 0.8);
        phase.run(TENANT, List.of());

        storeExperience("a1", "observation", "Bob talked to Alice",
                        Map.of("subject", "Bob", "related-entities", "Bob,Alice"), 0.8);
        phase.run(TENANT, List.of());

        var nodes = cognitiveNodes();
        assertEquals(1, nodes.size());
        var edges     = edgesOf(nodes.get(0).id());
        var targetIds = edges.stream().map(MindMapEdge::targetNodeId).collect(java.util.stream.Collectors.toSet());
        assertThat(targetIds).as("edges after strengthening include both entities")
                             .contains(bobId, aliceId);
    }

    @Test
    void reRunProducesZeroDelta() {
        storeExperience("a1", "observation", "same event",
                        Map.of("subject", "A"), 0.8);
        phase.run(TENANT, List.of());
        assertEquals(1, cognitiveNodes().size());

        var freshPhase = new ExperienceConsolidationPhase(
                memoryStore, mindMapStore, scorer, classifier, 0.5, 20, 0);
        freshPhase.beginTick();
        var outcome = freshPhase.runWithOutcome(TENANT, List.of());

        assertThat(outcome.nodesAdded()).as("no new nodes on re-run").isZero();
        assertThat(outcome.edgesAdded()).as("no new edges on re-run").isZero();
        assertEquals(1, cognitiveNodes().size());
    }

    @Test
    void cursorLoss_absorbedSetPreventsDuplicates() {
        storeExperience("a1", "observation", "same event",
                        Map.of("subject", "A"), 0.8);
        phase.run(TENANT, List.of());
        assertEquals(1, cognitiveNodes().size());

        // Reset cursor — simulates sentinel state loss
        var sentinel = mindMapStore.search(
                                           MindMapQuery.of(TENANT, 100).withType(io.casehub.neocortex.mindmap.SubgraphTypes.TYPE_SYSTEM))
                                   .stream().filter(n -> "_consolidation-state".equals(n.name())).findFirst();
        assertThat(sentinel).as("sentinel exists").isPresent();
        mindMapStore.updateNode(sentinel.get().id(),
                                io.casehub.neocortex.mindmap.NodeUpdate.empty()
                                                                       .withPropertiesToRemove(java.util.Set.of("graduation-cursor")),
                                TENANT);

        // Fresh phase re-reads all memories from the start
        var freshPhase = new ExperienceConsolidationPhase(
                memoryStore, mindMapStore, scorer, classifier, 0.5, 20, 0);
        freshPhase.beginTick();
        var outcome = freshPhase.runWithOutcome(TENANT, List.of());

        assertThat(outcome.nodesAdded()).as("cursor-loss re-run adds no nodes").isZero();
        assertThat(outcome.edgesAdded()).as("cursor-loss re-run adds no edges").isZero();
        assertEquals(1, cognitiveNodes().size());
    }


}
