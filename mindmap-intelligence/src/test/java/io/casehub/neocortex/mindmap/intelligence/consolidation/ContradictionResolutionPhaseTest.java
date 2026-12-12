package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapEdge;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.platform.agent.session.SessionPipeline;
import io.casehub.neocortex.mindmap.runtime.MindMapAnalyzer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ContradictionResolutionPhaseTest {

    private static final String TENANT = "t1";
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private InMemoryMindMapStore store;
    private ContradictionResolutionPhase phase;
    private String sgId;

    @BeforeEach
    void setUp() {
        store = new InMemoryMindMapStore();
        phase = new ContradictionResolutionPhase(store, (SessionPipeline) null);
        sgId = store.createSubgraph(new SubgraphInput("People", SubgraphTypes.PERSON, null), TENANT);
    }

    @Test
    void subsumption_keepsSpecificEdge_removesGeneral() {
        String darwin = store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);
        String shrewsbury = store.addNode(NodeInput.of("Shrewsbury", sgId), TENANT);
        String england = store.addNode(NodeInput.of("England", sgId), TENANT);

        store.addEdge(EdgeInput.of(darwin, shrewsbury, "born-in")
            .withConfidence(Confidence.stated(0.9, NOW)), TENANT);
        store.addEdge(EdgeInput.of(darwin, england, "born-in")
            .withConfidence(Confidence.stated(0.8, NOW)), TENANT);
        store.addEdge(EdgeInput.of(shrewsbury, england, "located-in")
            .withConfidence(Confidence.stated(1.0, NOW)), TENANT);

        int pre = MindMapAnalyzer.contradictions(store, sgId, TENANT).size();
        assertThat(pre).isGreaterThan(0);

        phase.run(TENANT, List.of());

        int post = MindMapAnalyzer.contradictions(store, sgId, TENANT).size();
        assertThat(post).isLessThan(pre);

        List<MindMapEdge> bornIn = store.neighbors(darwin, "born-in", TENANT);
        assertThat(bornIn).hasSize(1);
        assertThat(bornIn.getFirst().targetNodeId()).isEqualTo(shrewsbury);
    }

    @Test
    void temporalSeparation_keepsBothEdges() {
        String darwin = store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);
        String london = store.addNode(NodeInput.of("London", sgId), TENANT);
        String kent = store.addNode(NodeInput.of("Kent", sgId), TENANT);

        store.addEdge(EdgeInput.of(darwin, london, "lives-in")
            .withConfidence(Confidence.stated(0.9, NOW))
            .withValidFrom(Instant.parse("1836-01-01T00:00:00Z"))
            .withValidUntil(Instant.parse("1842-01-01T00:00:00Z")), TENANT);
        store.addEdge(EdgeInput.of(darwin, kent, "lives-in")
            .withConfidence(Confidence.stated(0.9, NOW))
            .withValidFrom(Instant.parse("1842-01-01T00:00:00Z"))
            .withValidUntil(Instant.parse("1882-01-01T00:00:00Z")), TENANT);

        phase.run(TENANT, List.of());

        List<MindMapEdge> livesIn = store.neighbors(darwin, "lives-in", TENANT);
        assertThat(livesIn).hasSize(2);
    }

    @Test
    void multiCardinalityEdgeTypes_notTreatedAsContradictions() {
        String darwin = store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);
        String lyell = store.addNode(NodeInput.of("Charles Lyell", sgId), TENANT);
        String humboldt = store.addNode(NodeInput.of("Alexander von Humboldt", sgId), TENANT);

        store.addEdge(EdgeInput.of(darwin, lyell, "influenced-by")
            .withConfidence(Confidence.stated(0.9, NOW)), TENANT);
        store.addEdge(EdgeInput.of(darwin, humboldt, "influenced-by")
            .withConfidence(Confidence.stated(0.9, NOW)), TENANT);

        phase.run(TENANT, List.of());

        List<MindMapEdge> edges = store.neighbors(darwin, "influenced-by", TENANT);
        assertThat(edges).hasSize(2);
    }

    @Test
    void noSessionPipeline_leavesNonMechanicalContradictions() {
        String darwin = store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);
        String placeA = store.addNode(NodeInput.of("Shrewsbury", sgId), TENANT);
        String placeB = store.addNode(NodeInput.of("Mount House", sgId), TENANT);

        store.addEdge(EdgeInput.of(darwin, placeA, "born-at")
            .withConfidence(Confidence.stated(0.9, NOW)), TENANT);
        store.addEdge(EdgeInput.of(darwin, placeB, "born-at")
            .withConfidence(Confidence.stated(0.8, NOW)), TENANT);

        int pre = MindMapAnalyzer.contradictions(store, sgId, TENANT).size();
        phase.run(TENANT, List.of());
        int post = MindMapAnalyzer.contradictions(store, sgId, TENANT).size();

        assertThat(post).isEqualTo(pre);
    }

    @Test
    void subsumption_deeperAncestor_resolved() {
        String darwin = store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);
        String shrewsbury = store.addNode(NodeInput.of("Shrewsbury", sgId), TENANT);
        String shropshire = store.addNode(NodeInput.of("Shropshire", sgId), TENANT);
        String england = store.addNode(NodeInput.of("England", sgId), TENANT);

        store.addEdge(EdgeInput.of(darwin, shrewsbury, "born-in")
            .withConfidence(Confidence.stated(0.9, NOW)), TENANT);
        store.addEdge(EdgeInput.of(darwin, england, "born-in")
            .withConfidence(Confidence.stated(0.7, NOW)), TENANT);
        // Shrewsbury -> located-in -> Shropshire -> located-in -> England
        store.addEdge(EdgeInput.of(shrewsbury, shropshire, "located-in")
            .withConfidence(Confidence.stated(1.0, NOW)), TENANT);
        store.addEdge(EdgeInput.of(shropshire, england, "located-in")
            .withConfidence(Confidence.stated(1.0, NOW)), TENANT);

        phase.run(TENANT, List.of());

        List<MindMapEdge> bornIn = store.neighbors(darwin, "born-in", TENANT);
        assertThat(bornIn).hasSize(1);
        assertThat(bornIn.getFirst().targetNodeId()).isEqualTo(shrewsbury);
    }
}
