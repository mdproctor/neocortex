package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.MemoryInput;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.platform.api.identity.CurrentPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ConfidenceCalibrationPhaseTest {

    private static final String TENANT = "test-tenant";
    private static final ConfidenceCalibrationConfig DEFAULT_CONFIG =
            new ConfidenceCalibrationConfig(10, 5, 3, 0.4, 0.4, 0.2);
    private static final MemoryDomain EXPERIENCE = new MemoryDomain("experience");

    private final CurrentPrincipal principal = new CurrentPrincipal() {
        @Override public String actorId() { return "actor"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return TENANT; }
        @Override public boolean isCrossTenantAdmin() { return false; }
    };

    private InMemoryMindMapStore store;
    private InMemoryMemoryStore memoryStore;
    private ConfidenceCalibrationPhase phase;

    @BeforeEach
    void setUp() {
        store = new InMemoryMindMapStore();
        memoryStore = new InMemoryMemoryStore(principal);
        phase = new ConfidenceCalibrationPhase(store, memoryStore, DEFAULT_CONFIG);
    }

    @Test
    void nameIsConfidenceCalibration() {
        assertThat(phase.name()).isEqualTo("confidence-calibration");
    }

    @Test
    void corroborationWithAllThreeSignals() {
        double score = phase.computeCorroboration(5, 3, 2, true);
        assertThat(score).isCloseTo(0.573, within(0.01));
    }

    @Test
    void corroborationWithoutSourceDiversity() {
        double score = phase.computeCorroboration(5, 3, 0, false);
        assertThat(score).isCloseTo(0.55, within(0.01));
    }

    @Test
    void corroborationSaturatesAtOne() {
        double score = phase.computeCorroboration(20, 10, 5, true);
        assertThat(score).isCloseTo(1.0, within(0.001));
    }

    @Test
    void corroborationWithZeroSignals() {
        double score = phase.computeCorroboration(0, 0, 0, true);
        assertThat(score).isCloseTo(0.0, within(0.001));
    }

    @Test
    void statedConfidenceNeverLowered() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        String nodeId = store.addNode(NodeInput.of("Darwin", sgId)
                .withConfidence(Confidence.stated(0.9, Instant.now())), TENANT);

        phase.run(TENANT, List.of());

        MindMapNode updated = store.getNode(nodeId, TENANT);
        assertThat(updated.confidence().value()).isCloseTo(0.9, within(0.001));
    }

    @Test
    void statedConfidenceRaisedByStrongCorroboration() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        String darwinId = store.addNode(NodeInput.of("Darwin", sgId)
                .withConfidence(Confidence.stated(0.3, Instant.now())), TENANT);
        for (int i = 0; i < 10; i++) {
            String otherId = store.addNode(NodeInput.of("related-" + i, sgId), TENANT);
            store.addEdge(EdgeInput.of(darwinId, otherId, "knows"), TENANT);
        }
        for (int i = 0; i < 5; i++) {
            memoryStore.store(MemoryInput.of(Subject.of("person", "Darwin"),
                    EXPERIENCE, TENANT, "memory " + i)
                    .withAttribute("related_entities", "Darwin"));
        }

        phase.run(TENANT, List.of());

        MindMapNode updated = store.getNode(darwinId, TENANT);
        assertThat(updated.confidence().value()).isGreaterThan(0.3);
        assertThat(updated.property("confidence-calibrated")).hasValue("true");
    }

    @Test
    void inferredConfidenceReplacedFreely() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        String nodeId = store.addNode(NodeInput.of("Darwin", sgId)
                .withConfidence(Confidence.inferred(0.9, Instant.now())), TENANT);

        phase.run(TENANT, List.of());

        MindMapNode updated = store.getNode(nodeId, TENANT);
        assertThat(updated.confidence().value()).isLessThan(0.1);
        assertThat(updated.property("confidence-calibrated")).hasValue("true");
    }

    @Test
    void mentionCacheCountsAcrossMultipleMemories() {
        for (int i = 0; i < 3; i++) {
            memoryStore.store(MemoryInput.of(Subject.of("person", "test"),
                    EXPERIENCE, TENANT, "memory " + i)
                    .withAttribute("related_entities", "Darwin,Beagle"));
        }

        Map<String, Integer> cache = phase.buildMentionCache(TENANT);
        assertThat(cache).containsEntry("darwin", 3);
        assertThat(cache).containsEntry("beagle", 3);
    }

    @Test
    void mentionCacheIsCaseInsensitive() {
        memoryStore.store(MemoryInput.of(Subject.of("person", "test"),
                                         EXPERIENCE, TENANT, "memory 1")
                                     .withAttribute("related_entities", "Darwin"));
        memoryStore.store(MemoryInput.of(Subject.of("person", "test"),
                                         EXPERIENCE, TENANT, "memory 2")
                                     .withAttribute("related_entities", "darwin"));
        memoryStore.store(MemoryInput.of(Subject.of("person", "test"),
                                         EXPERIENCE, TENANT, "memory 3")
                                     .withAttribute("related_entities", "DARWIN"));

        Map<String, Integer> cache = phase.buildMentionCache(TENANT);
        assertThat(cache).containsEntry("darwin", 3);
    }


    @Test
    void noUpdateWhenConfidenceUnchanged() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        String nodeId = store.addNode(NodeInput.of("Darwin", sgId)
                .withConfidence(Confidence.inferred(0.0, Instant.now())), TENANT);

        phase.run(TENANT, List.of());

        MindMapNode updated = store.getNode(nodeId, TENANT);
        assertThat(updated.property("confidence-calibrated")).isEmpty();
    }

    @Test
    void sourcePassagesSignalUsedWhenPresent() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        String nodeId = store.addNode(NodeInput.of("Darwin", sgId)
                .withConfidence(Confidence.inferred(0.0, Instant.now()))
                .withProperties(Map.of("source-passages", "p1,p2,p3")), TENANT);

        phase.run(TENANT, List.of());

        MindMapNode updated = store.getNode(nodeId, TENANT);
        assertThat(updated.confidence().value()).isCloseTo(0.2, within(0.01));
        assertThat(updated.property("confidence-calibrated")).hasValue("true");
    }

    @Test
    void factoryCreatesPhase() {
        var phase = InceptionConsolidationFactory.confidenceCalibration(store, memoryStore);
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("confidence-calibration");
    }

}
