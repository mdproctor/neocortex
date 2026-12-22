package io.casehub.neocortex.generation.bioml;

import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.MemoryScanRequest;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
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
    void reusesExistingNodeWhenCanonicalNameMatches() {
        // Pre-populate store with an entity (simulating InventoryCompiler)
        String subgraphId      = mindMap.createSubgraph(new SubgraphInput("person", SubgraphTypes.PERSON, null), TENANT);
        String inventoryNodeId = mindMap.addNode(NodeInput.of("Charles Darwin", subgraphId), TENANT);

        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @entity darwin
                         type: person
                         canonical: "Charles Darwin"
                         confidence: stated
                       """;
        var doc    = BiomlParser.parse(bioml);
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        assertEquals(0, result.nodes(), "Should not create a new node for existing entity");
        var  allNodes    = mindMap.search(MindMapQuery.of(TENANT, 10000));
        long darwinNodes = allNodes.stream().filter(n -> n.name().equals("Charles Darwin")).count();
        assertEquals(1, darwinNodes, "Only one node with canonical name 'Charles Darwin'");
    }

    @Test
    void dedupedEntityMapsIdToExistingNodeId() {
        String subgraphId      = mindMap.createSubgraph(new SubgraphInput("person", SubgraphTypes.PERSON, null), TENANT);
        String inventoryNodeId = mindMap.addNode(NodeInput.of("Charles Darwin", subgraphId), TENANT);

        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @entity darwin
                         type: person
                         canonical: "Charles Darwin"
                         confidence: stated
                       """;
        var doc    = BiomlParser.parse(bioml);
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        assertEquals(inventoryNodeId, result.entityNodeIds().get("darwin"),
                     "BioML entity ID should map to the inventory's existing node ID");
    }

    @Test
    void dedupedEntityStillAddsAliases() {
        String subgraphId      = mindMap.createSubgraph(new SubgraphInput("person", SubgraphTypes.PERSON, null), TENANT);
        String inventoryNodeId = mindMap.addNode(NodeInput.of("Charles Darwin", subgraphId), TENANT);

        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @entity darwin
                         type: person
                         canonical: "Charles Darwin"
                         confidence: stated
                         aliases: "C. Darwin", "Charles Robert Darwin"
                       """;
        var doc = BiomlParser.parse(bioml);
        BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        var aliases = mindMap.getAliases(inventoryNodeId, TENANT);
        assertTrue(aliases.contains("c. darwin"), "BioML alias should be added to existing node");
        assertTrue(aliases.contains("charles robert darwin"), "BioML alias should be added to existing node");
    }

    @Test
    void dedupedEntityStillCompilesPsychAndPeriodContent() {
        String subgraphId = mindMap.createSubgraph(new SubgraphInput("person", SubgraphTypes.PERSON, null), TENANT);
        mindMap.addNode(NodeInput.of("Bartholomew Sulivan", subgraphId), TENANT);

        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @entity sulivan
                         type: person
                         canonical: "Bartholomew Sulivan"
                         confidence: stated
                       
                         @period beagle (1831-1836)
                           description: Served as second lieutenant on HMS Beagle.
                       
                           psych
                             felt: respected, safe
                       """;
        var doc    = BiomlParser.parse(bioml);
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        assertEquals(0, result.nodes(), "Should not create duplicate node");
        assertTrue(result.memories() > 0, "Psych and period content should still produce memories");
        var moods = memory.scan(new MemoryScanRequest(TENANT, "mood", null, null, 100, null));
        assertTrue(moods.stream().anyMatch(m -> m.text().contains("respected")),
                   "Mood memory from psych block should exist");
    }

    @Test
    void participantMemoryIncludesCanonicalName() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: darwin
                         subject-name: "Charles Darwin"
                         sources: test
                       
                       @entity sulivan
                         type: person
                         canonical: "Bartholomew James Sulivan"
                         confidence: stated
                       
                       @period voyage (1831-1836)
                       
                         @event survey-work
                           when: 1834
                           confidence: stated
                           description: Sulivan conducted hydrographic surveys.
                       
                           @participant sulivan
                             role: surveyor
                       """;
        var doc    = BiomlParser.parse(bioml);
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        var experiences = memory.scan(new MemoryScanRequest(TENANT, "experience", null, null, 100, null));
        boolean found = experiences.stream().anyMatch(m ->
                                                              m.text().contains("Bartholomew James Sulivan") && m.text().contains("surveys"));
        assertTrue(found, "Participant memory text should include entity canonical name");
    }

    @Test
    void eventRelatesRendersCanonicalNames() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: darwin
                         subject-name: "Charles Darwin"
                         sources: test
                       
                       @entity wedgwood-family
                         type: organisation
                         canonical: "Wedgwood family"
                         confidence: stated
                       
                       @period cambridge (1828-1831)
                       
                         @event abolitionism
                           when: 1830
                           confidence: stated
                           description: Darwin became involved in abolitionist circles.
                           relates: wedgwood-family
                       """;
        var doc = BiomlParser.parse(bioml);
        BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        var experiences = memory.scan(new MemoryScanRequest(TENANT, "experience", null, null, 100, null));
        boolean found = experiences.stream().anyMatch(m ->
                                                              m.text().contains("Wedgwood family") && m.text().contains("abolitionist"));
        assertTrue(found, "Related entity canonical name should appear in memory text");
    }

    @Test
    void entityPeriodDescriptionIncludesEntityName() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: darwin
                         subject-name: "Charles Darwin"
                         sources: test
                       
                       @entity sulivan
                         type: person
                         canonical: "Bartholomew James Sulivan"
                         confidence: stated
                       
                         @period beagle (1831-1836)
                           description: Served as second lieutenant on HMS Beagle.
                       """;
        var doc = BiomlParser.parse(bioml);
        BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        var experiences = memory.scan(new MemoryScanRequest(TENANT, "experience", null, null, 100, null));
        boolean found = experiences.stream().anyMatch(m ->
                                                              m.text().contains("Bartholomew James Sulivan") && m.text().contains("second lieutenant"));
        assertTrue(found, "Entity period description should include entity canonical name");
    }

    @Test
    void compileReturnsPersonalityFromDocument() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: darwin
                         subject-name: "Charles Darwin"
                         sources: test

                       @personality darwin
                         disposition-socialOrient: introvert
                         disposition-ruleFollowing: strict
                         disposition-riskAppetite: cautious
                         disposition-autonomy: autonomous
                         disposition-conflictMode: avoiding
                         facet-anxiousness: 65
                         facet-withdrawal: 55
                         attachment-style: secure-anxious
                       """;
        var doc = BiomlParser.parse(bioml);
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        assertNotNull(result.personality(), "Personality should be returned in CompileResult");
        assertEquals("introvert", result.personality().disposition().get("socialOrient"));
        assertEquals(65, result.personality().facets().get("anxiousness"));
        assertEquals("secure-anxious", result.personality().attachment().get("style"));
    }

    @Test
    void personalityProfileBuilderProducesEngramFormat() throws Exception {
        String bioml = """
                       @bioml
                         version: 1
                         subject: darwin
                         subject-name: "Charles Darwin"
                         sources: test

                       @personality darwin
                         disposition-socialOrient: introvert
                         disposition-ruleFollowing: strict
                         disposition-riskAppetite: cautious
                         disposition-autonomy: autonomous
                         disposition-conflictMode: avoiding
                         facet-anxiousness: 65
                         facet-withdrawal: 55
                         attachment-style: secure-anxious
                       """;
        var doc = BiomlParser.parse(bioml);
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);
        var profileJson = PersonalityProfileBuilder.toJson(result.personality());

        assertNotNull(profileJson);
        assertEquals("introvert", profileJson.path("disposition").path("socialOrient").asText());
        assertEquals(65, profileJson.path("frameworks").path("ampd").path("anxiousness").asInt());
        assertEquals("secure-anxious", profileJson.path("frameworks").path("attachment").path("style").asText());
    }

    @Test
    void personalityProfileIncludedInSerializedEngram() throws Exception {
        String bioml = """
                       @bioml
                         version: 1
                         subject: darwin
                         subject-name: "Charles Darwin"
                         sources: test

                       @personality darwin
                         disposition-socialOrient: introvert
                         disposition-autonomy: autonomous
                         facet-anxiousness: 65
                       """;
        var doc = BiomlParser.parse(bioml);
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);
        var profileJson = PersonalityProfileBuilder.toJson(result.personality());

        var caps = new io.casehub.neocortex.caps.testing.InMemoryCapsEngine();
        var registry = new io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry();
        String engramJson = io.casehub.neocortex.memory.seeding.engram.EngramSerializer.serialize(
                mindMap, memory, caps, registry, TENANT, "Charles Darwin", profileJson);

        var tree = new com.fasterxml.jackson.databind.ObjectMapper().readTree(engramJson);
        var profile = tree.path("personality_profile");
        assertEquals("introvert", profile.path("disposition").path("socialOrient").asText());
        assertEquals(65, profile.path("frameworks").path("ampd").path("anxiousness").asInt());
    }
}
