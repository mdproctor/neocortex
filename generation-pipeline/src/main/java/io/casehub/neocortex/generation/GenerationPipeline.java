package io.casehub.neocortex.generation;

import io.casehub.neocortex.caps.CapsEngine;
import io.casehub.neocortex.caps.SituationClassifier;
import io.casehub.neocortex.cognition.progress.PipelineProgress;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.generation.bioml.BiomlCompiler;
import io.casehub.neocortex.generation.bioml.BiomlParser;
import io.casehub.neocortex.generation.orchestrator.OrchestratedBiomlGenerator;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.MemoryInput;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.intelligence.MindMapExtractor;
import io.casehub.neocortex.mindmap.intelligence.MindMapNameTrieProvider;
import io.casehub.neocortex.mindmap.intelligence.scoring.ConnectomeReport;
import io.casehub.neocortex.mindmap.intelligence.scoring.ConnectomeScorer;
import io.casehub.neocortex.mindmap.intelligence.scoring.ScoringContext;
import io.casehub.neocortex.mindmap.intelligence.consolidation.ConsolidationPhase;
import io.casehub.neocortex.mindmap.intelligence.consolidation.InceptionConsolidationFactory;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Performs the <b>Extraction</b> stage of the five-stage pipeline
 * (Inventory → Authoring → Extraction → Gestation → Assembly):
 * LLM produces structured data (entities, edges, memories) from authored passages.
 *
 * <p>The class name predates the agreed terminology. "Generation" must not be used
 * as a stage name — it is ambiguous between Authoring and Extraction. See #1460.
 */
public class GenerationPipeline {

    private static final Logger LOG = Logger.getLogger(
            GenerationPipeline.class.getName());

    private final OrchestratedBiomlGenerator orchestrator;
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
        this(null, mindMap, memory, caps, classifier, extractor, registry, config, progress);
    }

    public GenerationPipeline(
            OrchestratedBiomlGenerator orchestrator,
            MindMapStore mindMap,
            CaseMemoryStore memory,
            CapsEngine caps,
            SituationClassifier classifier,
            MindMapExtractor extractor,
            CognitiveDefaultsRegistry registry,
            GenerationConfig config,
            PipelineProgress progress) {
        this.orchestrator = orchestrator;
        this.mindMap      = mindMap;
        this.memory       = memory;
        this.caps         = caps;
        this.classifier   = classifier;
        this.extractor    = extractor;
        this.registry     = registry;
        this.config       = config;
        this.progress     = progress != null ? progress : PipelineProgress.NOOP;
    }


    public GenerationResult generate(List<Passage> passages) {
        String tenantId = config.tenantId();

        createSubgraphs(tenantId);

        var trieProvider = new MindMapNameTrieProvider(
                mindMap, Duration.ZERO, Clock.systemUTC());
        var window            = new ArrayDeque<Set<String>>();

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

                var structure = extractor.parseStructure(annotated, tenantId);
                if (structure != null) {
                    var result = extractor.apply(structure, tenantId);
                    entities += result.entities().size();
                    edges += result.relationships().size();

                    List<String> entityNames = structure.entities().stream()
                                                        .map(io.casehub.neocortex.mindmap.intelligence.ParsedEntity::name)
                                                        .toList();

                    var edgeResult = extractor.parseEdges(passage.text(), entityNames, tenantId);
                    if (edgeResult != null) {
                        var applied = extractor.apply(edgeResult, tenantId);
                        edges += applied.relationships().size();
                    }

                    var enrichment = extractor.parseEnrichment(passage.text(), entityNames, tenantId);
                    if (enrichment != null) {
                        applyEnrichment(enrichment, tenantId);
                    }
                }

                List<String> allEntityNames = mindMap.search(
                        io.casehub.neocortex.mindmap.MindMapQuery.of(tenantId, 10000)).stream()
                        .map(io.casehub.neocortex.mindmap.MindMapNode::name)
                        .toList();
                var memResult = extractor.parseMemories(
                        passage.text(), allEntityNames, config.subjectName(), tenantId);
                if (memResult != null && !memResult.memories().isEmpty()) {
                    for (var em : memResult.memories()) {
                        var domain = new MemoryDomain(em.domain() != null ? em.domain() : "experience");
                        var subject = new Subject("person", em.subject() != null ? em.subject() : config.subjectSlug());
                        var input = MemoryInput.of(subject, domain, tenantId, em.text());
                        if (em.eventType() != null) input = input.withAttribute("event-type", em.eventType());
                        if (em.period() != null) input = input.withAttribute("period", em.period());
                        if (em.developmentalPeriod() != null) input = input.withAttribute("developmental-period", em.developmentalPeriod());
                        if (!em.situationTypes().isEmpty()) input = input.withAttribute("situation-types", String.join(",", em.situationTypes()));
                        if (!em.relatedEntities().isEmpty()) input = input.withAttribute("related-entities", String.join(",", em.relatedEntities()));
                        for (var extra : em.extra().entrySet()) {
                            input = input.withAttribute(extra.getKey(), extra.getValue());
                        }
                        memory.store(input);
                        memories++;
                    }
                } else {
                    var input = MemoryInput.of(
                            new Subject("person", config.subjectSlug()),
                            new MemoryDomain("experience"),
                            tenantId,
                            passage.text());
                    memory.store(input);
                    memories++;
                }
                gen.item(i + 1, i + 1, 0,
                         passage.text().substring(0, Math.min(60, passage.text().length())));
            }
        }

        var allEntitiesByType = collectEntitiesByType(tenantId);
        var synthesis         = extractor.parseSynthesis(allEntitiesByType, config.subjectName(), tenantId);
        if (synthesis != null) {
            var synthResult = extractor.apply(synthesis, tenantId);
            edges += synthResult.relationships().size();
        }

        boolean personalityDerived = derivePersonality(tenantId);

        ConnectomeReport connectomeReport = null;
        if (config.gestationEnabled()) {
            connectomeReport = runGestation(tenantId);
        }

        return new GenerationResult(
                passages.size(), entities, edges, memories,
                0, personalityDerived, connectomeReport);
    }

    /**
     * Authoring + Extraction path: generates BioML via the orchestrator,
     * then compiles it mechanically into the mind map and memory store.
     */
    public GenerationResult generate(String inventoryJson, List<PeriodSpec> periods, List<Passage> passages) {
        if (orchestrator == null) {
            throw new IllegalStateException("Authoring path requires an OrchestratedBiomlGenerator");
        }

        String tenantId = config.tenantId();
        createSubgraphs(tenantId);

        String bioml    = orchestrator.generate(inventoryJson, periods, passages);
        var    doc      = BiomlParser.parse(bioml);
        var    compiled = BiomlCompiler.compile(doc, mindMap, memory, tenantId, registry, config.agentId());

        boolean personalityDerived = compiled.personalityDerived() || derivePersonality(tenantId);

        ConnectomeReport connectomeReport = null;
        if (config.gestationEnabled()) {
            connectomeReport = runGestation(tenantId);
        }

        return new GenerationResult(
                0, compiled.nodes(), compiled.edges(), compiled.memories(),
                0, personalityDerived, connectomeReport);
    }

    private void createSubgraphs(String tenantId) {
        for (String type : List.of(
                SubgraphTypes.PERSON, SubgraphTypes.GOAL,
                SubgraphTypes.CONCEPT, SubgraphTypes.PROJECT,
                SubgraphTypes.ORGANISATION, SubgraphTypes.PLACE,
                SubgraphTypes.ACTIVITY, SubgraphTypes.COGNITIVE)) {
            try {
                mindMap.createSubgraph(new SubgraphInput(type, type, null), tenantId);
            } catch (Exception e) {
                // subgraph may already exist
            }
        }
        var vocabBuilder = io.casehub.neocortex.mindmap.MindMapVocabulary.builder();
        for (String kind : List.of("belief", "intention", "prediction", "judgment", "fear", "desire")) {
            vocabBuilder.edgeType("holds-" + kind);
        }
        mindMap.registerVocabulary(vocabBuilder.build());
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


    private void applyEnrichment(io.casehub.neocortex.mindmap.intelligence.EnrichmentResult enrichment,
                                 String tenantId) {
        for (var e : enrichment.enrichments()) {
            var node = mindMap.resolveNode(e.entityName(), null, tenantId);
            if (node == null) continue;
            Map<String, String> props = new HashMap<>(e.properties());
            mindMap.updateNode(node.id(),
                    new io.casehub.neocortex.mindmap.NodeUpdate(
                            null, null, null, null, null, null, null, null,
                            e.pleasure(), e.arousal(), e.dominance(), props, null),
                    tenantId);
        }

        String cogSgId = mindMap.listSubgraphs(tenantId).stream()
                .filter(sg -> sg.type().equals(SubgraphTypes.COGNITIVE))
                .findFirst()
                .map(io.casehub.neocortex.mindmap.MindMapSubgraph::id)
                .orElse(null);
        for (var ce : enrichment.cognitiveEntities()) {
            if (cogSgId == null) continue;

            String kind = ce.type() != null ? ce.type().toLowerCase() : "general";
            Map<String, String> props = new HashMap<>(ce.properties() != null ? ce.properties() : Map.of());
            props.put("cognitiveKind", kind);
            props.remove("holder");

            String nodeId = mindMap.addNode(
                    new io.casehub.neocortex.mindmap.NodeInput(
                            ce.name(), cogSgId, null, "llm-extraction",
                            null, null, null, null, null, null, null, props, null, null),
                    tenantId);

            String holderName = ce.properties() != null ? ce.properties().get("holder") : null;
            if (holderName != null) {
                var holderNode = mindMap.resolveNode(holderName, null, tenantId);
                if (holderNode != null) {
                    String edgeType = "holds-" + kind;
                    mindMap.addEdge(new io.casehub.neocortex.mindmap.EdgeInput(
                                    holderNode.id(), nodeId, edgeType,
                                    null, "llm-extraction", null, null, null, null, null, Map.of(), null),
                            tenantId);
                }
            }
        }
    }


    private Map<String, List<String>> collectEntitiesByType(String tenantId) {
        Map<String, List<String>> result = new LinkedHashMap<>();
        for (var sg : mindMap.listSubgraphs(tenantId)) {
            var nodes = mindMap.search(io.casehub.neocortex.mindmap.MindMapQuery.of(tenantId, 10000)
                                                                                .withSubgraphId(sg.id()));
            if (!nodes.isEmpty()) {
                result.put(sg.type(), nodes.stream()
                                           .map(io.casehub.neocortex.mindmap.MindMapNode::name)
                                           .toList());
            }
        }
        return result;
    }

    private ConnectomeReport runGestation(String tenantId) {
        var accessFrequency      = InceptionConsolidationFactory.accessFrequency(mindMap);
        var retokenise           = InceptionConsolidationFactory.retokenisation(memory, mindMap);
        var surfacing            = InceptionConsolidationFactory.surfacingAggregation(mindMap, memory);
        var experience           = InceptionConsolidationFactory.experienceConsolidation(memory, mindMap);
        var subThought           = InceptionConsolidationFactory.subThoughtConsolidation(memory, mindMap);
        var behavioural          = InceptionConsolidationFactory.behavioralSynthesis(mindMap, caps, classifier, 50);
        var driveProfile         = InceptionConsolidationFactory.driveProfileDerivation(mindMap, classifier, caps.topology());
        var edgeInference        = InceptionConsolidationFactory.edgeInference(mindMap, memory, 1, 30);
        var driveDescription     = InceptionConsolidationFactory.driveDescriptionGeneration(mindMap);
        var selfStandard         = InceptionConsolidationFactory.selfStandardDerivation(mindMap);
        var merge                = InceptionConsolidationFactory.mergeDetection(mindMap);
        var recurring            = InceptionConsolidationFactory.recurringThought(memory, mindMap);
        var otherModel           = InceptionConsolidationFactory.otherModelDerivation(mindMap);
        var schema               = InceptionConsolidationFactory.schemaDiscovery(mindMap);
        var enrichment           = InceptionConsolidationFactory.knowledgeEnrichment(mindMap, extractor);
        var prioritySignature    = InceptionConsolidationFactory.prioritySignatureDerivation(mindMap);
        var contradiction        = InceptionConsolidationFactory.contradictionResolution(mindMap);
        var searchBudget         = InceptionConsolidationFactory.searchBudgetDescriptionGeneration(mindMap);
        var curiosityDescription = InceptionConsolidationFactory.curiosityDescriptionGeneration(mindMap);
        var communitySummary     = InceptionConsolidationFactory.communitySummary(mindMap);
        var goalResolution       = InceptionConsolidationFactory.goalResolution(mindMap);
        var goalAffect           = InceptionConsolidationFactory.goalAffect(mindMap);
        var goalPriority         = InceptionConsolidationFactory.goalPrioritization(mindMap);
        var curiosityRefresh     = InceptionConsolidationFactory.curiosityRefresh(mindMap, memory);
        var calibration          = InceptionConsolidationFactory.confidenceCalibration(mindMap, memory);
        var goalRecognition = InceptionConsolidationFactory.goalRecognition(mindMap, memory,
                                                                            (text, existing, tenant) -> List.of());
        var concernSnapshotConfig = new io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernSnapshotConfig(
                io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernSnapshotDepth.CURRENT_ONLY, 10);
        var concernWriter      = new io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernWriter(mindMap, concernSnapshotConfig);
        var concernApplication = InceptionConsolidationFactory.concernApplication(mindMap, concernWriter);
        var inspection         = InceptionConsolidationFactory.qualityInspection(mindMap, memory);
        inspection.setConcernWriter(concernWriter);
        var remediation = InceptionConsolidationFactory.qualityRemediation(inspection, mindMap, extractor, concernWriter);
        var trajectoryConfig = io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory.TrajectorySynthesisConfig.defaults();
        var trajectorySynthesis = InceptionConsolidationFactory.trajectorySynthesis(
                memory, mindMap, trajectoryConfig, Subject.of("person", config.subjectName()));

        List<ConsolidationPhase> phases = List.of(
                accessFrequency,         // @Priority(10)
                retokenise,              // @Priority(20)
                surfacing,               // @Priority(30)
                experience,              // @Priority(50)
                subThought,              // @Priority(60)
                behavioural,             // @Priority(100)
                driveProfile,            // @Priority(120)
                edgeInference,           // @Priority(130)
                driveDescription,        // @Priority(140)
                selfStandard,            // @Priority(150)
                merge,                   // @Priority(160)
                recurring,               // @Priority(170)
                otherModel,              // @Priority(180)
                schema,                  // @Priority(190)
                enrichment,              // @Priority(200)
                prioritySignature,       // @Priority(210)
                contradiction,           // @Priority(220)
                searchBudget,            // @Priority(230)
                curiosityDescription,    // @Priority(240)
                communitySummary,        // @Priority(250)
                goalResolution,          // @Priority(260)
                goalAffect,              // @Priority(270)
                goalPriority,            // @Priority(280)
                curiosityRefresh,        // @Priority(290)
                calibration,             // @Priority(300)
                goalRecognition,         // @Priority(310)
                concernApplication,      // @Priority(340)
                inspection,              // @Priority(360)
                remediation);            // @Priority(370)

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

        try (var trajectoryStage = progress.beginStage("trajectory-synthesis",
                                                        "Synthesizing trajectories from converged state", 1)) {
            trajectorySynthesis.beginTick();
            trajectorySynthesis.run(tenantId, List.of());
        }

        var scoringCtx = new ScoringContext(mindMap, memory, tenantId);
        return new ConnectomeScorer().score(scoringCtx, config.subjectName());
    }
}
