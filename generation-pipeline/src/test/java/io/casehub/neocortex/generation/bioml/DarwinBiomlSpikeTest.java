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

import static org.junit.jupiter.api.Assertions.*;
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

        String inventory = Files.readString(
                Path.of("biographies/darwin/inventory-entity-focused.json"));

        var generator = new BiomlGenerator(provider);
        String bioml = generator.generateBioml(inventory,
                "Beagle South America (1832-1835)");
        assumeTrue(bioml != null && !bioml.isBlank(), "LLM returned empty");

        Path biomlPath = Path.of("biographies/darwin/darwin-beagle-sa.bioml");
        Files.createDirectories(biomlPath.getParent());
        Files.writeString(biomlPath, bioml);

        BiomlDocument doc = BiomlParser.parse(bioml);
        assertNotNull(doc.header(), "BioML document should have a header");

        var mindMap = new InMemoryMindMapStore();
        var memory = new InMemoryMemoryStore(PRINCIPAL);
        var result = BiomlCompiler.compile(doc, mindMap, memory, TENANT);

        System.out.println("\n=== BioML Spike Results ===");
        System.out.printf("Entities (BioML): %d%n", doc.entities().size());
        System.out.printf("Periods (top-level): %d%n", doc.periods().size());
        System.out.printf("Nodes compiled: %d%n", result.nodes());
        System.out.printf("Edges compiled: %d%n", result.edges());
        System.out.printf("Memories compiled: %d%n", result.memories());

        Path baselinePath = Path.of("biographies/darwin/quality-baseline.json");
        if (Files.exists(baselinePath)) {
            var baseline = new ObjectMapper().readTree(
                    Files.readString(baselinePath));
            int baselineNodes = baseline.has("totalNodes")
                    ? baseline.get("totalNodes").asInt() : 0;
            System.out.printf("Baseline nodes: %d%n", baselineNodes);
            System.out.printf("Coverage ratio: %.1f%%%n",
                    100.0 * result.nodes() / Math.max(1, baselineNodes));
        }

        assertTrue(result.nodes() > 10,
                "Should compile at least 10 entity nodes, got " + result.nodes());
        assertTrue(result.edges() > 5,
                "Should compile at least 5 relationship edges, got " + result.edges());
        assertTrue(result.memories() > 0,
                "Should compile at least 1 experience memory, got " + result.memories());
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
