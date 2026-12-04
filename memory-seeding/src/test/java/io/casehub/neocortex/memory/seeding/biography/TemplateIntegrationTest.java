package io.casehub.neocortex.memory.seeding.biography;

import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TemplateIntegrationTest {

    @Test
    void fullRoundTrip_templateImport_createsSchemaSubgraph() {
        var mindMapStore = new InMemoryMindMapStore();
        var handler = new CognitiveSchemaHandler(mindMapStore);

        var schemas = List.of(
                new CognitiveSchemaEntry("s1", "formative",
                        "Limitation transcended through expression", 0.85, "INFERRED",
                        List.of("s2"), Map.of()),
                new CognitiveSchemaEntry("s2", "distortion-tendency",
                        "All-or-nothing under stress", 0.70, "INFERRED",
                        List.of(), Map.of("distortionType", "all-or-nothing")),
                new CognitiveSchemaEntry("s3", "appraisal-bias",
                        "High abandonment threat weighting", 0.75, "INFERRED",
                        List.of(), Map.of("secBias.relevance", "0.9")),
                new CognitiveSchemaEntry("s4", "drive-narrative",
                        "Competence through defiance", 0.80, "INFERRED",
                        List.of(), Map.of("driveAxis", "competence")),
                new CognitiveSchemaEntry("s5", "behavioural-pattern",
                        "Withdraw then counter-attack creatively", 0.75, "INFERRED",
                        List.of(), Map.of("capsPattern", "threat-withdraw-create"))
        );

        var profile = new BiographyProfile("agent-1", "tenant-1",
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), schemas);

        handler.handle(profile, "agent-1", "tenant-1");

        var subgraphs = mindMapStore.listSubgraphs("tenant-1");
        var schemaSg = subgraphs.stream()
                .filter(sg -> SubgraphTypes.COGNITIVE_SCHEMA.equals(sg.type()))
                .findFirst().orElseThrow();
        var nodes = mindMapStore.nodesIn(schemaSg.id(), "tenant-1");
        assertEquals(5, nodes.size());

        var formativeNode = nodes.stream()
                .filter(n -> n.name().contains("Limitation")).findFirst().orElseThrow();
        assertEquals("formative", formativeNode.property("schema-type").orElse(""));
        assertEquals("template-import", formativeNode.provenance());
        assertEquals("s1", formativeNode.property("template-id").orElse(""));

        var driveNode = nodes.stream()
                .filter(n -> n.name().contains("defiance")).findFirst().orElseThrow();
        assertEquals("competence", driveNode.property("driveAxis").orElse(""));

        var edges = mindMapStore.neighbors(formativeNode.id(), "tenant-1");
        assertEquals(1, edges.size());
        assertEquals("related-schema", edges.get(0).edgeType());
    }

    @Test
    void reimportIsIdempotent_nodesNotDuplicated() {
        var mindMapStore = new InMemoryMindMapStore();
        var handler = new CognitiveSchemaHandler(mindMapStore);

        var schemas = List.of(
                new CognitiveSchemaEntry("s1", "formative",
                        "Limitation transcended through expression", 0.85, "INFERRED",
                        List.of(), Map.of()),
                new CognitiveSchemaEntry("s2", "appraisal-bias",
                        "High threat weighting", 0.75, "INFERRED",
                        List.of(), Map.of())
        );

        var profile = new BiographyProfile("agent-1", "tenant-1",
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), schemas);

        handler.handle(profile, "agent-1", "tenant-1");
        handler.handle(profile, "agent-1", "tenant-1");

        var sgId = mindMapStore.listSubgraphs("tenant-1").stream()
                .filter(sg -> SubgraphTypes.COGNITIVE_SCHEMA.equals(sg.type()))
                .findFirst().orElseThrow().id();
        assertEquals(2, mindMapStore.nodesIn(sgId, "tenant-1").size(),
                     "Double import should not duplicate nodes");
    }

    @Test
    void schemaPropertiesPreservedThroughImport() {
        var mindMapStore = new InMemoryMindMapStore();
        var handler = new CognitiveSchemaHandler(mindMapStore);

        var schema = new CognitiveSchemaEntry("s1", "appraisal-bias",
                "High abandonment threat weighting", 0.75, "INFERRED",
                List.of(), Map.of("secBias.relevance", "0.9", "driveAxis", "affiliation"));

        var profile = new BiographyProfile("agent-1", "tenant-1",
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(schema));

        handler.handle(profile, "agent-1", "tenant-1");

        var sgId = mindMapStore.listSubgraphs("tenant-1").stream()
                .filter(sg -> SubgraphTypes.COGNITIVE_SCHEMA.equals(sg.type()))
                .findFirst().orElseThrow().id();
        var node = mindMapStore.nodesIn(sgId, "tenant-1").get(0);
        assertEquals("appraisal-bias", node.property("schema-type").orElse(""));
        assertEquals("0.9", node.property("secBias.relevance").orElse(""));
        assertEquals("affiliation", node.property("driveAxis").orElse(""));
    }
}
