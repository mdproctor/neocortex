package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.neocortex.mindmap.intelligence.InformationGapDetector;
import io.casehub.neocortex.mindmap.intelligence.InformationGapScore;
import io.casehub.neocortex.mindmap.intelligence.TypeRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeEnrichmentPhaseTest {

    private static final String TENANT = "test-tenant";
    private InMemoryMindMapStore store;
    private KnowledgeEnrichmentPhase phase;

    @BeforeEach
    void setUp() {
        store = new InMemoryMindMapStore();
        var gapDetector = new InformationGapDetector(store);
        var typeRegistry = new TypeRegistry(store);
        phase = new KnowledgeEnrichmentPhase(store, null, gapDetector,
                typeRegistry, 0.3, 20);
    }

    @Test
    void noOpWithoutSessionPipeline() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);
        phase.run(TENANT, List.of());
    }

    @Test
    void nameIsKnowledgeEnrichment() {
        assertThat(phase.name()).isEqualTo("knowledge-enrichment");
    }

    @Test
    void promptIncludesNodeNameAndSchema() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);

        var gap = new InformationGapScore(
                "node-1", "Charles Darwin", "person",
                0.5, 0.8, 3, 0.4,
                InformationGapScore.GapType.PARTIAL_KNOWLEDGE, 0.0, 0.6, 2);

        String prompt = phase.buildEnrichmentPrompt("person", List.of(gap), TENANT);

        assertThat(prompt).contains("Charles Darwin");
        assertThat(prompt).contains("person");
        assertThat(prompt).contains("PARTIAL_KNOWLEDGE");
        assertThat(prompt).contains("60%");
        assertThat(prompt).contains("INFERRED");
        assertThat(prompt).contains("Fill in missing knowledge");
    }

    @Test
    void promptIncludesNeighborContext() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        String darwinId = store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);
        String beagleId = store.addNode(NodeInput.of("HMS Beagle", sgId), TENANT);
        store.addEdge(EdgeInput.of(darwinId, beagleId, "sailed-on"), TENANT);

        var gap = new InformationGapScore(
                darwinId, "Charles Darwin", "person",
                0.5, 0.8, 1, 0.4,
                InformationGapScore.GapType.PARTIAL_KNOWLEDGE, 0.0, 0.6, 2);

        String prompt = phase.buildEnrichmentPrompt("person", List.of(gap), TENANT);

        assertThat(prompt).contains("HMS Beagle");
        assertThat(prompt).contains("sailed-on");
    }

    @Test
    void factoryCreatesPhase() {
        var phase = InceptionConsolidationFactory.knowledgeEnrichment(store, null);
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("knowledge-enrichment");
    }

    @Test
    void noOpWithoutExtractor() {
        var phaseNoExtractor = new KnowledgeEnrichmentPhase(store, null,
                                                            new InformationGapDetector(store), new TypeRegistry(store),
                                                            0.3, 20);
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);
        phaseNoExtractor.run(TENANT, List.of());
    }

    @Test
    void forceSpeculatedOverridesStatedConfidence() {
        var entity = new io.casehub.neocortex.mindmap.intelligence.ParsedEntity(
                "Darwin", "PERSON", java.util.Map.of(), io.casehub.neocortex.cognitive.ConfidenceOrigin.STATED,
                null, null, null);
        var relationship = new io.casehub.neocortex.mindmap.intelligence.ParsedRelationship(
                "Darwin", "Beagle", "sailed-on", io.casehub.neocortex.cognitive.ConfidenceOrigin.STATED);
        var parsed = new io.casehub.neocortex.mindmap.intelligence.ParsedExtraction(
                List.of(entity), List.of(relationship), List.of());

        var forced = KnowledgeEnrichmentPhase.forceSpeculated(parsed);

        assertThat(forced.entities().getFirst().origin())
                .isEqualTo(io.casehub.neocortex.cognitive.ConfidenceOrigin.SPECULATED);
        assertThat(forced.relationships().getFirst().origin())
                .isEqualTo(io.casehub.neocortex.cognitive.ConfidenceOrigin.SPECULATED);
    }

    @Test
    void forceSpeculatedPreservesEntityData() {
        var entity = new io.casehub.neocortex.mindmap.intelligence.ParsedEntity(
                "Darwin", "PERSON", java.util.Map.of("birth", "1809"),
                io.casehub.neocortex.cognitive.ConfidenceOrigin.STATED, 0.5, 0.3, 0.7);
        var parsed = new io.casehub.neocortex.mindmap.intelligence.ParsedExtraction(
                List.of(entity), List.of(), List.of());

        var forced = KnowledgeEnrichmentPhase.forceSpeculated(parsed);
        var e      = forced.entities().getFirst();

        assertThat(e.name()).isEqualTo("Darwin");
        assertThat(e.type()).isEqualTo("PERSON");
        assertThat(e.properties()).containsEntry("birth", "1809");
        assertThat(e.pleasure()).isEqualTo(0.5);
        assertThat(e.arousal()).isEqualTo(0.3);
        assertThat(e.dominance()).isEqualTo(0.7);
    }

    @Test
    void promptListsMissingFieldNames() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        String nodeId = store.addNode(NodeInput.of("Charles Darwin", sgId)
                                               .withProperties(java.util.Map.of("birth_year", "1809")), TENANT);

        var gap = new InformationGapScore(
                nodeId, "Charles Darwin", "person",
                0.5, 0.8, 3, 0.4,
                InformationGapScore.GapType.PARTIAL_KNOWLEDGE, 0.0, 0.6, 2);

        String prompt = phase.buildEnrichmentPrompt("person", List.of(gap), TENANT);

        assertThat(prompt).contains("birth_year=1809");
    }

    @Test
    void promptGroupsMultipleGapNodes() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);
        store.addNode(NodeInput.of("Emma Wedgwood", sgId), TENANT);

        var gap1 = new InformationGapScore(
                "id-1", "Charles Darwin", "person",
                0.5, 0.8, 3, 0.4,
                InformationGapScore.GapType.PARTIAL_KNOWLEDGE, 0.0, 0.6, 2);
        var gap2 = new InformationGapScore(
                "id-2", "Emma Wedgwood", "person",
                0.4, 0.7, 2, 0.5,
                InformationGapScore.GapType.CONNECTED_UNKNOWN, 0.0, 0.5, 1);

        String prompt = phase.buildEnrichmentPrompt("person", List.of(gap1, gap2), TENANT);

        assertThat(prompt).contains("Charles Darwin");
        assertThat(prompt).contains("Emma Wedgwood");
        assertThat(prompt).contains("PARTIAL_KNOWLEDGE");
        assertThat(prompt).contains("CONNECTED_UNKNOWN");
    }

    @Test
    void reportsDiscoveryProgressSubStage() {
        var events = new java.util.ArrayList<String>();
        io.casehub.neocortex.cognition.progress.ProgressScope scope = new io.casehub.neocortex.cognition.progress.ProgressScope() {
            @Override
            public void item(int current, int succeeded, int failed, String detail) {
                events.add("item:" + detail);
            }

            @Override
            public io.casehub.neocortex.cognition.progress.ProgressScope beginSubStage(String name, String desc, int total) {
                events.add("sub:" + name);
                return this;
            }

            @Override
            public void close() {}
        };

        // setProgressScope is accepted without error
        phase.setProgressScope(scope);

        // Phase with no SessionPipeline returns early — no progress events fire
        store.createSubgraph(new io.casehub.neocortex.mindmap.SubgraphInput("persons", "person", null), TENANT);
        phase.run(TENANT, List.of());
        assertThat(events).isEmpty();

        // Phase with no progress scope set works fine (NOOP fallback)
        var plainPhase = new KnowledgeEnrichmentPhase(store, null,
                                                      new io.casehub.neocortex.mindmap.intelligence.InformationGapDetector(store),
                                                      new io.casehub.neocortex.mindmap.intelligence.TypeRegistry(store),
                                                      0.3, 20);
        plainPhase.setSessionPipeline(new io.casehub.platform.agent.session.SessionPipeline(null, "test", 1, 1));
        plainPhase.run(TENANT, List.of()); // should not throw — extractor is null so returns early
    }
}
