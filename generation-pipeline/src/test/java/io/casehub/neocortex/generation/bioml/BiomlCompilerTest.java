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

        var personality = doc.personality();
        assertNotNull(personality, "Personality should be parsed from document");
        assertEquals("introvert", personality.disposition().get("socialOrient"));
        assertEquals(65, personality.facets().get("anxiousness"));
        assertEquals("secure-anxious", personality.attachment().get("style"));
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
        var profileJson = PersonalityProfileBuilder.toJson(doc.personality());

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
        var profileJson = PersonalityProfileBuilder.toJson(doc.personality());

        var caps = new io.casehub.neocortex.caps.testing.InMemoryCapsEngine();
        var registry = new io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry();
        String engramJson = io.casehub.neocortex.memory.seeding.engram.EngramSerializer.serialize(
                mindMap, memory, caps, registry, TENANT, "Charles Darwin", profileJson);

        var tree = new com.fasterxml.jackson.databind.ObjectMapper().readTree(engramJson);
        var profile = tree.path("personality_profile");
        assertEquals("introvert", profile.path("disposition").path("socialOrient").asText());
        assertEquals(65, profile.path("frameworks").path("ampd").path("anxiousness").asInt());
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
        var registry = new io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry();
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
        var registry = new io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry();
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
        var registry = new io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry();
        BiomlCompiler.compile(doc, mindMap, memory, TENANT, registry, "agent-test");

        var defaults = registry.forAgent("agent-test").orElseThrow();
        var anxiousness = defaults.descriptor().personalityFacets().stream()
                                  .filter(f -> f.facet().equals("Anxiousness")).findFirst();
        assertTrue(anxiousness.isPresent());
        assertEquals(0.80, anxiousness.get().score(), 0.001);
    }

    @Test
    void compilesThemeBlocksToReflectionMemories() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: darwin
                         subject-name: "Charles Darwin"
                         sources: test
                       
                       @wound self-doubt
                         description: Persistent anxiety about professional adequacy
                         manifests-in: event:publication-delay, event:illness-episodes
                         relates: entity:darwin
                       
                       @tension faith-vs-science
                         description: Irreconcilable conflict between religious upbringing and geological evidence
                         manifests-in: event:coral-reef-theory
                       
                       @drive truth-seeking
                         description: Compulsive need to follow evidence regardless of social cost
                         relates: entity:darwin, entity:fitzroy
                       
                       @muse natural-world
                         description: Deep aesthetic and intellectual response to biodiversity
                         manifests-in: event:galapagos-finches
                       """;
        var doc    = BiomlParser.parse(bioml);
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        assertEquals(4, result.memories(), "Each theme block should produce one reflection memory");

        var reflections = memory.scan(new MemoryScanRequest(TENANT, "reflection", null, null, 100, null));
        assertEquals(4, reflections.size());

        assertTrue(reflections.stream().anyMatch(m ->
                                                         m.text().contains("anxiety about professional adequacy")
                                                         && m.attributes().getOrDefault("kind", "").equals("wound")));
        assertTrue(reflections.stream().anyMatch(m ->
                                                         m.text().contains("Irreconcilable conflict")
                                                         && m.attributes().getOrDefault("kind", "").equals("tension")));
        assertTrue(reflections.stream().anyMatch(m ->
                                                         m.text().contains("follow evidence")
                                                         && m.attributes().getOrDefault("kind", "").equals("drive")));
        assertTrue(reflections.stream().anyMatch(m ->
                                                         m.text().contains("biodiversity")
                                                         && m.attributes().getOrDefault("kind", "").equals("muse")));
    }

    @Test
    void themeBlockPsychProducesAdditionalMemories() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: darwin
                         subject-name: "Charles Darwin"
                         sources: test
                       
                       @wound self-doubt
                         description: Persistent anxiety about professional adequacy
                         psych
                           felt: anxious, inadequate
                           mechanism: rumination, avoidance
                       """;
        var doc    = BiomlParser.parse(bioml);
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        assertTrue(result.memories() > 1, "Theme description + psych sub-blocks should produce multiple memories");
        var moods = memory.scan(new MemoryScanRequest(TENANT, "mood", null, null, 100, null));
        assertTrue(moods.stream().anyMatch(m -> m.text().contains("anxious")),
                   "Psych felt should produce mood memory");
        var mechs = memory.scan(new MemoryScanRequest(TENANT, "reflection", null, null, 100, null));
        assertTrue(mechs.stream().anyMatch(m ->
                                                   m.text().contains("rumination") && m.attributes().getOrDefault("kind", "").equals("mechanism")),
                   "Psych mechanism should produce reflection memory");
    }


    @Test
    void compilesAmbivalentTensionToStanceNodes() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: darwin
                         subject-name: "Charles Darwin"
                         sources: test
                       
                       @entity publishing
                         type: concept
                         canonical: publishing
                       
                       @tension publishing-ambivalence
                         subject: publishing
                         approach
                           description: Scientific ambition and desire to establish truth
                           pad: 0.7, 0.8, 0.5
                         avoidance
                           description: Fear of religious backlash and upsetting Emma
                           pad: -0.3, 0.6, -0.2
                       """;
        var doc    = BiomlParser.parse(bioml);
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        assertTrue(result.nodes() >= 3, "Should create entity node + 2 stance nodes");

        var allNodes = new java.util.ArrayList<io.casehub.neocortex.mindmap.MindMapNode>();
        for (var sg : mindMap.listSubgraphs(TENANT)) {
            allNodes.addAll(mindMap.nodesIn(sg.id(), TENANT));
        }

        var stances = allNodes.stream()
                              .filter(n -> n.traits().contains("evaluative-stance"))
                              .toList();
        assertEquals(2, stances.size(), "Should create approach + avoidance stance nodes");

        var approach = stances.stream().filter(n -> n.traits().contains("approach")).findFirst().orElseThrow();
        assertEquals(0.7, approach.pleasure(), 0.001);
        assertEquals(0.8, approach.arousal(), 0.001);
        assertEquals(0.5, approach.dominance(), 0.001);
        assertEquals("authored", approach.property("ambivalence-source").orElse(""));

        var avoidance = stances.stream().filter(n -> n.traits().contains("avoidance")).findFirst().orElseThrow();
        assertEquals(-0.3, avoidance.pleasure(), 0.001);
        assertEquals(0.6, avoidance.arousal(), 0.001);
        assertEquals(-0.2, avoidance.dominance(), 0.001);

        assertTrue(result.edges() >= 2, "Should create evaluates edges");
    }

    @Test
    void ambivalentTensionWithOnlyApproachCreatesOneStance() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: darwin
                         subject-name: "Charles Darwin"
                         sources: test
                       
                       @entity career
                         type: concept
                         canonical: career
                       
                       @tension career-pull
                         subject: career
                         approach
                           description: Strong desire for scientific recognition
                           pad: 0.8, 0.7, 0.6
                       """;
        var doc = BiomlParser.parse(bioml);
        BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        var allNodes = new java.util.ArrayList<io.casehub.neocortex.mindmap.MindMapNode>();
        for (var sg : mindMap.listSubgraphs(TENANT)) {
            allNodes.addAll(mindMap.nodesIn(sg.id(), TENANT));
        }

        var stances = allNodes.stream()
                              .filter(n -> n.traits().contains("evaluative-stance"))
                              .toList();
        assertEquals(1, stances.size(), "Should create only one stance node");
        assertTrue(stances.getFirst().traits().contains("approach"));
    }

    @Test
    void reimportAmbivalentTensionDoesNotDuplicateStances() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: darwin
                         subject-name: "Charles Darwin"
                         sources: test
                       
                       @entity publishing
                         type: concept
                         canonical: publishing
                       
                       @tension publishing-ambivalence
                         subject: publishing
                         approach
                           description: Scientific ambition
                           pad: 0.7, 0.8, 0.5
                         avoidance
                           description: Fear of backlash
                           pad: -0.3, 0.6, -0.2
                       """;
        var doc = BiomlParser.parse(bioml);
        BiomlCompiler.compile(doc, mindMap, memory, TENANT);
        BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        var allNodes = new java.util.ArrayList<io.casehub.neocortex.mindmap.MindMapNode>();
        for (var sg : mindMap.listSubgraphs(TENANT)) {
            allNodes.addAll(mindMap.nodesIn(sg.id(), TENANT));
        }

        var stances = allNodes.stream()
                              .filter(n -> n.traits().contains("evaluative-stance"))
                              .toList();
        assertEquals(2, stances.size(),
                     "Re-import should update, not duplicate stance nodes; found " + stances.size());
    }

    @Test
    void reimportUpdatesStanceDescription() {
        String bioml1 = """
                        @bioml
                          version: 1
                          subject: darwin
                          subject-name: "Charles Darwin"
                          sources: test
                        
                        @entity publishing
                          type: concept
                          canonical: publishing
                        
                        @tension publishing-ambivalence
                          subject: publishing
                          approach
                            description: Original description
                            pad: 0.5, 0.5, 0.5
                        """;
        String bioml2 = """
                        @bioml
                          version: 1
                          subject: darwin
                          subject-name: "Charles Darwin"
                          sources: test
                        
                        @entity publishing
                          type: concept
                          canonical: publishing
                        
                        @tension publishing-ambivalence
                          subject: publishing
                          approach
                            description: Updated description
                            pad: 0.8, 0.7, 0.6
                        """;
        BiomlCompiler.compile(BiomlParser.parse(bioml1), mindMap, memory, TENANT);
        BiomlCompiler.compile(BiomlParser.parse(bioml2), mindMap, memory, TENANT);

        var allNodes = new java.util.ArrayList<io.casehub.neocortex.mindmap.MindMapNode>();
        for (var sg : mindMap.listSubgraphs(TENANT)) {
            allNodes.addAll(mindMap.nodesIn(sg.id(), TENANT));
        }

        var stances = allNodes.stream()
                              .filter(n -> n.traits().contains("evaluative-stance"))
                              .toList();
        assertEquals(1, stances.size(), "Should have exactly one stance after re-import");
        assertEquals(0.8, stances.getFirst().pleasure(), 0.001, "PAD should be updated");
    }

}
