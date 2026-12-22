package io.casehub.neocortex.generation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.generation.bioml.BiomlCompiler;
import io.casehub.neocortex.generation.bioml.BiomlParser;
import io.casehub.neocortex.generation.bioml.InventoryCompiler;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.memory.seeding.engram.EngramSerializer;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.platform.api.identity.CurrentPrincipal;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Full Java generation pipeline: inventory + BioML compilation → engram.json.
 * Replaces the Python-generated engram with a mechanically compiled one that
 * has exhaustive entity coverage from the entity-focused inventory.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DarwinJavaPipelineTest {

    private static final String TENANT = "darwin-java";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final CurrentPrincipal PRINCIPAL = new CurrentPrincipal() {
        @Override public String actorId() { return "pipeline"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return TENANT; }
        @Override public boolean isCrossTenantAdmin() { return false; }
    };

    private InventoryCompiler.CompileResult inventoryResult;
    private BiomlCompiler.CompileResult bioml1Result;
    private BiomlCompiler.CompileResult bioml2Result;
    private InMemoryMindMapStore mindMap;
    private InMemoryMemoryStore memory;
    private int totalNodes, totalEdges, totalMemories;

    @BeforeAll
    void compileAndSerialize() throws IOException {
        Path projectRoot = Path.of("").toAbsolutePath().getParent();
        Path inventoryPath = projectRoot.resolve("biographies/darwin/inventory-entity-focused.json");
        Path bioml1Path = projectRoot.resolve("biographies/darwin/darwin-beagle-sa.bioml");
        Path bioml2Path = projectRoot.resolve("biographies/darwin/darwin-cognitive.bioml");
        Path existingEngramPath = projectRoot.resolve("biographies/darwin/engram.json");

        org.junit.jupiter.api.Assumptions.assumeTrue(Files.exists(inventoryPath),
                "Inventory not found");

        mindMap = new InMemoryMindMapStore();
        memory = new InMemoryMemoryStore(PRINCIPAL);

        // Phase 1: Mechanical entity compilation from inventory
        String inventory = Files.readString(inventoryPath);
        inventoryResult = InventoryCompiler.compile(inventory, mindMap, TENANT);

        // Phase 2: BioML cognitive content (both files, if present)
        if (Files.exists(bioml1Path)) {
            var doc1 = BiomlParser.parse(Files.readString(bioml1Path));
            bioml1Result = BiomlCompiler.compile(doc1, mindMap, memory, TENANT);
        }
        if (Files.exists(bioml2Path)) {
            var doc2 = BiomlParser.parse(Files.readString(bioml2Path));
            bioml2Result = BiomlCompiler.compile(doc2, mindMap, memory, TENANT);
        }

        totalNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000)).size();
        totalEdges = countEdges();
        totalMemories = (bioml1Result != null ? bioml1Result.memories() : 0)
                + (bioml2Result != null ? bioml2Result.memories() : 0);

        // Phase 3: Serialize to engram format
        var caps = new InMemoryCapsEngine();
        var registry = new CognitiveDefaultsRegistry();
        String engramJson = EngramSerializer.serialize(
                mindMap, memory, caps, registry, TENANT, "Charles Darwin");

        // Phase 4: Merge personality_profile and trajectories from existing engram
        if (Files.exists(existingEngramPath)) {
            JsonNode existingRoot = MAPPER.readTree(Files.readString(existingEngramPath));
            ObjectNode newRoot = (ObjectNode) MAPPER.readTree(engramJson);

            JsonNode personality = existingRoot.get("personality_profile");
            if (personality != null && personality.isObject() && !personality.isEmpty()) {
                newRoot.set("personality_profile", personality);
            }
            JsonNode trajectories = existingRoot.get("trajectories");
            if (trajectories != null && !trajectories.isEmpty()) {
                newRoot.set("trajectories", trajectories);
            }

            engramJson = MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(newRoot);
        }

        // Write new engram.json
        Path engramOutput = projectRoot.resolve("biographies/darwin/engram-java-pipeline.json");
        Files.writeString(engramOutput, engramJson);

        printReport(projectRoot);
    }

    private int countEdges() {
        var allNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000));
        var edgeIds = new java.util.HashSet<String>();
        for (var node : allNodes) {
            for (var edge : mindMap.neighbors(node.id(), TENANT)) {
                edgeIds.add(edge.id());
            }
        }
        return edgeIds.size();
    }

    private void printReport(Path projectRoot) throws IOException {
        System.out.println();
        System.out.println("=== Java Pipeline Compilation Report ===");
        System.out.println();
        System.out.println("--- Inventory (mechanical) ---");
        System.out.printf("  Entity nodes: %d%n", inventoryResult.nodes());
        System.out.printf("  Relationship edges: %d%n", inventoryResult.edges());
        System.out.println();
        if (bioml1Result != null) {
            System.out.println("--- BioML: darwin-beagle-sa.bioml ---");
            System.out.printf("  Nodes: %d, Edges: %d, Memories: %d%n",
                    bioml1Result.nodes(), bioml1Result.edges(), bioml1Result.memories());
        }
        if (bioml2Result != null) {
            System.out.println("--- BioML: darwin-cognitive.bioml ---");
            System.out.printf("  Nodes: %d, Edges: %d, Memories: %d%n",
                    bioml2Result.nodes(), bioml2Result.edges(), bioml2Result.memories());
        }
        System.out.println();
        System.out.println("--- Combined Totals ---");
        System.out.printf("  Nodes: %d, Edges: %d, Memories: %d%n",
                totalNodes, totalEdges, totalMemories);

        // Per-subgraph breakdown
        System.out.println();
        System.out.println("--- Subgraph Breakdown ---");
        for (var sg : mindMap.listSubgraphs(TENANT)) {
            int count = mindMap.search(MindMapQuery.of(TENANT, 100_000)
                    .withSubgraphId(sg.id())).size();
            if (count > 0) {
                System.out.printf("  %-20s %d nodes%n", sg.type(), count);
            }
        }

        // Compare against Python baseline
        Path baselinePath = projectRoot.resolve("biographies/darwin/quality-baseline.json");
        if (Files.exists(baselinePath)) {
            var baseline = MAPPER.readTree(Files.readString(baselinePath));
            var pre = baseline.get("pre_gestation");
            System.out.println();
            System.out.println("--- vs Python Engram (pre-gestation) ---");
            System.out.printf("  Nodes:    %d vs %d (%.0f%%)%n", totalNodes,
                    pre.get("nodes").asInt(),
                    100.0 * totalNodes / pre.get("nodes").asInt());
            System.out.printf("  Edges:    %d vs %d (%.0f%%)%n", totalEdges,
                    pre.get("edges").asInt(),
                    100.0 * totalEdges / pre.get("edges").asInt());
            System.out.printf("  Memories: %d vs %d (%.0f%%)%n", totalMemories,
                    pre.get("memories").asInt(),
                    100.0 * totalMemories / pre.get("memories").asInt());
        }
        System.out.println();
        System.out.println("=========================================");
    }

    @Test
    void inventoryProducesMoreEntitiesThanPythonEngram() {
        assertThat(inventoryResult.nodes())
                .as("inventory entity nodes exceed Python engram's 208")
                .isGreaterThan(300);
    }

    @Test
    void inventoryProducesRichRelationships() {
        assertThat(inventoryResult.edges())
                .as("inventory relationship edges")
                .isGreaterThan(300);
    }

    @Test
    void biomlProducesMemories() {
        assertThat(totalMemories)
                .as("BioML cognitive content produces memories")
                .isGreaterThan(50);
    }

    @Test
    void combinedNodeCountExceedsPythonBaseline() {
        assertThat(totalNodes)
                .as("combined nodes from inventory + BioML")
                .isGreaterThan(300);
    }

    @Test
    void engramWrittenSuccessfully() throws IOException {
        Path projectRoot = Path.of("").toAbsolutePath().getParent();
        Path engramPath = projectRoot.resolve("biographies/darwin/engram-java-pipeline.json");
        assertThat(engramPath).exists();
        String content = Files.readString(engramPath);
        assertThat(content).contains("\"format\"");
        assertThat(content).contains("\"nodes\"");
        assertThat(content).contains("\"edges\"");
        assertThat(content).contains("\"memories\"");
        assertThat(content).contains("\"personality_profile\"");
    }

    @Test
    void subgraphDiversityMaintained() {
        var subgraphs = mindMap.listSubgraphs(TENANT);
        var types = subgraphs.stream().map(s -> s.type()).collect(java.util.stream.Collectors.toSet());
        assertThat(types).as("subgraph types include key entity types")
                .containsAll(Set.of(SubgraphTypes.PERSON, SubgraphTypes.PLACE,
                        SubgraphTypes.CONCEPT, SubgraphTypes.ORGANISATION));
    }
}
