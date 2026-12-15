package io.casehub.neocortex.generation.bioml;

import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.platform.api.identity.CurrentPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BiomlCompilerTest {

    private static final String TENANT = "test-tenant";
    private static final CurrentPrincipal PRINCIPAL = new CurrentPrincipal() {
        @Override public String actorId() { return "test"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return TENANT; }
        @Override public boolean isCrossTenantAdmin() { return false; }
    };

    private MindMapStore mindMap;
    private CaseMemoryStore memory;

    @BeforeEach
    void setUp() {
        mindMap = new InMemoryMindMapStore();
        memory = new InMemoryMemoryStore(PRINCIPAL);
    }

    @Test
    void compilesEntityToNode() throws Exception {
        var doc = BiomlParser.parse(loadFixture("sulivan-minimal.bioml"));
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        assertTrue(result.nodes() > 0);
        var node = mindMap.resolveNode("Bartholomew James Sulivan", null, TENANT);
        assertNotNull(node, "Entity node should exist");
    }

    @Test
    void compilesRelationshipToEdge() throws Exception {
        var doc = BiomlParser.parse(loadFixture("sulivan-minimal.bioml"));
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        assertTrue(result.edges() > 0);
    }

    @Test
    void compilesEventToExperienceMemory() throws Exception {
        var doc = BiomlParser.parse(loadFixture("sulivan-minimal.bioml"));
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        assertTrue(result.memories() > 0);
    }

    @Test
    void createsSubgraphs() throws Exception {
        var doc = BiomlParser.parse(loadFixture("sulivan-minimal.bioml"));
        BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        var subgraphs = mindMap.listSubgraphs(TENANT);
        assertTrue(subgraphs.stream()
                .anyMatch(sg -> sg.type().equals(SubgraphTypes.PERSON)));
    }

    @Test
    void setsConfidenceOnNodes() throws Exception {
        var doc = BiomlParser.parse(loadFixture("sulivan-minimal.bioml"));
        BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        var node = mindMap.resolveNode("Bartholomew James Sulivan", null, TENANT);
        assertNotNull(node);
        assertNotNull(node.confidence());
    }

    @Test
    void compileResultTracksEntityNodeIds() throws Exception {
        var doc = BiomlParser.parse(loadFixture("sulivan-minimal.bioml"));
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        assertTrue(result.entityNodeIds().containsKey("sulivan"));
        var nodeId = result.entityNodeIds().get("sulivan");
        var node = mindMap.getNode(nodeId, TENANT);
        assertNotNull(node);
        assertEquals("Bartholomew James Sulivan", node.name());
    }

    private String loadFixture(String name) throws Exception {
        return Files.readString(Path.of("src/test/resources/bioml/" + name));
    }
}
