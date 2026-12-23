package io.casehub.neocortex.generation.bioml;

import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test
    void skipsSupersededEntity() throws Exception {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @entity darwin
                         type: person
                         canonical: "Charles Darwin (original)"
                         confidence: stated
                         layer: 0
                         superseded-by: entity:darwin-consolidated
                       
                       @entity darwin-consolidated
                         type: person
                         canonical: "Charles Darwin (consolidated)"
                         confidence: stated
                         layer: 1
                         replaces: entity:darwin
                       """;
        var doc    = BiomlParser.parse(bioml);
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        assertEquals(1, result.nodes());
        var node = mindMap.resolveNode("Charles Darwin (consolidated)", null, TENANT);
        assertNotNull(node, "Canonical entity should compile");
        var originalNode = mindMap.resolveNode("Charles Darwin (original)", null, TENANT);
        assertNull(originalNode, "Superseded entity should not compile");
    }

    @Test
    void skipsSupersededEventMemories() throws Exception {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test-subject
                         subject-name: "Test"
                         sources: test-source
                       
                       @period p1 (1800-1900)
                         @event original-event
                           when: 1833
                           confidence: stated
                           description: Original description
                           superseded-by: event:consolidated-event
                       
                         @event consolidated-event
                           when: 1833
                           confidence: stated
                           description: Consolidated description
                           replaces: event:original-event
                       """;
        var doc    = BiomlParser.parse(bioml);
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        assertEquals(1, result.memories(), "Only canonical event should produce memory");
    }

    @Test
    void unresolvedEntityRefDoesNotCreatePhantomNode() throws Exception {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test-subject
                         subject-name: "Test"
                         sources: test-source
                       
                       @entity darwin
                         type: person
                         canonical: "Charles Darwin"
                         confidence: stated
                       
                       @belief natural-selection
                         content: "Species evolve through natural selection"
                         holder: darwen
                         confidence: stated
                       """;
        var doc    = BiomlParser.parse(bioml);
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        assertEquals(2, result.nodes(), "Entity + cognitive node — no phantom for 'darwen'");
        assertFalse(result.entityNodeIds().containsKey("darwen"), "Typo reference should not create an entity");
    }

    @Test
    void compilesPersonalityToCognitiveDefaults() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: darwin
                         subject-name: "Charles Darwin"
                         sources: test-source
                       
                       @personality darwin
                         disposition-socialOrient: introvert
                         disposition-ruleFollowing: strict
                         disposition-riskAppetite: cautious
                         disposition-autonomy: autonomous
                         disposition-conflictMode: avoiding
                         facet-anxiousness: 65
                         facet-withdrawal: 55
                         facet-rigid_perfectionism: 70
                         facet-risk_taking: 25
                         facet-impulsivity: 20
                         facet-hostility: 15
                       """;
        var doc      = BiomlParser.parse(bioml);
        var registry = new CognitiveDefaultsRegistry();
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT,
                                           registry, "agent-darwin");

        assertTrue(result.personalityDerived());
        var defaults = registry.forAgent("agent-darwin");
        assertTrue(defaults.isPresent(), "Cognitive defaults should be registered");
        assertEquals("introvert", defaults.get().descriptor().disposition().socialOrient());
    }

    @Test
    void noPersonality_personalityDerivedIsFalse() throws Exception {
        var doc      = BiomlParser.parse(loadFixture("sulivan-minimal.bioml"));
        var registry = new CognitiveDefaultsRegistry();
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT,
                                           registry, "agent-sulivan");

        assertFalse(result.personalityDerived());
        assertTrue(registry.forAgent("agent-sulivan").isEmpty());
    }

    @Test
    void personalityFacetsNormalized0to1() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @personality test
                         disposition-socialOrient: extrovert
                         disposition-ruleFollowing: flexible
                         disposition-riskAppetite: bold
                         disposition-autonomy: collaborative
                         disposition-conflictMode: competing
                         facet-anxiousness: 80
                       """;
        var doc      = BiomlParser.parse(bioml);
        var registry = new CognitiveDefaultsRegistry();
        BiomlCompiler.compile(doc, mindMap, memory, TENANT, registry, "agent-test");

        var defaults = registry.forAgent("agent-test").orElseThrow();
        var anxiousness = defaults.descriptor().personalityFacets().stream()
                                  .filter(f -> f.facet().equals("Anxiousness")).findFirst();
        assertTrue(anxiousness.isPresent());
        assertEquals(0.80, anxiousness.get().score(), 0.001);
    }

}
