package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.caps.AgentCapsState;
import io.casehub.neocortex.caps.CapsAttractor;
import io.casehub.neocortex.caps.CapsEngine;
import io.casehub.neocortex.caps.CapsNode;
import io.casehub.neocortex.caps.ClassificationContext;
import io.casehub.neocortex.caps.ClassificationResult;
import io.casehub.neocortex.caps.ConvergenceType;
import io.casehub.neocortex.caps.DriveCompetitionDetector;
import io.casehub.neocortex.caps.NodeType;
import io.casehub.neocortex.caps.SituationActivation;
import io.casehub.neocortex.caps.SituationClassifier;
import io.casehub.neocortex.caps.WeightUpdateContext;
import io.casehub.neocortex.cognitive.EmotionType;
import io.casehub.neocortex.cognitive.index.PersonalityMetadataEnricher;
import io.casehub.neocortex.memory.cbr.CbrOutcome;
import io.casehub.neocortex.memory.cbr.CbrRecordStore;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapConfidenceDefaults;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.MindMapSubgraph;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

@ApplicationScoped
@Priority(100)
public class BehavioralSynthesisPhase implements ConsolidationPhase,
        io.casehub.neocortex.cognitive.world.Snapshottable<BehavioralSynthesisPhase.Saved> {

    @Override
    public Class<Saved> snapshotType() {return Saved.class;}


    private static final Logger LOG = Logger.getLogger(
        BehavioralSynthesisPhase.class.getName());
    private static final String CAPS_GENERATED_TRAIT = "CapsGenerated";
    static final int DEFAULT_PROMPT_TOP_K = 5;
    /** "true" on the attractors selected for prompts, "false" on the rest. */
    public static final String PROMPT_ELIGIBLE = "prompt-eligible";
    /** 1-based rank among the selected attractors. */
    public static final String PROMPT_RANK = "prompt-rank";
    /** Why an attractor was not selected. */
    public static final String PROMPT_EXCLUDED_REASON = "prompt-excluded-reason";
    /**
     * How many of a graduated node's observations CAPS has learned from. A node holds every
     * observation of its proposition ({@code observationCount}); one learning trial runs per
     * observation not yet learned from, so learning stays per episode while the graph holds one
     * node per proposition. A node marked {@code caps-processed=true} without this count has
     * learned from all the observations it held.
     */
    public static final String CAPS_PROCESSED_COUNT = "caps-processed-count";
    public static final String SITUATION_FINGERPRINT = "situation-fingerprint";
    private static final double DEFAULT_FINGERPRINT_RETENTION = 0.85;

    private final MindMapStore store;
    private final CapsEngine capsEngine;
    private final SituationClassifier classifier;
    private final int maxPerPass;
    int lastNodesAdded, lastNodesUpdated, lastEdgesAdded;
    private final double emaRetention;
    private final double reinforcementBoostCap;
    private final int reinforcementScale;
    private final int promptTopK;
    private final double displacementDecay;
    private volatile io.casehub.neocortex.cognition.progress.ProgressScope progressScope;

    private final io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults effectiveDefaults;
    private final CbrRecordStore cbrRecordStore;
    private final java.util.Set<String> pid5FacetSet;
    private final io.casehub.neocortex.cognition.situational.SituationalSnapshotAccessor snapshotAccessor;
    private final io.casehub.neocortex.cognition.dissonance.DissonanceActivationSource   dissonanceActivationSource;
    private volatile boolean                                                             outcomeFeedbackEnabled;
    private volatile double                                                              outcomeEmaRetention = 0.8;
    private volatile double                                                              cautionFloor        = 0.5;
    public static final String                                                           CONTEXT_OUTCOME_EMA = "context-outcome-ema";


    private final java.util.concurrent.ConcurrentHashMap<String, io.casehub.neocortex.caps.SettlingResult> lastSettlingResults = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The last pass's settling result and input activations per agent of the tenant: the core reads
     * them at tick time (CAPS inputs and attractors for the prompt) until the next pass replaces them.
     */
    public record Saved(String tenantId, Map<String, io.casehub.neocortex.caps.SettlingResult> settling,
                        Map<String, Map<String, Double>> inputs) {
        public Saved {
            settling = java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(settling));
            var copy = new java.util.TreeMap<String, Map<String, Double>>();
            inputs.forEach((k, v) -> copy.put(k, java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(v))));
            inputs = java.util.Collections.unmodifiableMap(copy);
        }
    }

    @Override
    public Saved snapshot(String tenantId) {
        String prefix = tenantId + ":";
        var settling = new java.util.TreeMap<String, io.casehub.neocortex.caps.SettlingResult>();
        lastSettlingResults.forEach((k, v) -> {if (k.startsWith(prefix)) {settling.put(k.substring(prefix.length()), v);}});
        var inputs = new java.util.TreeMap<String, Map<String, Double>>();
        lastInputActivations.forEach((k, v) -> {if (k.startsWith(prefix)) {inputs.put(k.substring(prefix.length()), v);}});
        return new Saved(tenantId, settling, inputs);
    }

    @Override
    public void restore(Saved saved) {
        String prefix = saved.tenantId() + ":";
        lastSettlingResults.keySet().removeIf(k -> k.startsWith(prefix));
        lastInputActivations.keySet().removeIf(k -> k.startsWith(prefix));
        saved.settling().forEach((agent, r) -> lastSettlingResults.put(prefix + agent, r));
        saved.inputs().forEach((agent, a) -> lastInputActivations.put(prefix + agent, a));
    }
    private final java.util.concurrent.ConcurrentHashMap<String, Map<String, Double>>                      lastInputActivations = new java.util.concurrent.ConcurrentHashMap<>();


    @Inject
    public BehavioralSynthesisPhase(MindMapStore store,
                                    Instance<CapsEngine> capsEngine,
                                    Instance<SituationClassifier> classifier,
                                    Instance<io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults> effectiveDefaults,
                                    Instance<BehavioralSynthesisCdiConfig> config,
                                    Instance<CbrRecordStore> cbrRecordStore,
                                    Instance<Pid5FacetsConfig> pid5Config,
                                    Instance<io.casehub.neocortex.cognition.situational.SituationalSnapshotAccessor> snapshotAccessor,
                                    Instance<io.casehub.neocortex.cognition.dissonance.DissonanceActivationSource> dissonanceActivationSource) {
        this.store             = store;
        this.capsEngine        = capsEngine.isResolvable() ? capsEngine.get() : null;
        this.classifier        = classifier.isResolvable() ? classifier.get() : null;
        this.effectiveDefaults = effectiveDefaults.isResolvable() ? effectiveDefaults.get() : null;
        BehavioralSynthesisCdiConfig c = config.isResolvable() ? config.get() : null;
        this.maxPerPass                 = c != null ? c.maxPerPass() : 20;
        this.emaRetention               = c != null ? c.emaRetention() : 0.5;
        this.reinforcementBoostCap      = c != null ? c.reinforcementBoostCap() : 0.5;
        this.reinforcementScale         = c != null ? c.reinforcementScale() : 20;
        this.promptTopK                 = c != null ? c.promptTopK() : DEFAULT_PROMPT_TOP_K;
        this.displacementDecay          = c != null ? c.displacementDecay() : 0.95;
        this.outcomeFeedbackEnabled     = c != null && c.outcomeFeedbackEnabled();
        this.outcomeEmaRetention        = c != null ? c.outcomeEmaRetention() : 0.8;
        this.cautionFloor               = c != null ? c.cautionFloor() : 0.5;
        this.cbrRecordStore             = cbrRecordStore.isResolvable() ? cbrRecordStore.get() : null;
        this.pid5FacetSet               = pid5Config.isResolvable() ? pid5Config.get().pid5FacetSet() : null;
        this.snapshotAccessor           = snapshotAccessor.isResolvable() ? snapshotAccessor.get() : null;
        this.dissonanceActivationSource = dissonanceActivationSource.isResolvable() ? dissonanceActivationSource.get() : null;
    }

    public BehavioralSynthesisPhase(MindMapStore store,
                             CapsEngine capsEngine,
                             SituationClassifier classifier,
                             int maxPerPass) {
        this(store, capsEngine, classifier, maxPerPass, null);
    }

    public BehavioralSynthesisPhase(MindMapStore store,
                             CapsEngine capsEngine,
                             SituationClassifier classifier,
                             int maxPerPass,
                             CbrRecordStore cbrRecordStore) {
        this(store, capsEngine, classifier, maxPerPass, cbrRecordStore, null);
    }

    public BehavioralSynthesisPhase(MindMapStore store,
                                    CapsEngine capsEngine,
                                    SituationClassifier classifier,
                                    int maxPerPass,
                                    CbrRecordStore cbrRecordStore,
                                    io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults effectiveDefaults) {
        this(store, capsEngine, classifier, maxPerPass, cbrRecordStore, effectiveDefaults, null);
    }

    public BehavioralSynthesisPhase(MindMapStore store,
                                    CapsEngine capsEngine,
                                    SituationClassifier classifier,
                                    int maxPerPass,
                                    CbrRecordStore cbrRecordStore,
                                    io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults effectiveDefaults,
                                    io.casehub.neocortex.cognition.situational.SituationalSnapshotAccessor snapshotAccessor) {
        this.store                      = store;
        this.capsEngine                 = capsEngine;
        this.classifier                 = classifier;
        this.effectiveDefaults          = effectiveDefaults;
        this.maxPerPass                 = maxPerPass;
        this.emaRetention               = 0.5;
        this.reinforcementBoostCap      = 0.5;
        this.reinforcementScale         = 20;
        this.promptTopK                 = DEFAULT_PROMPT_TOP_K;
        this.displacementDecay          = 0.95;
        this.cbrRecordStore             = cbrRecordStore;
        this.pid5FacetSet               = null;
        this.snapshotAccessor           = snapshotAccessor;
        this.dissonanceActivationSource = null;
    }


    private volatile java.time.Clock clock = java.time.Clock.systemUTC();

    /** Clock used for every time-dependent decision; replace it to replay deterministically. */
    @Override
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    public void setOutcomeFeedback(boolean enabled, double emaRetention, double cautionFloor) {
        this.outcomeFeedbackEnabled = enabled;
        this.outcomeEmaRetention    = emaRetention;
        this.cautionFloor           = cautionFloor;
    }


    @Override
    public void setProgressScope(io.casehub.neocortex.cognition.progress.ProgressScope scope) {
        this.progressScope = scope;
    }

    @Override
    public String name() {
        return "behavioral-synthesis";
    }

    @Override
    public void beginTick() {
        lastNodesAdded = lastNodesUpdated = lastEdgesAdded = 0;
    }

    @Override
    public PhaseOutcome runWithOutcome(String tenantId, List<String> subgraphPriority) {
        run(tenantId, subgraphPriority);
        return new PhaseOutcome(lastNodesAdded, lastNodesUpdated, lastEdgesAdded, 0, 0);
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        if (capsEngine == null || classifier == null) {
            LOG.fine("CAPS engine or classifier not available, skipping behavioral synthesis");
            return;
        }

        List<MindMapNode> graduated = findUnprocessedGraduated(tenantId);
        if (graduated.isEmpty()) {return;}

        var scope = progressScope != null ? progressScope
                : io.casehub.neocortex.cognition.progress.ProgressScope.NOOP;

        Map<String, List<MindMapNode>> byAgent = graduated.stream()
                                                          .filter(n -> n.property("agent-id").isPresent())
                                                          .collect(Collectors.groupingBy(
                                                                  n -> n.property("agent-id").orElseThrow()));

        String      behavioralSgId     = findOrCreateBehavioralSubgraph(tenantId);
        Set<String> existingAttractors = loadExistingAttractorNodeIds(tenantId);
        int synthesizeIdx = 0;
        try (var synthesize = scope.beginSubStage("synthesize",
                "Synthesizing behavioral attractors", byAgent.size())) {
        for (var agentEntry : byAgent.entrySet()) {
            synthesizeIdx++;
            String            agentId    = agentEntry.getKey();
            List<MindMapNode> agentNodes = agentEntry.getValue();

            AgentCapsState state = capsEngine.loadState(tenantId, agentId);
            if (state == null) {
                state = capsEngine.initializeAgent(tenantId, agentId,
                                                   resolveDispositionForAgent(agentId, tenantId));
                LOG.info("Auto-initialized CAPS state for agent " + agentId);
            }

            var nodeClassifications = new java.util.concurrent.CopyOnWriteArrayList<NodeClassification>();

            try (var classifyExecutor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
                var classifyFutures = new java.util.ArrayList<java.util.concurrent.Future<?>>();
                for (MindMapNode node : agentNodes) {
                    classifyFutures.add(classifyExecutor.submit(() -> {
                        String description = node.property("source-text")
                                                 .filter(t -> !t.isBlank()).orElse(node.name());
                        ClassificationResult classResult = classifier.classify(
                                description, addPersonalityMetadata(nodeMetadata(node), tenantId, agentId),
                                ClassificationContext.of(tenantId));
                        Map<String, Double> individualActivations = new HashMap<>();
                        for (SituationActivation sa : classResult.activations()) {
                            individualActivations.put(sa.nodeId(), sa.confidence());
                        }
                        nodeClassifications.add(new NodeClassification(
                                node, Map.copyOf(individualActivations), classResult.caseId()));
                        return null;
                    }));
                }
                for (var f : classifyFutures) {
                    try {f.get();} catch (Exception e) { /* logged by classifier */ }
                }
            }

            // Sorted by node id: classifications finish in thread order, not a fixed one (A17).
            List<Map<String, Double>> allPerExperienceActivations = nodeClassifications.stream()
                                                                                       .sorted(java.util.Comparator.comparing(nc -> nc.node().id()))
                                                                                       .map(NodeClassification::activations)
                                                                                       .filter(a -> !a.isEmpty())
                                                                                       .toList();

            // Classification-aware batching (#1277): partition by dominant classification
            // input so that minority-context attractors are not suppressed by max-pooling.
            // Sorted by dominant input for deterministic world replay.
            Map<String, List<NodeClassification>> byDominant = nodeClassifications.stream()
                    .filter(nc -> !nc.activations().isEmpty())
                    .sorted(java.util.Comparator.comparing(nc -> nc.node().id()))
                    .collect(Collectors.groupingBy(NodeClassification::dominantInput,
                            java.util.TreeMap::new, Collectors.toList()));

            if (byDominant.isEmpty()) {continue;}

            String                    cacheKey         = tenantId + ":" + agentId;
            double                    associativeReach = resolveAssociativeReach(tenantId, agentId);
            List<WeightUpdateContext> learning         = new ArrayList<>();

            try {
                for (var partEntry : byDominant.entrySet()) {
                    String                   dominantInput = partEntry.getKey();
                    List<NodeClassification> partition     = partEntry.getValue();

                    Map<String, Double> partitionActivations = new HashMap<>();
                    for (NodeClassification nc : partition) {
                        for (var e : nc.activations().entrySet()) {
                            partitionActivations.merge(e.getKey(), e.getValue(), Math::max);
                        }
                    }

                    Map<String, Double> combinedActivations = new HashMap<>(partitionActivations);
                    mergeDriveIntensities(combinedActivations, agentId, tenantId);
                    mergeDissonanceActivations(combinedActivations, agentId, tenantId);

                    if (combinedActivations.isEmpty()) {continue;}

                    var result = capsEngine.settle(state, combinedActivations);
                    lastSettlingResults.put(cacheKey, result);
                    lastInputActivations.put(cacheKey, Map.copyOf(combinedActivations));

                    List<String> nodeNames = partition.stream()
                                                      .map(nc -> nc.node().name()).toList();

                    double partitionOutcomeEma = outcomeFeedbackEnabled
                        ? store.search(MindMapQuery.of(tenantId, 2000).withType(SubgraphTypes.BEHAVIORAL)
                                       .withPropertyFilter("agent-id", agentId)
                                       .withPropertyFilter("dominant-input", dominantInput))
                               .stream()
                               .filter(n -> n.traits().contains(CAPS_GENERATED_TRAIT))
                               .flatMap(n -> n.property(CONTEXT_OUTCOME_EMA).stream())
                               .mapToDouble(Double::parseDouble)
                               .min().orElse(1.0)
                        : 1.0;

                    List<String> sourceNodeIds = partition.stream()
                                                        .map(nc -> nc.node().id()).toList();
                    for (CapsAttractor attractor : result.attractors()) {
                        createOrStrengthenAttractor(
                                tenantId, behavioralSgId, agentId, attractor,
                                existingAttractors, nodeNames, sourceNodeIds, dominantInput,
                                result.convergence(), allPerExperienceActivations,
                                partitionOutcomeEma);
                    }

                    if (displacementDecay < 1.0 && !dominantInput.isEmpty()) {
                        java.util.Set<String> strengthenedIds = result.attractors().stream()
                                                                      .map(CapsAttractor::nodeId).collect(java.util.stream.Collectors.toSet());
                        store.search(MindMapQuery.of(tenantId, 2000).withType(SubgraphTypes.BEHAVIORAL)
                                                 .withPropertyFilter("agent-id", agentId)
                                                 .withPropertyFilter("dominant-input", dominantInput))
                             .stream()
                             .filter(n -> n.traits().contains(CAPS_GENERATED_TRAIT))
                             .filter(n -> !strengthenedIds.contains(n.property("caps-node-id").orElse("")))
                             .forEach(n -> {
                                 double oldStrength = n.property("strength").map(Double::parseDouble).orElse(0.0);
                                 double decayed     = oldStrength * displacementDecay;
                                 store.updateNode(n.id(),
                                                  io.casehub.neocortex.mindmap.NodeUpdate.empty()
                                                                                         .withPropertiesToSet(Map.of("strength", String.valueOf(decayed))),
                                                  tenantId);
                                 lastNodesUpdated++;
                             });
                    }

                    Map<String, Double> episodeActivations = result.activations();
                    for (NodeClassification nc : partition) {
                        for (Trial trial : pendingTrialsOf(nc.node())) {
                            if (trial.emotion() != null) {
                                double arousal            = nc.node().arousal() != null ? Math.abs(nc.node().arousal()) : 0.0;
                                double salienceMultiplier = 1.0 + 0.3 * arousal;
                                learning.add(WeightUpdateContext.forTargets(episodeActivations,
                                                                            EmotionReinforcementMapper.targetsFor(trial.emotion(), trial.intensity()),
                                                                            trial.intensity(), salienceMultiplier, "continuous", associativeReach));
                            } else {
                                learning.add(new WeightUpdateContext(episodeActivations,
                                                                     trial.intensity(), trial.valence(),
                                                                     1.0, "continuous", associativeReach));
                            }
                        }
                    }

                    CbrOutcome partitionOutcome = ClassificationOutcomeEvaluator.evaluate(
                            result, clock.instant());

                    if (cbrRecordStore != null) {
                        Double effectiveLR = resolveEffectiveCbrLearningRate(tenantId, agentId);
                        for (NodeClassification nc : partition) {
                            if (nc.caseId() != null) {
                                try {
                                    cbrRecordStore.recordOutcome(nc.caseId(), partitionOutcome, tenantId, effectiveLR);
                                } catch (Exception e) {
                                    LOG.log(Level.FINE,
                                            "Failed to record outcome for case " + nc.caseId(), e);
                                }
                            }
                        }
                    }

                    if (outcomeFeedbackEnabled) {
                        double successRate = partitionOutcome.successRate();
                        store.search(MindMapQuery.of(tenantId, 2000).withType(SubgraphTypes.BEHAVIORAL)
                                     .withPropertyFilter("agent-id", agentId)
                                     .withPropertyFilter("dominant-input", dominantInput))
                             .stream()
                             .filter(n -> n.traits().contains(CAPS_GENERATED_TRAIT))
                             .forEach(n -> {
                                 double oldEma = n.property(CONTEXT_OUTCOME_EMA)
                                                  .map(Double::parseDouble).orElse(1.0);
                                 double newEma = oldEma * outcomeEmaRetention
                                                 + successRate * (1 - outcomeEmaRetention);
                                 store.updateNode(n.id(),
                                     NodeUpdate.empty().withPropertiesToSet(
                                         Map.of(CONTEXT_OUTCOME_EMA, String.valueOf(newEma))),
                                     tenantId);
                                 lastNodesUpdated++;
                             });
                    }
                }

                if (!learning.isEmpty()) {
                    capsEngine.updateAndSave(tenantId, agentId, current -> {
                        AgentCapsState next = current;
                        for (WeightUpdateContext ctx : learning) {
                            next = capsEngine.updateWeights(next, ctx);
                        }
                        return next;
                    });
                }

                for (MindMapNode node : agentNodes) {
                    store.updateNode(node.id(),
                                     NodeUpdate.empty().withPropertiesToSet(
                                             Map.of("caps-processed", "true",
                                                    CAPS_PROCESSED_COUNT, String.valueOf(observationCount(node)),
                                                    ExperienceConsolidationPhase.PENDING_OBSERVATIONS, "")),
                                     tenantId);
                    lastNodesUpdated++;
                }

                selectForPrompt(tenantId, agentId);
            } catch (Exception e) {
                LOG.log(Level.WARNING,
                        "CAPS settling failed for agent " + agentId, e);
            }
            synthesize.item(synthesizeIdx, synthesizeIdx, 0,
                    "agent " + agentId + ": " + agentNodes.size() + " nodes");
        }
        }

    }

    /**
     * Graduated nodes still to learn from, read agent by agent: the read limit and the pass budget
     * ({@code maxPerPass}) each count per agent, so one agent's backlog does not hold up another's.
     */
    private List<MindMapNode> findUnprocessedGraduated(String tenantId) {
        MindMapQuery query = MindMapQuery.of(tenantId, 2000)
                                         .withType(SubgraphTypes.COGNITIVE)
                                         .withRequiredProperty("source-memory-id");
        List<MindMapNode> result = new ArrayList<>();
        for (String agentId : store.ownerIds(query.withRequiredProperty("agent-id"))) {
            store.search(query.withPropertyFilter("agent-id", agentId)).stream()
                 .filter(n -> unlearnedObservations(n) > 0)
                 .limit(maxPerPass)
                 .forEach(result::add);
        }
        return result;
    }

    private void createOrStrengthenAttractor(String tenantId,
                                             String behavioralSgId,
                                             String agentId,
                                             CapsAttractor attractor,
                                             Set<String> existingAttractors,
                                             List<String> sourceNodeNames,
                                             List<String> sourceNodeIds,
                                             String dominantInput,
                                             ConvergenceType convergence,
                                             List<Map<String, Double>> perExperienceActivations,
                                             double outcomeEma) {
        Map<String, Double> fingerprintVector = computeFingerprintVector(dominantInput, perExperienceActivations);

        Optional<MindMapNode> existing = store.search(
                                                      MindMapQuery.of(tenantId, 2000).withType(SubgraphTypes.BEHAVIORAL)
                                                              .withPropertyFilter("caps-node-id", attractor.nodeId())
                                                              .withPropertyFilter("agent-id", agentId)
                                                              .withPropertyFilter("dominant-input", dominantInput))
                                              .stream()
                                              .findFirst();

        if (existing.isPresent()) {
            MindMapNode node = existing.get();
            double currentStrength = node.property("strength")
                                         .map(Double::parseDouble).orElse(0.0);
            int currentCount = node.property("source-count")
                                   .map(Integer::parseInt).orElse(0);
            double reinforcementBoost = Math.min(reinforcementBoostCap, Math.log1p(currentCount) / Math.log1p(reinforcementScale));
            double boostedStrength    = Math.min(1.0, attractor.strength() * (1 + reinforcementBoost));
            double outcomeModulation = outcomeFeedbackEnabled
                ? cautionFloor + outcomeEma * (1 - cautionFloor) : 1.0;
            double modulatedStrength = boostedStrength * outcomeModulation;
            double newStrength = Math.min(1.0,
                                          currentStrength * emaRetention + modulatedStrength * (1 - emaRetention));

            String currentNames = node.property("source-names").orElse("");

            List<String> namesList = new ArrayList<>(
                    currentNames.isEmpty() ? List.of() :
                    new ArrayList<>(List.of(currentNames.split(", "))));
            namesList.addAll(sourceNodeNames);
            while (namesList.size() > 5) {namesList.removeFirst();}
            String cappedNames = String.join(", ", namesList);

            var props = new HashMap<String, String>();
            props.put("strength", String.valueOf(newStrength));
            props.put("previous-strength", String.valueOf(currentStrength));
            props.put("generation", String.valueOf(attractor.sourceGeneration()));
            props.put("source-count", String.valueOf(currentCount + sourceNodeNames.size()));
            props.put("source-names", cappedNames);
            props.put("dominant-input", dominantInput);
            if (attractor.personalityLabel() != null) {
                props.put("personality-label", attractor.personalityLabel());
            }
            if (convergence == ConvergenceType.OSCILLATION) {
                props.put("convergence-type", "oscillation");
            } else if (node.property("convergence-type").isPresent()) {
                props.put("convergence-type", "");
            }

            props.putAll(buildSituationalProperties(agentId, tenantId));

            if (!fingerprintVector.isEmpty()) {
                String storedFp = node.property(SITUATION_FINGERPRINT).orElse(null);
                props.put(SITUATION_FINGERPRINT, emaUpdateFingerprint(storedFp, fingerprintVector, DEFAULT_FINGERPRINT_RETENTION));
            }

            store.updateNode(node.id(),
                             NodeUpdate.empty().withPropertiesToSet(props),
                             tenantId);
            lastNodesUpdated++;
            createCrystallisedEdges(node.id(), sourceNodeIds, tenantId);
        } else {
            String names = String.join(", ", sourceNodeNames);
            if (names.length() > 500) {names = names.substring(0, 500);}

            var props = new HashMap<String, String>();
            props.put("caps-node-id", attractor.nodeId());
            props.put("category", attractor.category());
            props.put("strength", String.valueOf(attractor.strength()));
            props.put("agent-id", agentId);
            props.put("generation", String.valueOf(attractor.sourceGeneration()));
            props.put("source-count", String.valueOf(sourceNodeNames.size()));
            props.put("source-names", names);
            props.put("dominant-input", dominantInput);
            if (attractor.personalityLabel() != null) {
                props.put("personality-label", attractor.personalityLabel());
            }
            if (convergence == ConvergenceType.OSCILLATION) {
                props.put("convergence-type", "oscillation");
            }
            props.putAll(buildSituationalProperties(agentId, tenantId));

            if (!fingerprintVector.isEmpty()) {
                props.put(SITUATION_FINGERPRINT, serializeFingerprint(fingerprintVector));
            }

            String attractorNodeId = store.addNode(
                    NodeInput.of(attractor.nodeId() + (dominantInput.isEmpty() ? "" : "-" + dominantInput), behavioralSgId)
                             .withTraits(Set.of(CAPS_GENERATED_TRAIT))
                             .withProperties(props),
                    tenantId);
            lastNodesAdded++;
            createCrystallisedEdges(attractorNodeId, sourceNodeIds, tenantId);
        }
    }

    private void createCrystallisedEdges(String attractorNodeId, List<String> sourceNodeIds,
                                         String tenantId) {
        Set<String> existing = new java.util.HashSet<>();
        for (var edge : store.neighbors(attractorNodeId, tenantId)) {
            existing.add(edge.targetNodeId());
            existing.add(edge.sourceNodeId());
        }
        for (String sourceId : sourceNodeIds) {
            if (!existing.contains(sourceId)) {
                try {
                    store.addEdge(EdgeInput.of(attractorNodeId, sourceId, "crystallised-from")
                                           .withProvenance("behavioral-synthesis")
                                           .withConfidence(MindMapConfidenceDefaults.forOrigin(
                                                   io.casehub.neocortex.cognitive.ConfidenceOrigin.INFERRED, clock.instant())),
                                  tenantId);
                    lastEdgesAdded++;
                } catch (Exception e) {
                    LOG.log(Level.FINE, "Failed to create edge from " + attractorNodeId + " to " + sourceId, e);
                }
            }
        }
    }


    /**
     * Marks which of the agent's crystallised attractors may reach a prompt: the strongest per
     * CAPS output node, at most {@code promptTopK} of them, and never two members of the same
     * topology competition group (mutually incompatible tendencies such as approach and
     * withdraw; Gray &amp; McNaughton 2000). Of two competing attractors the stronger is kept.
     * The selection is written as {@link #PROMPT_ELIGIBLE} / {@link #PROMPT_RANK} properties;
     * a renderer must honour them.
     */
    void selectForPrompt(String tenantId, String agentId) {
        selectForPrompt(tenantId, agentId, promptTopK);
    }

    void selectForPrompt(String tenantId, String agentId, int topK) {
        List<MindMapNode> all = store.search(MindMapQuery.of(tenantId, 2000).withType(SubgraphTypes.BEHAVIORAL)
                                             .withTraits(Set.of(CAPS_GENERATED_TRAIT))
                                             .withPropertyFilter("agent-id", agentId))
                                     .stream()
                                     .sorted(java.util.Comparator.comparingDouble(BehavioralSynthesisPhase::strengthOf).reversed()
                                                                 .thenComparing(MindMapNode::id))
                                     .toList();
        if (all.isEmpty()) return;

        Map<String, Set<String>> rivals = competitionRivals();
        List<String> selectedOutputs = new ArrayList<>();
        Map<String, String> excluded = new HashMap<>();
        Map<String, Integer> ranks = new HashMap<>();
        for (MindMapNode node : all) {
            String output = node.property("caps-node-id").orElse(node.name());
            if (selectedOutputs.contains(output)) {
                excluded.put(node.id(), "weaker-duplicate");
                continue;
            }
            String rival = selectedOutputs.stream()
                                          .filter(o -> rivals.getOrDefault(output, Set.of()).contains(o))
                                          .findFirst().orElse(null);
            if (rival != null) {
                excluded.put(node.id(), "competes-with:" + rival);
                continue;
            }
            if (selectedOutputs.size() >= topK) {
                excluded.put(node.id(), "below-top-k");
                continue;
            }
            selectedOutputs.add(output);
            ranks.put(node.id(), selectedOutputs.size());
        }

        for (MindMapNode node : all) {
            Map<String, String> set = new HashMap<>();
            Set<String> remove = new java.util.HashSet<>();
            Integer rank = ranks.get(node.id());
            if (rank != null) {
                set.put(PROMPT_ELIGIBLE, "true");
                set.put(PROMPT_RANK, String.valueOf(rank));
                if (node.property(PROMPT_EXCLUDED_REASON).isPresent()) remove.add(PROMPT_EXCLUDED_REASON);
            } else {
                set.put(PROMPT_ELIGIBLE, "false");
                set.put(PROMPT_EXCLUDED_REASON, excluded.get(node.id()));
                if (node.property(PROMPT_RANK).isPresent()) remove.add(PROMPT_RANK);
            }
            boolean changed = !remove.isEmpty()
                              || set.entrySet().stream().anyMatch(e -> !e.getValue().equals(node.property(e.getKey()).orElse(null)));
            if (!changed) continue;
            NodeUpdate update = NodeUpdate.empty().withPropertiesToSet(set);
            if (!remove.isEmpty()) update = update.withPropertiesToRemove(remove);
            store.updateNode(node.id(), update, tenantId);
            lastNodesUpdated++;
        }
    }

    /** For each output node, the other members of every competition group it belongs to. */
    private Map<String, Set<String>> competitionRivals() {
        Map<String, Set<String>> rivals = new HashMap<>();
        if (capsEngine == null) return rivals;
        try {
            for (var group : capsEngine.topology().competitionGroups()) {
                for (String member : group.members()) {
                    for (String other : group.members()) {
                        if (!other.equals(member)) rivals.computeIfAbsent(member, k -> new java.util.HashSet<>()).add(other);
                    }
                }
            }
        } catch (RuntimeException e) {
            LOG.log(Level.FINE, "No competition groups available", e);
        }
        return rivals;
    }

    private static double strengthOf(MindMapNode node) {
        try {
            return node.property("strength").map(Double::parseDouble).orElse(0.0);
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    private Map<String, String> nodeMetadata(MindMapNode node) {
        Map<String, String> meta = new HashMap<>();
        node.property("event-type").ifPresent(v -> meta.put("event-type", v));
        node.property("cognitiveKind").ifPresent(v -> meta.put("cognitiveKind", v));
        node.property("salience-multiplier").ifPresent(v -> meta.put("salience-multiplier", v));
        node.property("developmental-period").ifPresent(v -> meta.put("developmental-period", v));
        node.property("situation-types").ifPresent(v -> meta.put("situation-types", v));
        return meta;
    }

    private Map<String, String> addPersonalityMetadata(Map<String, String> metadata, String tenantId, String agentId) {
        if (effectiveDefaults == null) {return metadata;}
        var profile = effectiveDefaults.restingFor(tenantId, agentId);
        return PersonalityMetadataEnricher.enrich(metadata, profile, pid5FacetSet);
    }

    private Map<String, String> buildSituationalProperties(String agentId, String tenantId) {
        var props = new HashMap<String, String>();
        if (snapshotAccessor != null) {
            snapshotAccessor.currentSnapshot(agentId, tenantId).ifPresent(snapshot -> {
                if (snapshot.affectiveWinner() != null) {
                    props.put("situational-mode", snapshot.affectiveWinner());
                    Double intensity = snapshot.modeIntensities().get(snapshot.affectiveWinner());
                    if (intensity != null) {props.put("situational-intensity", String.valueOf(intensity));}
                }
                if (snapshot.socialWinner() != null) {
                    props.put("situational-social-mode", snapshot.socialWinner());
                }
                if (!snapshot.facetDisplacements().isEmpty()) {
                    String displaced = snapshot.facetDisplacements().entrySet().stream()
                                               .filter(e -> Math.abs(e.getValue()) >= 0.01)
                                               .sorted(java.util.Comparator.comparingDouble(
                                                       (Map.Entry<String, Double> e) -> Math.abs(e.getValue())).reversed())
                                               .limit(8)
                                               .map(e -> e.getKey() + ":" + String.format(java.util.Locale.ROOT, "%.2f", e.getValue()))
                                               .collect(java.util.stream.Collectors.joining(","));
                    if (!displaced.isEmpty()) {props.put("displaced-facets", displaced);}
                }
            });
        }
        resolveArchetypeFamily(agentId, tenantId).ifPresent(family ->
                                                                    props.put("archetype-family", family));
        return props;
    }

    private Optional<String> resolveArchetypeFamily(String agentId, String tenantId) {
        return io.casehub.neocortex.mindmap.intelligence.SubgraphUtils.personNodeOf(store, agentId, tenantId)
                .map(n -> n.properties().get("archetype-1-family"));
    }

    static Map<String, Double> computeFingerprintVector(String dominantInput,
                                                                List<Map<String, Double>> perExperienceActivations) {
        List<Map<String, Double>> matching = perExperienceActivations.stream()
                                                                     .filter(act -> {
                                                                         return dominantInput.equals(dominantOf(act));
                                                                     })
                                                                     .toList();
        if (matching.isEmpty()) {return Map.of();}
        if (matching.size() == 1) {return matching.getFirst();}
        // Floating-point addition is not associative, and the experiences arrive in the order their
        // classifications finished (virtual threads), so each input's values are summed in ascending
        // order: the same experiences give the same bits whatever order they arrive in (A17).
        Map<String, List<Double>> values = new java.util.TreeMap<>();
        for (Map<String, Double> m : matching) {
            for (var e : m.entrySet()) {
                values.computeIfAbsent(e.getKey(), k -> new java.util.ArrayList<>()).add(e.getValue());
            }
        }
        double count = matching.size();
        Map<String, Double> averaged = new HashMap<>();
        values.forEach((k, vs) -> {
            vs.sort(null);
            double sum = 0.0;
            for (double v : vs) {sum += v;}
            averaged.put(k, sum / count);
        });
        return averaged;
    }


    /** One learning trial: an observation's emotion (null when none) and intensity, or its outcome valence. */
    record Trial(EmotionType emotion, double intensity, double valence) {}

    record NodeClassification(MindMapNode node, Map<String, Double> activations, String caseId) {
        String dominantInput() {
            return dominantOf(activations);
        }
    }

    /**
     * The input with the highest activation; among equal activations the one whose name sorts first
     * (design choice: any fixed rule will do, the point is that it is fixed). The activation maps are
     * {@code Map.copyOf} copies, whose iteration order is randomised per JVM, so a tie left to iteration
     * order sent the same experience to a different partition and attractor from one run to the next.
     */
    static String dominantOf(Map<String, Double> activations) {
        return activations.entrySet().stream()
                          .max(Map.Entry.<String, Double>comparingByValue()
                                        .thenComparing(Map.Entry.<String, Double>comparingByKey().reversed()))
                          .map(Map.Entry::getKey)
                          .orElse("");
    }


    /** Observations the node holds; a node without a count holds one. */
    static int observationCount(MindMapNode node) {
        return Math.max(1, parseInt(node.property(io.casehub.neocortex.mindmap.NodeActivity.OBSERVATION_COUNT).orElse(null), 1));
    }

    /** Observations not yet learned from. */
    static int unlearnedObservations(MindMapNode node) {
        int held = observationCount(node);
        var processed = node.property(CAPS_PROCESSED_COUNT);
        int done = processed.isPresent() ? parseInt(processed.get(), 0)
                                         : node.property("caps-processed").isPresent() ? held : 0;
        return Math.max(0, held - done);
    }

    /** The trials for the node's unlearned observations, the newest recorded observations first used. */
    static List<Trial> pendingTrialsOf(MindMapNode node) {
        int k = unlearnedObservations(node);
        if (k == 0) {return List.of();}
        List<String> recorded = new ArrayList<>();
        String raw = node.property(ExperienceConsolidationPhase.PENDING_OBSERVATIONS).orElse("");
        if (!raw.isBlank()) {recorded.addAll(List.of(raw.split(";")));}
        List<String> used = recorded.size() > k ? recorded.subList(recorded.size() - k, recorded.size()) : recorded;

        EmotionType nodeEmotion = node.property("emotion-type").map(BehavioralSynthesisPhase::emotion).orElse(null);
        double nodeIntensity = nodeEmotion != null
                ? parseDouble(node.property("emotion-intensity").orElse(null), 0.5)
                : parseDouble(node.property("graduation-score").orElse(null), 0.5);
        double nodeValence = node.pleasure() != null ? node.pleasure() : 0.0;

        List<Trial> trials = new ArrayList<>();
        for (String entry : used) {
            String[] f = entry.split("\\|", -1);
            EmotionType e = f.length > 0 && !f[0].isBlank() ? emotion(f[0]) : null;
            if (e == null) {e = nodeEmotion;}
            double intensity;
            if (e != null) {
                intensity = f.length > 1 && !f[1].isBlank() ? parseDouble(f[1], 0.5)
                          : nodeEmotion != null ? nodeIntensity : 0.5;
            } else {
                intensity = f.length > 3 && !f[3].isBlank() ? parseDouble(f[3], nodeIntensity) : nodeIntensity;
            }
            double valence = f.length > 2 && !f[2].isBlank() ? parseDouble(f[2], nodeValence) : nodeValence;
            trials.add(new Trial(e, intensity, valence));
        }
        // Observations beyond the recorded ones (bounded list, or a node from before it was kept).
        while (trials.size() < k) {
            trials.add(0, new Trial(nodeEmotion, nodeIntensity, nodeValence));
        }
        return trials;
    }

    private static EmotionType emotion(String value) {
        try {
            return EmotionType.valueOf(value.strip());
        } catch (IllegalArgumentException e) {
            return EmotionType.normalise(value).orElse(null);
        }
    }

    private static int parseInt(String v, int fallback) {
        if (v == null) {return fallback;}
        try {return Integer.parseInt(v.trim());} catch (NumberFormatException e) {return fallback;}
    }

    private static double parseDouble(String v, double fallback) {
        if (v == null) {return fallback;}
        try {return Double.parseDouble(v.trim());} catch (NumberFormatException e) {return fallback;}
    }

    private Set<String> loadExistingAttractorNodeIds(String tenantId) {
        return store.search(
            MindMapQuery.of(tenantId, 2000).withType(SubgraphTypes.BEHAVIORAL)
                    .withRequiredProperty("caps-node-id"))
            .stream()
            .map(n -> n.property("caps-node-id").orElseThrow())
            .collect(Collectors.toCollection(HashSet::new));
    }


    

    private void mergeDriveIntensities(Map<String, Double> combinedActivations,
                                       String agentId, String tenantId) {
        var cognitiveNodes = store.search(
                MindMapQuery.of(tenantId, 2000).withType(SubgraphTypes.COGNITIVE)
                        .withPropertyFilter("cognitiveKind", "drive-intensity")
                        .withPropertyFilter("agent-id", agentId));
        for (var node : cognitiveNodes) {

            String driveType = node.properties().get("drive-type");
            if (driveType == null) {continue;}

            double intensity;
            try {
                intensity = Double.parseDouble(node.properties().getOrDefault("intensity", "0.5"));
            } catch (NumberFormatException e) {intensity = 0.5;}

            List<String> targetNodes = DriveCompetitionDetector.DRIVE_CAPS_MAPPINGS.get(driveType);
            if (targetNodes != null) {
                var topo = capsEngine.topology();
                for (String nodeId : targetNodes) {
                    if (topo != null) {
                        CapsNode capsNode = topo.nodes().get(nodeId);
                        if (capsNode == null || capsNode.type() != NodeType.INPUT) continue;
                    }
                    combinedActivations.merge(nodeId, intensity, Math::max);
                }
            } else if (classifier != null) {
                String description = node.properties().get("description");
                if (description == null || description.isBlank()) {continue;}
                var classResult = classifier.classify(description,
                    addPersonalityMetadata(Map.of(), tenantId, agentId),
                    ClassificationContext.of(tenantId));
                for (var sa : classResult.activations()) {
                    double scaled = sa.confidence() * intensity;
                    combinedActivations.merge(sa.nodeId(), scaled, Math::max);
                }
            }
        }
    }

    private void mergeDissonanceActivations(Map<String, Double> combinedActivations,
                                            String agentId, String tenantId) {
        if (dissonanceActivationSource == null) {
            return;
        }

        String cacheKey = tenantId + ":" + agentId;
        var    tensions = dissonanceActivationSource.activeTensions(cacheKey);
        if (tensions == null || tensions.isEmpty()) {
            return;
        }

        for (var tension : tensions) {
            double strength = tension.strength();
            mergeActivationMap(combinedActivations, tension.capsActivationsA(), strength);
            mergeActivationMap(combinedActivations, tension.capsActivationsB(), strength);
        }
    }

    private static void mergeActivationMap(Map<String, Double> target,
                                           Map<String, Double> source, double scale) {
        if (source == null) {return;}
        for (var entry : source.entrySet()) {
            double scaled = entry.getValue() * scale;
            target.merge(entry.getKey(), scaled, Math::max);
        }
    }


    private String findOrCreateBehavioralSubgraph(String tenantId) {
        return store.listSubgraphs(tenantId).stream()
            .filter(sg -> SubgraphTypes.BEHAVIORAL.equals(sg.type()))
            .map(MindMapSubgraph::id)
            .findFirst()
            .orElseGet(() -> store.createSubgraph(
                new SubgraphInput("Behavioral", SubgraphTypes.BEHAVIORAL, null),
                tenantId));
    }


    public java.util.Optional<io.casehub.neocortex.caps.SettlingResult> lastSettlingResult(String tenantId, String agentId) {
        return java.util.Optional.ofNullable(lastSettlingResults.get(tenantId + ":" + agentId));
    }

    public Map<String, Double> lastInputActivations(String tenantId, String agentId) {
        return lastInputActivations.getOrDefault(tenantId + ":" + agentId, Map.of());
    }

    /**
     * Cattell (1971): associativeReach (Mednick 1962) modulates CAPS base alpha.
     */
    private static final io.casehub.neocortex.cognitive.index.DispositionAxes DEFAULT_DISPOSITION =
        new io.casehub.neocortex.cognitive.index.DispositionAxes(
            "collaborative", "principled", "measured", "semi-autonomous", "collaborating");

    private io.casehub.neocortex.cognitive.index.DispositionAxes resolveDispositionForAgent(
            String agentId, String tenantId) {
        if (effectiveDefaults == null) return DEFAULT_DISPOSITION;
        var defaults = effectiveDefaults.forAgentOrDefaults(tenantId, agentId);
        if (defaults.descriptor() != null && defaults.descriptor().disposition() != null) {
            return defaults.descriptor().disposition();
        }
        return DEFAULT_DISPOSITION;
    }

    private double resolveAssociativeReach(String tenantId, String agentId) {
        if (effectiveDefaults == null) {return 1.0;}
        var cap = effectiveDefaults.restingFor(tenantId, agentId).capacityConfig();
        return cap != null ? cap.associativeReachOrDefault() : 1.0;
    }

    /**
     * Cattell (1971): workingMemorySpan (Engle &amp; Kane 2004) modulates CBR EMA learning rate.
     * Returns null when no modulation is needed (no registry or full capacity).
     */
    private Double resolveEffectiveCbrLearningRate(String tenantId, String agentId) {
        if (effectiveDefaults == null) {return null;}
        var cap = effectiveDefaults.restingFor(tenantId, agentId).capacityConfig();
        if (cap == null) {return null;}
        double wmSpan = cap.workingMemorySpanOrDefault();
        if (wmSpan >= 1.0) {return null;}
        return io.casehub.neocortex.memory.cbr.CbrOutcome.DEFAULT_LEARNING_RATE * wmSpan;
    }

    static String serializeFingerprint(Map<String, Double> activations) {
        return activations.entrySet().stream()
                          .filter(e -> e.getValue() >= 0.1)
                          .sorted(Map.Entry.comparingByKey())
                          .map(e -> e.getKey() + ":" + String.format(java.util.Locale.ROOT, "%.2f", e.getValue()))
                          .collect(Collectors.joining("|"));
    }

    static String emaUpdateFingerprint(String stored, Map<String, Double> incoming, double retention) {
        Map<String, Double> current = new java.util.LinkedHashMap<>();
        if (stored != null && !stored.isEmpty()) {
            for (String part : stored.split("\\|")) {
                int colon = part.lastIndexOf(':');
                if (colon > 0 && colon < part.length() - 1) {
                    try {
                        current.put(part.substring(0, colon), Double.parseDouble(part.substring(colon + 1)));
                    } catch (NumberFormatException ignored) { }
                }
            }
        }
        Map<String, Double> updated = new java.util.LinkedHashMap<>(current);
        for (var e : current.entrySet()) {
            Double inc = incoming.get(e.getKey());
            updated.put(e.getKey(), inc != null
                                    ? e.getValue() * retention + inc * (1 - retention)
                                    : e.getValue() * retention);
        }
        for (var e : incoming.entrySet()) {
            if (!current.containsKey(e.getKey())) {
                updated.put(e.getKey(), e.getValue() * (1 - retention));
            }
        }
        updated.values().removeIf(v -> v < 0.01);
        return serializeFingerprint(updated);
    }


}
