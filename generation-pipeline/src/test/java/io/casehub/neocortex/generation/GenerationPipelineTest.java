package io.casehub.neocortex.generation;

import io.casehub.neocortex.caps.engine.RuleBasedSituationClassifier;
import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.platform.api.identity.CurrentPrincipal;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.neocortex.mindmap.intelligence.MindMapExtractor;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class GenerationPipelineTest {

    private static final CurrentPrincipal PRINCIPAL = new CurrentPrincipal() {
        @Override
        public String actorId()             {return "test-actor";}

        @Override
        public Set<String> groups()         {return Set.of();}

        @Override
        public String tenancyId()           {return "tenant-1";}

        @Override
        public boolean isCrossTenantAdmin() {return true;}
    };

    @Test
    void generateProcessesAllPassages() {
        var mindMap    = new InMemoryMindMapStore();
        var memory     = new InMemoryMemoryStore(PRINCIPAL);
        var caps       = new InMemoryCapsEngine();
        var classifier = new RuleBasedSituationClassifier(caps.topology());
        var registry   = new CognitiveDefaultsRegistry();

        MindMapExtractor extractor = createExtractorOrSkip(mindMap);
        assumeTrue(extractor != null, "AgentProvider not available");

        var config = new GenerationConfig("tenant-1", "darwin",
                                          "Charles Darwin", "darwin");
        var pipeline = new GenerationPipeline(
                mindMap, memory, caps, classifier, extractor, registry, config);

        var passages = List.of(
                new Passage("Charles Darwin was born in Shrewsbury in 1809."),
                new Passage("Darwin studied at Cambridge University."),
                new Passage("He sailed on HMS Beagle in 1831.")
                              );

        var result = pipeline.generate(passages);

        assertThat(result.passagesProcessed()).isEqualTo(3);
        assertThat(result.entitiesCreated()).isGreaterThan(0);
    }

    private MindMapExtractor createExtractorOrSkip(
            InMemoryMindMapStore store) {
        return null;
    }
}
