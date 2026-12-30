package io.casehub.neocortex.generation;

import dev.langchain4j.model.anthropic.AnthropicChatModel;
import dev.langchain4j.model.chat.ChatModel;
import io.casehub.neocortex.caps.engine.RuleBasedSituationClassifier;
import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.neocortex.mindmap.intelligence.MindMapExtractor;
import io.casehub.platform.api.identity.CurrentPrincipal;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.IOException;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@Tag("llm-eval")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DarwinGenerationTest {

    private static final String TENANT = "tenant-1";
    private static final CurrentPrincipal PRINCIPAL = new CurrentPrincipal() {
        @Override public String actorId() { return "test-actor"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return TENANT; }
        @Override public boolean isCrossTenantAdmin() { return true; }
    };

    private GenerationResult result;
    private InMemoryMindMapStore mindMap;

    @BeforeAll
    void generate() throws IOException {
        mindMap = new InMemoryMindMapStore();
        var memory = new InMemoryMemoryStore(PRINCIPAL);
        var caps = new InMemoryCapsEngine();
        var classifier = new RuleBasedSituationClassifier(caps.topology());
        var registry = new CognitiveDefaultsRegistry();

        MindMapExtractor extractor = createExtractorOrSkip(mindMap);
        assumeTrue(extractor != null, "AgentProvider not available — skipping generation test");

        var config = new GenerationConfig(TENANT, "darwin",
                "Charles Darwin", "darwin", 0, true, false);
        var pipeline = new GenerationPipeline(
                mindMap, memory, caps, classifier, extractor, registry, config, null);

        var passages = PassageLoader.load(
                getClass().getResourceAsStream("/darwin-passages.json"));
        result = pipeline.generate(passages);

        System.out.println("=== Generation Report ===");
        System.out.printf("Passages: %d%n", result.passagesProcessed());
        System.out.printf("Entities: %d%n", result.entitiesCreated());
        System.out.printf("Edges: %d%n", result.edgesCreated());
        System.out.printf("Memories: %d%n", result.memoriesCreated());
        System.out.println("=========================");
    }

    @Test
    void allPassagesProcessed() {
        assertThat(result.passagesProcessed()).isEqualTo(26);
    }

    @Test
    void entitiesExtracted() {
        assertThat(result.entitiesCreated()).isGreaterThan(5);
    }

    @Test
    void memoriesCreated() {
        assertThat(result.memoriesCreated()).as("multi-domain memory extraction from 26 passages").isGreaterThan(300);
    }

    @Test
    void graphPopulated() {
        var nodes = mindMap.search(MindMapQuery.of(TENANT, 1000));
        assertThat(nodes).hasSizeGreaterThan(5);
    }

    @Test
    void qualityBaselineWritten() throws Exception {
        var allNodes   = mindMap.search(MindMapQuery.of(TENANT, 10000));
        int totalNodes = allNodes.size();
        int orphans    = 0;
        for (var node : allNodes) {
            if (mindMap.neighbors(node.id(), TENANT).isEmpty()) {orphans++;}
        }
        double orphanRatio = totalNodes > 0 ? (double) orphans / totalNodes : 0;

        var nodesBySubgraph = new java.util.LinkedHashMap<String, Integer>();
        for (var sg : mindMap.listSubgraphs(TENANT)) {
            int count = mindMap.nodesIn(sg.id(), TENANT).size();
            if (count > 0) nodesBySubgraph.put(sg.type(), count);
        }

        var snapshot = new QualitySnapshot(
                totalNodes,
                result.edgesCreated(),
                result.memoriesCreated(),
                orphanRatio,
                0.0,
                0,
                0,
                nodesBySubgraph,
                java.util.Map.of());
        var baseline = new GenerationBaseline("darwin", io.casehub.neocortex.mindmap.intelligence.MindMapExtractor.PROMPT_VERSION,
                                              "generation", java.time.Instant.now(), result.passagesProcessed(), snapshot, snapshot);

        java.nio.file.Path latestPath = java.nio.file.Path.of("biographies/darwin/generation-latest.json");
        if (java.nio.file.Files.exists(latestPath.getParent())) {
            BaselineIO.write(baseline, latestPath);
        }

        System.out.println("=== Quality Snapshot ===");
        System.out.printf("Prompt version: %s%n", baseline.promptVersion());
        System.out.printf("Nodes: %d, Edges: %d, Memories: %d%n", snapshot.nodes(), snapshot.edges(), snapshot.memories());
        System.out.printf("Orphan ratio: %.3f (%d/%d)%n", snapshot.orphanRatio(), orphans, totalNodes);
        System.out.println("========================");
    }


    private static ChatModel createChatModel() {
        String apiKey = System.getenv("ANTHROPIC_API_KEY");
        if (apiKey != null && !apiKey.isBlank()) {
            return AnthropicChatModel.builder()
                                     .apiKey(apiKey)
                                     .modelName("claude-sonnet-4-20250514")
                                     .maxTokens(8192)
                                     .cacheSystemMessages(true)
                                     .cacheTools(true)
                                     .build();
        }
        String gcpProject  = System.getenv().getOrDefault("GCP_PROJECT", "itpc-gcp-cp-pe-eng-claude");
        String gcpLocation = System.getenv().getOrDefault("GCP_LOCATION", "us-east5");
        String gcpModel    = System.getenv().getOrDefault("GCP_MODEL", "claude-sonnet-4@20250514");
        try {
            return dev.langchain4j.model.vertexai.anthropic.VertexAiAnthropicChatModel.builder()
                                                                                      .project(gcpProject)
                                                                                      .location(gcpLocation)
                                                                                      .modelName(gcpModel)
                                                                                      .maxTokens(8192)
                                                                                      .build();
        } catch (Exception e) {
            System.err.println("No ANTHROPIC_API_KEY and Vertex AI unavailable: " + e.getMessage());
            return null;
        }
    }

    private MindMapExtractor createExtractorOrSkip(
            InMemoryMindMapStore store) {
        ChatModel chatModel = createChatModel();
        if (chatModel == null) {return null;}

        Instance<ChatModel> chatModelInstance = satisfiedInstance(chatModel);
        return new MindMapExtractor(store, chatModelInstance,
                                    unsatisfiedInstance(), unsatisfiedInstance(), unsatisfiedInstance());
    }

    @SuppressWarnings("unchecked")
    private static <T> Instance<T> satisfiedInstance(T value) {
        return new Instance<>() {
            @Override public T get() { return value; }
            @Override public boolean isUnsatisfied() { return false; }
            @Override public boolean isResolvable() { return true; }
            @Override public boolean isAmbiguous() { return false; }
            @Override public Instance<T> select(java.lang.annotation.Annotation... q) { return this; }
            @Override public <U extends T> Instance<U> select(Class<U> s, java.lang.annotation.Annotation... q) { throw new UnsupportedOperationException(); }
            @Override public <U extends T> Instance<U> select(jakarta.enterprise.util.TypeLiteral<U> s, java.lang.annotation.Annotation... q) { throw new UnsupportedOperationException(); }
            @Override public void destroy(T i) {}
            @Override public Handle<T> getHandle() { throw new UnsupportedOperationException(); }
            @Override public Iterable<Handle<T>> handles() { throw new UnsupportedOperationException(); }
            @Override public java.util.Iterator<T> iterator() { return java.util.List.of(value).iterator(); }
        };
    }

    @SuppressWarnings("unchecked")
    private static <T> Instance<T> unsatisfiedInstance() {
        return new Instance<>() {
            @Override public T get() { throw new IllegalStateException("unsatisfied"); }
            @Override public boolean isUnsatisfied() { return true; }
            @Override public boolean isResolvable() { return false; }
            @Override public boolean isAmbiguous() { return false; }
            @Override public Instance<T> select(java.lang.annotation.Annotation... q) { return this; }
            @Override public <U extends T> Instance<U> select(Class<U> s, java.lang.annotation.Annotation... q) { throw new UnsupportedOperationException(); }
            @Override public <U extends T> Instance<U> select(jakarta.enterprise.util.TypeLiteral<U> s, java.lang.annotation.Annotation... q) { throw new UnsupportedOperationException(); }
            @Override public void destroy(T i) {}
            @Override public Handle<T> getHandle() { throw new UnsupportedOperationException(); }
            @Override public Iterable<Handle<T>> handles() { throw new UnsupportedOperationException(); }
            @Override public java.util.Iterator<T> iterator() { return java.util.Collections.emptyIterator(); }
        };
    }
}
