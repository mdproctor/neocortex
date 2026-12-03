package io.casehub.neocortex.mindmap.intelligence;

import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SchemalikeTraitRuleTest {

    private static final String TENANT = "t1";
    private final SchemalikeTraitRule rule = new SchemalikeTraitRule();
    private final InMemoryMindMapStore store = new InMemoryMindMapStore();

    @Test
    void matchesNodeInCognitiveSchemaSubgraphWithSchemaType() {
        var sgId = store.createSubgraph(new SubgraphInput("schemas", SubgraphTypes.COGNITIVE_SCHEMA, null), TENANT);
        var nodeId = store.addNode(NodeInput.of("test-schema", sgId)
                .withProperties(Map.of("schema-type", "formative")), TENANT);
        var node = store.getNode(nodeId, TENANT);
        assertTrue(rule.matches(node, List.of()));
    }

    @Test
    void doesNotMatchNodeInOtherSubgraph() {
        var sgId = store.createSubgraph(new SubgraphInput("cognitive", SubgraphTypes.COGNITIVE, null), TENANT);
        var nodeId = store.addNode(NodeInput.of("some-belief", sgId)
                .withProperties(Map.of("schema-type", "formative")), TENANT);
        var node = store.getNode(nodeId, TENANT);
        assertFalse(rule.matches(node, List.of()));
    }

    @Test
    void doesNotMatchNodeWithoutSchemaTypeProperty() {
        var sgId = store.createSubgraph(new SubgraphInput("schemas", SubgraphTypes.COGNITIVE_SCHEMA, null), TENANT);
        var nodeId = store.addNode(NodeInput.of("bare-node", sgId), TENANT);
        var node = store.getNode(nodeId, TENANT);
        assertFalse(rule.matches(node, List.of()));
    }

    @Test
    void traitNameIsSchemalike() {
        assertEquals("Schemalike", rule.traitName());
    }
}
