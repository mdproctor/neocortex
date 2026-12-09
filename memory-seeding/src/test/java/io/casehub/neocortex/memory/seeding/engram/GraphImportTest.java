package io.casehub.neocortex.memory.seeding.engram;

import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static io.casehub.neocortex.memory.seeding.engram.EngramImporterTest.PRINCIPAL;
import static org.assertj.core.api.Assertions.assertThat;

class GraphImportTest {

    private static final String TENANT = "tenant-1";
    private static final ImportConfig CONFIG = new ImportConfig(TENANT, "agent-1", "Darwin", "darwin");

    private static final String ENGRAM = """
            {
              "format": "v2",
              "subject": "darwin",
              "stats": {},
              "nodes": [
                {
                  "name": "Charles Darwin",
                  "subgraph_type": "person",
                  "properties": {"lifecycle.born": "1809-02-12", "lifecycle.died": "1882-04-19"},
                  "traits": ["Personable"],
                  "pad": {"pleasure": 0.3, "arousal": -0.2, "dominance": 0.4},
                  "confidence": {"origin": "STATED", "value": 0.95}
                },
                {
                  "name": "Natural Selection",
                  "subgraph_type": "concept",
                  "properties": {"description": "Theory of evolution"},
                  "source_passages": ["p-001", "p-005"]
                },
                {
                  "name": "Scientific Independence",
                  "subgraph_type": "goal",
                  "goal_tier": "thematic",
                  "goal_horizon": "aspirational",
                  "goal_status": "active",
                  "properties": {}
                }
              ],
              "edges": [
                {
                  "source": "Charles Darwin",
                  "target": "Natural Selection",
                  "type": "discovered",
                  "confidence_origin": "STATED",
                  "validation_tier": "REGISTERED",
                  "source_passage": "p-001"
                },
                {
                  "source": "Charles Darwin",
                  "target": "Scientific Independence",
                  "type": "pursues"
                }
              ],
              "memories": [],
              "entity_enrichments": {},
              "personality_profile": {},
              "trajectories": {}
            }
            """;

    @Test
    void subgraphsCreated() {
        var mindMap = new InMemoryMindMapStore();
        var importer = new EngramImporter(mindMap, new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());

        importer.importEngram(new ByteArrayInputStream(ENGRAM.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var subgraphs = mindMap.listSubgraphs(TENANT);
        assertThat(subgraphs).hasSizeGreaterThanOrEqualTo(10);
        assertThat(subgraphs.stream().map(s -> s.type()).toList())
                .contains("person", "concept", "goal", "behavioral", "cognitive-schema", "cognitive");
    }

    @Test
    void nodesImportedWithPadAndTraits() {
        var mindMap = new InMemoryMindMapStore();
        var importer = new EngramImporter(mindMap, new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());

        var result = importer.importEngram(
                new ByteArrayInputStream(ENGRAM.getBytes(StandardCharsets.UTF_8)), CONFIG);

        assertThat(result.nodes()).isEqualTo(3);

        var darwin = mindMap.search(MindMapQuery.of(TENANT, 10).withText("Charles Darwin"));
        assertThat(darwin).hasSize(1);
        var node = darwin.getFirst();
        assertThat(node.pleasure()).isEqualTo(0.3);
        assertThat(node.arousal()).isEqualTo(-0.2);
        assertThat(node.dominance()).isEqualTo(0.4);
        assertThat(node.traits()).contains("Personable");
    }

    @Test
    void edgesImportedWithProperties() {
        var mindMap = new InMemoryMindMapStore();
        var importer = new EngramImporter(mindMap, new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());

        var result = importer.importEngram(
                new ByteArrayInputStream(ENGRAM.getBytes(StandardCharsets.UTF_8)), CONFIG);

        assertThat(result.edges()).isEqualTo(2);
    }

    @Test
    void goalNodeProperties_stored() {
        var mindMap = new InMemoryMindMapStore();
        var importer = new EngramImporter(mindMap, new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());

        importer.importEngram(new ByteArrayInputStream(ENGRAM.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var goals = mindMap.search(MindMapQuery.of(TENANT, 10).withText("Scientific Independence"));
        assertThat(goals).hasSize(1);
        var goal = goals.getFirst();
        assertThat(goal.properties()).containsEntry("goal.tier", "thematic");
        assertThat(goal.properties()).containsEntry("goal.horizon", "aspirational");
        assertThat(goal.properties()).containsEntry("goal.status", "active");
    }

    @Test
    void temporalBounds_resolved() {
        var mindMap = new InMemoryMindMapStore();
        var importer = new EngramImporter(mindMap, new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());

        importer.importEngram(new ByteArrayInputStream(ENGRAM.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var darwin = mindMap.search(MindMapQuery.of(TENANT, 10).withText("Charles Darwin"));
        assertThat(darwin).hasSize(1);
        assertThat(darwin.getFirst().validFrom()).isNotNull();
        assertThat(darwin.getFirst().validUntil()).isNotNull();
    }

    @Test
    void sourcePassages_storedAsProperty() {
        var mindMap = new InMemoryMindMapStore();
        var importer = new EngramImporter(mindMap, new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());

        importer.importEngram(new ByteArrayInputStream(ENGRAM.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var concept = mindMap.search(MindMapQuery.of(TENANT, 10).withText("Natural Selection"));
        assertThat(concept).hasSize(1);
        assertThat(concept.getFirst().properties()).containsEntry("source-passages", "p-001,p-005");
    }
}
