package io.casehub.neocortex.generation;

import io.casehub.neocortex.caps.engine.RuleBasedSituationClassifier;
import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.neocortex.mindmap.intelligence.MindMapExtractor;
import io.casehub.platform.api.identity.CurrentPrincipal;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GenerationPipelineScoringTest {

    private static final String TENANT = "test-tenant";
    private static final CurrentPrincipal PRINCIPAL = new CurrentPrincipal() {
        @Override public String actorId() { return "actor"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return TENANT; }
        @Override public boolean isCrossTenantAdmin() { return true; }
    };

    @SuppressWarnings("unchecked")
    private static <T> Instance<T> unsatisfied() {
        return new Instance<>() {
            @Override public T get() { return null; }
            @Override public boolean isUnsatisfied() { return true; }
            @Override public boolean isResolvable() { return false; }
            @Override public boolean isAmbiguous() { return false; }
            @Override public void destroy(T i) {}
            @Override public Handle<T> getHandle() { return null; }
            @Override public Iterable<Handle<T>> handles() { return null; }
            @Override public Instance<T> select(java.lang.annotation.Annotation... q) { return this; }
            @Override public <U extends T> Instance<U> select(Class<U> s, java.lang.annotation.Annotation... q) { return null; }
            @Override public <U extends T> Instance<U> select(jakarta.enterprise.util.TypeLiteral<U> s, java.lang.annotation.Annotation... q) { return null; }
            @Override public java.util.Iterator<T> iterator() { return List.<T>of().iterator(); }
        };
    }

    @Test
    void gestationProducesConnectomeReport() {
        var mindMap = new InMemoryMindMapStore();
        var memory = new InMemoryMemoryStore(PRINCIPAL);
        var caps = new InMemoryCapsEngine();
        var classifier = new RuleBasedSituationClassifier(caps.topology());
        var extractor = new MindMapExtractor(mindMap,
                unsatisfied(), unsatisfied(), unsatisfied(), unsatisfied());
        var config = new GenerationConfig(TENANT, "agent", "Darwin", "darwin", 1, false, true);
        var pipeline = new GenerationPipeline(
                mindMap, memory, caps, classifier, extractor,
                new CognitiveDefaultsRegistry(), config, null);

        var result = pipeline.generate(List.of());
        assertNotNull(result.connectomeReport());
        assertEquals(15, result.connectomeReport().dimensions().size());
        assertEquals("Darwin", result.connectomeReport().subject());
    }

    @Test
    void gestationDisabledReturnsNullReport() {
        var mindMap = new InMemoryMindMapStore();
        var memory = new InMemoryMemoryStore(PRINCIPAL);
        var caps = new InMemoryCapsEngine();
        var classifier = new RuleBasedSituationClassifier(caps.topology());
        var extractor = new MindMapExtractor(mindMap,
                unsatisfied(), unsatisfied(), unsatisfied(), unsatisfied());
        var config = new GenerationConfig(TENANT, "agent", "Darwin", "darwin", 1, false, false);
        var pipeline = new GenerationPipeline(
                mindMap, memory, caps, classifier, extractor,
                new CognitiveDefaultsRegistry(), config, null);

        var result = pipeline.generate(List.of());
        assertNull(result.connectomeReport());
    }
}
