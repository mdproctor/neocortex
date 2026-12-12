package io.casehub.neocortex.generation;

import io.casehub.neocortex.caps.engine.RuleBasedSituationClassifier;
import io.casehub.neocortex.cognition.progress.PipelineProgress;
import io.casehub.neocortex.cognition.progress.ProgressScope;
import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.neocortex.mindmap.intelligence.MindMapExtractor;
import io.casehub.platform.api.identity.CurrentPrincipal;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class GenerationPipelineTest {

    private static final String           TENANT    = "tenant-1";
    private static final CurrentPrincipal PRINCIPAL = new CurrentPrincipal() {
        @Override
        public String actorId()             {return "test-actor";}

        @Override
        public Set<String> groups()         {return Set.of();}

        @Override
        public String tenancyId()           {return TENANT;}

        @Override
        public boolean isCrossTenantAdmin() {return true;}
    };

    private InMemoryMindMapStore mindMap;
    private InMemoryMemoryStore  memory;
    private GenerationPipeline   pipeline;

    @SuppressWarnings("unchecked")
    private static <T> Instance<T> unsatisfied() {
        return new Instance<>() {
            @Override
            public T get()                                                                                                          {return null;}

            @Override
            public boolean isUnsatisfied()                                                                                          {return true;}

            @Override
            public boolean isResolvable()                                                                                           {return false;}

            @Override
            public boolean isAmbiguous()                                                                                            {return false;}

            @Override
            public void destroy(T i)                                                                                                {}

            @Override
            public Handle<T> getHandle()                                                                                            {return null;}

            @Override
            public Iterable<Handle<T>> handles()                                                                                    {return null;}

            @Override
            public Instance<T> select(java.lang.annotation.Annotation... q)                                                         {return this;}

            @Override
            public <U extends T> Instance<U> select(Class<U> s, java.lang.annotation.Annotation... q)                               {return null;}

            @Override
            public <U extends T> Instance<U> select(jakarta.enterprise.util.TypeLiteral<U> s, java.lang.annotation.Annotation... q) {return null;}

            @Override
            public java.util.Iterator<T> iterator()                                                                                 {return List.<T>of().iterator();}
        };
    }

    @BeforeEach
    void setUp() {
        mindMap = new InMemoryMindMapStore();
        memory  = new InMemoryMemoryStore(PRINCIPAL);
        var caps       = new InMemoryCapsEngine();
        var classifier = new RuleBasedSituationClassifier(caps.topology());
        var registry   = new CognitiveDefaultsRegistry();
        var extractor = new MindMapExtractor(mindMap,
                                             unsatisfied(), unsatisfied(), unsatisfied(), unsatisfied());

        var config = new GenerationConfig(TENANT, "darwin",
                                          "Charles Darwin", "darwin");
        pipeline = new GenerationPipeline(
                mindMap, memory, caps, classifier, extractor, registry, config, null);
    }

    @Test
    void generateProcessesAllPassages() {
        var passages = List.of(
                new Passage("Charles Darwin was born in Shrewsbury in 1809."),
                new Passage("Darwin studied at Cambridge University."),
                new Passage("He sailed on HMS Beagle in 1831.")
                              );

        var result = pipeline.generate(passages);

        assertThat(result.passagesProcessed()).isEqualTo(3);
    }

    @Test
    void memoriesCreatedPerPassage() {
        var passages = List.of(
                new Passage("Charles Darwin was born in 1809."),
                new Passage("He sailed on HMS Beagle.")
                              );

        var result = pipeline.generate(passages);

        assertThat(result.memoriesCreated()).isEqualTo(2);
    }

    @Test
    void subgraphsCreatedForKnownTypes() {
        pipeline.generate(List.of(new Passage("Charles Darwin lived.")));

        var subgraphs = mindMap.listSubgraphs(TENANT);
        assertThat(subgraphs).extracting("type")
                             .contains("person", "goal", "concept", "project",
                                       "organisation", "place", "activity");
    }

    @Test
    void zeroEntitiesWithoutLlm() {
        var result = pipeline.generate(List.of(
                new Passage("Charles Darwin was a naturalist.")));

        assertThat(result.entitiesCreated()).isEqualTo(0);
        assertThat(result.edgesCreated()).isEqualTo(0);
    }

    @Test
    void emptyPassageListProducesEmptyResult() {
        var result = pipeline.generate(List.of());

        assertThat(result.passagesProcessed()).isEqualTo(0);
        assertThat(result.memoriesCreated()).isEqualTo(0);
    }

    @Test
    void progressEventsFireDuringGeneration() {
        var events = new java.util.ArrayList<String>();
        PipelineProgress progress = (name, description, totalItems) -> {
            events.add("stage:" + name + ":" + totalItems);
            return new ProgressScope() {
                @Override
                public void item(int current, int succeeded, int failed, String detail) {
                    events.add("item:" + name + ":" + current);
                }

                @Override
                public ProgressScope beginSubStage(String n, String d, int t) {
                    events.add("sub:" + n);
                    return ProgressScope.NOOP;
                }

                @Override
                public void close() {
                    events.add("close:" + name);
                }
            };
        };
        var testConfig = new GenerationConfig(TENANT, "darwin", "Charles Darwin", "darwin");
        var testPipeline = new GenerationPipeline(
                mindMap, memory,
                new io.casehub.neocortex.caps.testing.InMemoryCapsEngine(),
                new io.casehub.neocortex.caps.engine.RuleBasedSituationClassifier(
                        new io.casehub.neocortex.caps.testing.InMemoryCapsEngine().topology()),
                new MindMapExtractor(mindMap, unsatisfied(), unsatisfied(), unsatisfied(), unsatisfied()),
                new io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry(),
                testConfig, progress);

        testPipeline.generate(List.of(
                new Passage("Charles Darwin was born in 1809."),
                new Passage("He sailed on HMS Beagle.")));

        assertThat(events).contains("stage:generation:2");
        assertThat(events).contains("item:generation:1", "item:generation:2");
        assertThat(events).contains("close:generation");
    }
}
