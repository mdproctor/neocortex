package io.casehub.neocortex.generation.bioml;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.platform.agent.AgentEvent;
import io.casehub.platform.agent.AgentProvider;
import io.casehub.platform.agent.AgentSession;
import io.casehub.platform.agent.AgentSessionConfig;
import io.casehub.platform.agent.AgentSessionInit;
import io.casehub.platform.agent.claude.ClaudeAgentClient;
import io.casehub.platform.agent.claude.ClaudeAgentProperties;
import io.casehub.platform.agent.claude.ClaudeAgentProvider;
import io.casehub.platform.api.identity.CurrentPrincipal;
import io.smallrye.mutiny.Multi;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Tag("llm-eval")
class DarwinBiomlSpikeTest {

    private static final String TENANT = "darwin-spike";
    private static final CurrentPrincipal PRINCIPAL = new CurrentPrincipal() {
        @Override public String actorId() { return "spike"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return TENANT; }
        @Override public boolean isCrossTenantAdmin() { return false; }
    };

    @Test
    void generateAndCompileBioml() throws Exception {
        AgentProvider provider = createProviderOrSkip();
        assumeTrue(provider != null, "No Vertex credentials");

        Path projectRoot = Path.of("").toAbsolutePath().getParent();
        String inventory = Files.readString(
                projectRoot.resolve("biographies/darwin/inventory-entity-focused.json"));

        // Phase 1: Mechanical entity compilation from inventory
        var mindMap         = new InMemoryMindMapStore();
        var memory          = new InMemoryMemoryStore(PRINCIPAL);
        var inventoryResult = InventoryCompiler.compile(inventory, mindMap, TENANT);

        System.out.println("\n=== Phase 1: Inventory Compilation (mechanical) ===");
        System.out.printf("Entity nodes: %d%n", inventoryResult.nodes());
        System.out.printf("Relationship edges: %d%n", inventoryResult.edges());

        // Phase 2: LLM generates cognitive content for a specific period
        var generator = new BiomlGenerator(provider);
        String bioml = generator.generateBioml(inventory,
                                               "Beagle South America (1832-1835)");
        assumeTrue(bioml != null && !bioml.isBlank(), "LLM returned empty");

        Path biomlPath = projectRoot.resolve("biographies/darwin/darwin-cognitive.bioml");
        Files.createDirectories(biomlPath.getParent());
        Files.writeString(biomlPath, bioml);

        // Phase 3: Compile BioML cognitive content into the same stores
        BiomlDocument doc = BiomlParser.parse(bioml);
        assertNotNull(doc.header(), "BioML document should have a header");

        var biomlResult = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        int totalNodes = inventoryResult.nodes() + biomlResult.nodes();
        int totalEdges = inventoryResult.edges() + biomlResult.edges();

        System.out.println("\n=== Phase 2: LLM Cognitive Content (Beagle SA) ===");
        System.out.printf("Periods: %d%n", doc.periods().size());
        System.out.printf("Cognitive entries: %d%n", doc.cognitiveEntries().size());
        System.out.printf("BioML entities (should be ~0): %d%n", doc.entities().size());
        System.out.printf("BioML nodes: %d%n", biomlResult.nodes());
        System.out.printf("BioML edges: %d%n", biomlResult.edges());
        System.out.printf("BioML memories: %d%n", biomlResult.memories());

        System.out.println("\n=== Combined Totals ===");
        System.out.printf("Total nodes: %d%n", totalNodes);
        System.out.printf("Total edges: %d%n", totalEdges);
        System.out.printf("Total memories: %d%n", biomlResult.memories());

        // Compare against prose-extracted baseline
        Path baselinePath = projectRoot.resolve("biographies/darwin/quality-baseline.json");
        if (Files.exists(baselinePath)) {
            var baseline = new ObjectMapper().readTree(
                    Files.readString(baselinePath));
            var pre    = baseline.get("pre_gestation");
            int bNodes = pre.get("nodes").asInt();
            int bEdges = pre.get("edges").asInt();
            int bMems  = pre.get("memories").asInt();

            System.out.println("\n=== vs Prose Baseline (pre-gestation, full life) ===");
            System.out.printf("Nodes:    %d / %d (%.0f%%)%n", totalNodes, bNodes,
                              100.0 * totalNodes / Math.max(1, bNodes));
            System.out.printf("Edges:    %d / %d (%.0f%%)%n", totalEdges, bEdges,
                              100.0 * totalEdges / Math.max(1, bEdges));
            System.out.printf("Memories: %d / %d (%.0f%%) — single period only%n",
                              biomlResult.memories(), bMems,
                              100.0 * biomlResult.memories() / Math.max(1, bMems));
        }

        // Assertions — inventory gives base, LLM adds cognitive richness
        assertTrue(inventoryResult.nodes() > 300,
                   "Inventory should give 300+ nodes, got " + inventoryResult.nodes());
        assertTrue(inventoryResult.edges() > 300,
                   "Inventory should give 300+ edges, got " + inventoryResult.edges());
        assertTrue(biomlResult.memories() > 20,
                   "LLM should produce 20+ memories for one period, got " + biomlResult.memories());
    }

    @Test
    void parseAndCompileExistingBioml() throws Exception {
        Path projectRoot = Path.of("").toAbsolutePath().getParent();
        Path biomlPath   = projectRoot.resolve("biographies/darwin/darwin-cognitive.bioml");
        assumeTrue(Files.exists(biomlPath), "No existing BioML file");

        String inventory = Files.readString(
                projectRoot.resolve("biographies/darwin/inventory-entity-focused.json"));

        var mindMap         = new InMemoryMindMapStore();
        var memory          = new InMemoryMemoryStore(PRINCIPAL);
        var inventoryResult = InventoryCompiler.compile(inventory, mindMap, TENANT);

        String        bioml = Files.readString(biomlPath);
        BiomlDocument doc   = BiomlParser.parse(bioml);
        assertNotNull(doc.header());

        var biomlResult = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        int totalNodes = inventoryResult.nodes() + biomlResult.nodes();
        int totalEdges = inventoryResult.edges() + biomlResult.edges();

        System.out.println("\n=== Parse Existing BioML ===");
        System.out.printf("Inventory: %d nodes, %d edges%n",
                          inventoryResult.nodes(), inventoryResult.edges());
        System.out.printf("BioML entities: %d%n", doc.entities().size());
        System.out.printf("BioML periods: %d%n", doc.periods().size());
        System.out.printf("BioML cognitive: %d%n", doc.cognitiveEntries().size());
        System.out.printf("BioML nodes: %d, edges: %d, memories: %d%n",
                          biomlResult.nodes(), biomlResult.edges(), biomlResult.memories());
        System.out.printf("Combined: %d nodes, %d edges, %d memories%n",
                          totalNodes, totalEdges, biomlResult.memories());

        Path baselinePath = projectRoot.resolve("biographies/darwin/quality-baseline.json");
        if (Files.exists(baselinePath)) {
            var baseline = new ObjectMapper().readTree(Files.readString(baselinePath));
            var pre      = baseline.get("pre_gestation");
            System.out.printf("\n=== vs Prose Baseline (pre-gestation) ===%n");
            System.out.printf("Nodes:    %d / %d (%.0f%%)%n", totalNodes,
                              pre.get("nodes").asInt(),
                              100.0 * totalNodes / pre.get("nodes").asInt());
            System.out.printf("Edges:    %d / %d (%.0f%%)%n", totalEdges,
                              pre.get("edges").asInt(),
                              100.0 * totalEdges / pre.get("edges").asInt());
            System.out.printf("Memories: %d / %d (%.0f%%)%n",
                              biomlResult.memories(), pre.get("memories").asInt(),
                              100.0 * biomlResult.memories() / pre.get("memories").asInt());
        }

        assertTrue(totalNodes > 300, "300+ nodes expected, got " + totalNodes);
        assertTrue(biomlResult.memories() > 5, "5+ memories expected, got " + biomlResult.memories());
    }


    private AgentProvider createProviderOrSkip() {
        String projectId = System.getenv("ANTHROPIC_VERTEX_PROJECT_ID");
        if (projectId == null || projectId.isBlank()) return null;

        var props = new ClaudeAgentProperties() {
            @Override public Optional<String> binaryPath() { return Optional.empty(); }
            @Override public Duration defaultTimeout() { return Duration.ofMinutes(10); }
            @Override public int maxConcurrentSessions() { return 1; }
        };
        var env = Map.of(
                "CLAUDE_CODE_USE_VERTEX", "1",
                "ANTHROPIC_VERTEX_PROJECT_ID", projectId,
                "ANTHROPIC_VERTEX_REGION",
                    System.getenv().getOrDefault("ANTHROPIC_VERTEX_REGION", "us-east5"));
        var client = new ClaudeAgentClient(props, env);
        var backend = new ClaudeAgentProvider(client);
        return new AgentProvider() {
            @Override public Multi<AgentEvent> invoke(AgentSessionConfig config) {
                return backend.invoke(config);
            }
            @Override public AgentSession openSession(AgentSessionInit init) {
                return backend.openSession(init);
            }
        };
    }
}
