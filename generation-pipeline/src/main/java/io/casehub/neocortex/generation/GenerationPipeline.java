package io.casehub.neocortex.generation;

import io.casehub.neocortex.caps.CapsEngine;
import io.casehub.neocortex.caps.SituationClassifier;
import io.casehub.neocortex.cognition.progress.PipelineProgress;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.MemoryInput;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.intelligence.MindMapExtractor;
import io.casehub.neocortex.mindmap.intelligence.MindMapNameTrieProvider;
import io.casehub.neocortex.mindmap.intelligence.consolidation.BehavioralSynthesisPhase;
import io.casehub.neocortex.mindmap.intelligence.consolidation.ConsolidationPhase;
import io.casehub.neocortex.mindmap.intelligence.consolidation.InceptionConsolidationFactory;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;

public class GenerationPipeline {

    private static final Logger LOG = Logger.getLogger(
            GenerationPipeline.class.getName());

    private final MindMapStore mindMap;
    private final CaseMemoryStore memory;
    private final CapsEngine caps;
    private final SituationClassifier classifier;
    private final MindMapExtractor extractor;
    private final CognitiveDefaultsRegistry registry;
    private final GenerationConfig config;
    private final PipelineProgress progress;


    public GenerationPipeline(
            MindMapStore mindMap,
            CaseMemoryStore memory,
            CapsEngine caps,
            SituationClassifier classifier,
            MindMapExtractor extractor,
            CognitiveDefaultsRegistry registry,
            GenerationConfig config,
            PipelineProgress progress) {
        this.mindMap    = mindMap;
        this.memory     = memory;
        this.caps       = caps;
        this.classifier = classifier;
        this.extractor  = extractor;
        this.registry   = registry;
        this.config     = config;
        this.progress   = progress != null ? progress : PipelineProgress.NOOP;
    }

    public GenerationResult generate(List<Passage> passages) {
        String tenantId = config.tenantId();

        createSubgraphs(tenantId);

        var trieProvider = new MindMapNameTrieProvider(
                mindMap, Duration.ZERO, Clock.systemUTC());
        var window   = new ArrayDeque<Set<String>>();
        int entities = 0;
        int edges    = 0;
        int memories = 0;

        try (var gen = progress.beginStage("generation", "Processing passages", passages.size())) {
            for (int i = 0; i < passages.size(); i++) {
                Passage passage = passages.get(i);

                trieProvider.invalidate(tenantId);
                var trie = trieProvider.trieForTenant(tenantId);
                var annotated = PassageEntityAnnotator.annotate(
                        passage, trie, mindMap, tenantId, window);

                var parsed = extractor.parse(annotated, tenantId);
                if (parsed != null) {
                    var result = extractor.apply(parsed, tenantId);
                    entities += result.entities().size();
                    edges += result.relationships().size();
                }

                var memoryInput = MemoryInput.of(
                        new Subject("person", config.subjectSlug()),
                        new MemoryDomain("experience"),
                        tenantId,
                        passage.text());
                memory.store(memoryInput);
                memories++;
                gen.item(i + 1, i + 1, 0,
                         passage.text().substring(0, Math.min(60, passage.text().length())));
            }
        }

        boolean personalityDerived = derivePersonality(tenantId);

        int merges = 0;
        if (config.gestationEnabled()) {
            merges = runGestation(tenantId);
        }

        return new GenerationResult(
                passages.size(), entities, edges, memories,
                merges, personalityDerived);
    }

    private void createSubgraphs(String tenantId) {
        for (String type : List.of(
                SubgraphTypes.PERSON, SubgraphTypes.GOAL,
                SubgraphTypes.CONCEPT, SubgraphTypes.PROJECT,
                SubgraphTypes.ORGANISATION, SubgraphTypes.PLACE,
                SubgraphTypes.ACTIVITY)) {
            try {
                mindMap.createSubgraph(new SubgraphInput(type, type, null), tenantId);
            } catch (Exception e) {
                // subgraph may already exist
            }
        }
    }

    private boolean derivePersonality(String tenantId) {
        var defaults = registry.forAgent(config.agentId());
        if (defaults.isPresent() && defaults.get().descriptor() != null) {
            var axes = defaults.get().descriptor().disposition();
            if (axes != null) {
                caps.initializeAgent(tenantId, config.agentId(), axes);
                return true;
            }
        }
        return false;
    }

    private int runGestation(String tenantId) {
        var retokenise      = InceptionConsolidationFactory.retokenisation(memory, mindMap);
        var accessFrequency = InceptionConsolidationFactory.accessFrequency(mindMap);
        var surfacing       = InceptionConsolidationFactory.surfacingAggregation(mindMap, memory);
        var experience      = InceptionConsolidationFactory.experienceConsolidation(memory, mindMap);
        var subThought      = InceptionConsolidationFactory.subThoughtConsolidation(memory, mindMap);
        var behavioural     = new BehavioralSynthesisPhase(mindMap, caps, classifier, 50);
        var merge           = InceptionConsolidationFactory.mergeDetection(mindMap);
        var recurring       = InceptionConsolidationFactory.recurringThought(memory, mindMap);
        var schema          = InceptionConsolidationFactory.schemaDiscovery(mindMap);
        var contradiction   = InceptionConsolidationFactory.contradictionResolution(mindMap);
        var enrichment      = InceptionConsolidationFactory.knowledgeEnrichment(mindMap, extractor);
        var calibration     = InceptionConsolidationFactory.confidenceCalibration(mindMap, memory);
        var inspection      = InceptionConsolidationFactory.qualityInspection(mindMap, memory);
        var goalResolution  = InceptionConsolidationFactory.goalResolution(mindMap);
        var goalAffect      = InceptionConsolidationFactory.goalAffect(mindMap);
        var goalPriority    = InceptionConsolidationFactory.goalPrioritization(mindMap);

        List<ConsolidationPhase> phases = List.of(
                accessFrequency, surfacing, retokenise,
                experience, subThought, behavioural,
                merge, recurring, schema, contradiction, enrichment, calibration, inspection,
                goalResolution, goalAffect, goalPriority);

        for (int pass = 0; pass < config.consolidationPasses(); pass++) {
            try (var gestation = progress.beginStage("gestation",
                                                     "Consolidation pass " + (pass + 1) + "/" + config.consolidationPasses(),
                                                     phases.size())) {
                for (int pi = 0; pi < phases.size(); pi++) {
                    var phase = phases.get(pi);
                    try (var phaseScope = gestation.beginSubStage(phase.name(), phase.name(), 0)) {
                        phase.setProgressScope(phaseScope);
                        phase.beginTick();
                        phase.run(tenantId, List.of());
                    }
                    gestation.item(pi + 1, pi + 1, 0, phase.name());
                }
            }
        }

        return 0;
    }
}
