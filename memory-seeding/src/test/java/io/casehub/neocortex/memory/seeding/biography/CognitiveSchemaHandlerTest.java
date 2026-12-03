package io.casehub.neocortex.memory.seeding.biography;

import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CognitiveSchemaHandlerTest {

    private static final String AGENT = "agent-1";
    private static final String TENANT = "tenant-1";
    private final InMemoryMindMapStore mindMapStore = new InMemoryMindMapStore();
    private final CognitiveSchemaHandler handler = new CognitiveSchemaHandler(mindMapStore);

    @Test
    void importsSchemaNodesIntoCognitiveSchemaSubgraph() {
        var schema1 = new CognitiveSchemaEntry(
                "s1", "formative",
                "Physical limitation can be transcended through creative expression",
                0.85, "INFERRED", List.of("s2"), Map.of());
        var schema2 = new CognitiveSchemaEntry(
                "s2", "distortion-tendency",
                "Under stress I see situations as total triumph or total failure",
                0.70, "INFERRED", List.of(), Map.of("distortionType", "all-or-nothing"));

        handler.handle(profileWith(List.of(schema1, schema2)), AGENT, TENANT);

        var subgraphs = mindMapStore.listSubgraphs(TENANT);
        var schemaSg = subgraphs.stream()
                .filter(sg -> SubgraphTypes.COGNITIVE_SCHEMA.equals(sg.type()))
                .findFirst();
        assertTrue(schemaSg.isPresent(), "COGNITIVE_SCHEMA subgraph should be created");

        var nodes = mindMapStore.nodesIn(schemaSg.get().id(), TENANT);
        assertEquals(2, nodes.size());

        var formativeNode = nodes.stream()
                .filter(n -> n.property("schema-type").orElse("").equals("formative"))
                .findFirst().orElseThrow();
        assertEquals("Physical limitation can be transcended through creative expression",
                     formativeNode.name());
        assertEquals("template-import", formativeNode.provenance());
    }

    @Test
    void storesSchemaTypeAndTemplateIdAsProperties() {
        var schema = new CognitiveSchemaEntry(
                "s1", "appraisal-bias", "High threat weighting",
                0.75, "INFERRED", List.of(), Map.of("secBias.relevance", "0.9"));

        handler.handle(profileWith(List.of(schema)), AGENT, TENANT);

        var sgId = findSchemaSubgraphId();
        var node = mindMapStore.nodesIn(sgId, TENANT).get(0);
        assertEquals("appraisal-bias", node.property("schema-type").orElse(""));
        assertEquals("s1", node.property("template-id").orElse(""));
        assertEquals("0.9", node.property("secBias.relevance").orElse(""));
    }

    @Test
    void createsInterSchemaEdges() {
        var schema1 = new CognitiveSchemaEntry(
                "s1", "formative", "Schema one", 0.85, "INFERRED", List.of("s2"), Map.of());
        var schema2 = new CognitiveSchemaEntry(
                "s2", "distortion-tendency", "Schema two", 0.70, "INFERRED", List.of(), Map.of());

        handler.handle(profileWith(List.of(schema1, schema2)), AGENT, TENANT);

        var sgId = findSchemaSubgraphId();
        var nodes = mindMapStore.nodesIn(sgId, TENANT);
        var node1 = nodes.stream().filter(n -> "Schema one".equals(n.name())).findFirst().orElseThrow();

        var edges = mindMapStore.neighbors(node1.id(), TENANT);
        assertFalse(edges.isEmpty(), "Inter-schema edge should exist");
        assertEquals("related-schema", edges.get(0).edgeType());
    }

    @Test
    void handlesIdempotentReimport() {
        var schema = new CognitiveSchemaEntry(
                "s1", "formative", "Schema one", 0.85, "INFERRED", List.of(), Map.of());

        handler.handle(profileWith(List.of(schema)), AGENT, TENANT);
        handler.handle(profileWith(List.of(schema)), AGENT, TENANT);

        var sgId = findSchemaSubgraphId();
        var nodes = mindMapStore.nodesIn(sgId, TENANT);
        assertEquals(1, nodes.size(), "Reimport should not duplicate nodes");
    }

    @Test
    void handlesEmptySchemaList() {
        handler.handle(profileWith(List.of()), AGENT, TENANT);
        var subgraphs = mindMapStore.listSubgraphs(TENANT);
        assertTrue(subgraphs.stream().noneMatch(sg -> SubgraphTypes.COGNITIVE_SCHEMA.equals(sg.type())),
                   "No subgraph should be created for empty schema list");
    }

    private String findSchemaSubgraphId() {
        return mindMapStore.listSubgraphs(TENANT).stream()
                .filter(sg -> SubgraphTypes.COGNITIVE_SCHEMA.equals(sg.type()))
                .findFirst().orElseThrow().id();
    }

    private BiographyProfile profileWith(List<CognitiveSchemaEntry> schemas) {
        return new BiographyProfile(AGENT, TENANT,
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), schemas);
    }
}
