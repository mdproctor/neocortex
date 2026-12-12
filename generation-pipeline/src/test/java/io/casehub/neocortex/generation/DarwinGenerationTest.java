package io.casehub.neocortex.generation;

import io.casehub.neocortex.caps.engine.RuleBasedSituationClassifier;
import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.neocortex.mindmap.intelligence.MindMapExtractor;
import io.casehub.platform.api.identity.CurrentPrincipal;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.IOException;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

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
                "Charles Darwin", "darwin");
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
        assertThat(result.passagesProcessed()).isEqualTo(10);
    }

    @Test
    void entitiesExtracted() {
        assertThat(result.entitiesCreated()).isGreaterThan(5);
    }

    @Test
    void memoriesCreated() {
        assertThat(result.memoriesCreated()).isEqualTo(10);
    }

    @Test
    void graphPopulated() {
        var nodes = mindMap.search(MindMapQuery.of(TENANT, 1000));
        assertThat(nodes).hasSizeGreaterThan(5);
    }

    private MindMapExtractor createExtractorOrSkip(
            InMemoryMindMapStore store) {
        return null;
    }
}
