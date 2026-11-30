package io.casehub.neocortex.cognition.regulation;

import java.util.Locale;
import io.casehub.neocortex.caps.TeachingSignals;
import io.casehub.neocortex.caps.WeightUpdateContext;
import io.casehub.neocortex.caps.AgentCapsState;
import io.casehub.neocortex.caps.CapsAttractor;
import io.casehub.neocortex.caps.CapsEngine;
import io.casehub.neocortex.cognition.appraisal.AppraisalResult;
import io.casehub.neocortex.cognition.appraisal.AppraisalTickParticipant;
import io.casehub.neocortex.cognition.coping.CopingMicroLoop;
import io.casehub.neocortex.cognition.coping.CopingState;
import io.casehub.neocortex.cognition.coping.AttentionDirectiveType;
import io.casehub.neocortex.cognition.core.CognitiveAttentionMediator;
import io.casehub.neocortex.cognition.drive.DriveAxis;
import io.casehub.neocortex.cognition.drive.DriveOrchestrator;
import io.casehub.neocortex.mindmap.AttentionBriefing;
import io.casehub.neocortex.mindmap.AttentionSignal;
import io.casehub.neocortex.mindmap.SignalCategory;
import io.casehub.neocortex.cognition.coping.PreCopingSafetyGate;
import io.casehub.neocortex.cognition.core.CognitionConfig;
import io.casehub.neocortex.cognition.core.CognitionTickContext;
import io.casehub.neocortex.cognition.core.CognitionTickParticipant;
import io.casehub.neocortex.cognition.core.CognitiveResourcePool;
import io.casehub.neocortex.cognition.goal.GoalProposalOrchestrator;
import io.casehub.neocortex.cognition.prompt.observation.RegulationTracker;
import io.casehub.neocortex.cognitive.CognitiveEmotion;
import io.casehub.neocortex.cognitive.EmotionType;
import io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults;
import io.casehub.neocortex.cognitive.index.CopingDefaults;
import io.casehub.neocortex.cognitive.index.DispositionAxes;
import io.casehub.neocortex.cognitive.index.PersonalityFacet;
import io.casehub.neocortex.cognitive.index.RegulationDefaults;
import io.casehub.neocortex.cognitive.index.RelationalSchema;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.OverlayRef;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

public class EmotionRegulationTickParticipant implements CognitionTickParticipant {

    private volatile java.time.Clock clock = java.time.Clock.systemUTC();

    /** Replaces the clock this component reads time from (system UTC by default). */
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    public java.time.Clock clock() {
        return clock;
    }

    private static final Logger LOG = Logger.getLogger(EmotionRegulationTickParticipant.class.getName());

    private final           AppraisalTickParticipant         appraisalParticipant;
    private final           CognitionConfig                  config;
    private final @Nullable EmotionRegulationGenerationPhase generationPhase;
    private final @Nullable MindMapStore                     mindMapStore;
    private final @Nullable String                           cognitiveSubgraphId;
    private final @Nullable CognitiveResourcePool            cognitiveResourcePool;
    private final           RegulationMonitor                regulationMonitor;
    private final @Nullable RegulationStrategyPredictor      strategyPredictor;
    private final @Nullable EffectiveCognitiveDefaults        effectiveDefaults;
    private final @Nullable CognitiveLoadEstimator           loadEstimator;
    private final @Nullable CapsEngine                       capsEngine;
    private final @Nullable RegulationCascadeConfig          cascadeConfig;
    private final @Nullable RegulationTracker                regulationTracker;
    private final @Nullable CopingMicroLoop copingMicroLoop;
    private final @Nullable GoalProposalOrchestrator goalOrchestrator;
    private final @Nullable DriveOrchestrator driveOrchestrator;
    private final @Nullable CognitiveAttentionMediator attentionMediator;
    private final io.casehub.neocortex.cognition.mood.@Nullable MoodOrchestrator moodOrchestrator;


    private final ConcurrentHashMap<String, StrategyFailureSignal> failureSignals = new ConcurrentHashMap<>();
    private volatile io.casehub.neocortex.cognition.interaction.@Nullable InteractionDynamics interactionDynamics;

    /**
     * Accumulated irritation loads regulation: it takes part of the resource regulation would
     * use (less effort, earlier safety gate), lowers suppression capacity, and lets more of a
     * suppressed emotion through. Off unless the interaction-dynamics flag is on.
     */
    public void setInteractionDynamics(io.casehub.neocortex.cognition.interaction.@Nullable InteractionDynamics dynamics) {
        this.interactionDynamics = dynamics;
    }

    private volatile io.casehub.neocortex.cognition.social.@Nullable SocialBeliefs socialBeliefs;

    /**
     * Lets the agent's social position reach regulation: being suspected and being betrayed
     * as situation inputs, and trust earned by what a person has done in place of the standing
     * trust in the relationship. Off unless the social-inference flag is on.
     */
    public void setSocialBeliefs(io.casehub.neocortex.cognition.social.@Nullable SocialBeliefs socialBeliefs) {
        this.socialBeliefs = socialBeliefs;
    }

    /** Effective irritation toward the current partner, 0 when the dynamics are off. */
    double temper(CognitionTickContext context) {
        var dynamics = this.interactionDynamics;
        if (dynamics == null || !config.interactionDynamicsEnabled()) {return 0.0;}
        double t = dynamics.temper(context.agentId(), context.tenantId(), context.targetAgentId());
        return Double.isFinite(t) ? Math.max(0.0, Math.min(1.0, t)) : 0.0;
    }

    /** Depletion as regulation feels it: the pool's depletion with irritation taking part of what is left. */
    public double effectiveDepletion(double depletion, double temper) {
        var dynamics = this.interactionDynamics;
        if (dynamics == null || temper <= 0) {return depletion;}
        return 1.0 - (1.0 - depletion) * (1.0 - dynamics.config().regulationTemperLoad() * temper);
    }

    // Bosse et al. 2010 — homeostatic baseline intensity (ERL_norm = 0.25 on [0,2], normalized to 0.3 on [0,1])
    static final double BASELINE_INTENSITY = 0.3;
    // Bosse et al. 2010 — maximum possible discrepancy from baseline
    static final double D_MAX = 1.0 - BASELINE_INTENSITY;
    // Default willingness to regulate (α_n in Bosse). The same for every agent: a design choice. The earlier note here
    // ("high neuroticism → higher α") had no source and the reading found points the other way: high neuroticism goes
    // with less repair of negative mood (Ng & Diener 2009, abstract-level), and high trait anger with less effortful
    // control of hostile thoughts (Wilkowski & Robinson 2008, abstract). Not implemented: the trace of finding 22
    // showed regulation is not what orders the profiles (longitudinal audit, "findings 22 and 23").
    static final double DEFAULT_ALPHA = 0.5;
    /**
     * How far an emotion is above the intensity regulation is trying to bring it to. In Bosse,
     * Pontier & Treur (2010) the discrepancy is signed (the desired level is pursued from both
     * sides); here only the excess counts: regulation turns a felt emotion down, and an emotion
     * that has already faded below the target needs no effort. Using the absolute value made a
     * habituated, nearly gone emotion count as a discrepancy, so effort rose as the emotion
     * faded. One-sided discrepancy is a design choice; the baseline 0.3 is from Bosse et al.
     */
    public static double discrepancy(double intensity) {
        return Double.isFinite(intensity) ? Math.max(0.0, intensity - BASELINE_INTENSITY) : 0.0;
    }

    /** Regulation effort for an emotion of this intensity at this depletion: α·d/d_max, α = 0.5(1 − depletion). */
    public static double effort(double intensity, double depletion) {
        return DEFAULT_ALPHA * (1.0 - depletion) * discrepancy(intensity) / D_MAX;
    }

    // Noise floor: skip regulation when effort is negligible (cost optimization, not a theoretical gate)
    static final double EFFORT_NOISE_FLOOR = 0.01;
    static final double SAFETY_FATIGUE_THRESHOLD = 0.7;
    // Distraction is preferred over reappraisal at high intensity (Sheppes et al. 2011; modelled by Petter et al. 2025).
    // The 0.75 value is a design choice.
    static final double SAFETY_INTENSITY_THRESHOLD = 0.75;
    static final double REGULATION_CONTRIBUTION_RATE = 0.15;

    private static final int HISTORY_LIMIT = 5;

    private final ConcurrentHashMap<String, EmotionRegulationResult> results = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> historySubgraphByTenant = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, CopingState> copingStates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, SettledSituation> settledSituations = new ConcurrentHashMap<>();

    /**
     * The CAPS network's response to the situation of one fresh appraisal.
     *
     * @param appraisal   the appraisal it was settled for (identity marks the tick)
     * @param state       the agent's CAPS state it was settled with
     * @param inputs      the situation and social-context inputs
     * @param activations settled activation of every node
     * @param rest        what the same state settles to with no input
     * @param attractors  the settling result's attractors
     */
    public record SettledSituation(AppraisalResult appraisal, AgentCapsState state, Map<String, Double> inputs,
                                   Map<String, Double> activations, Map<String, Double> rest,
                                   List<CapsAttractor> attractors,
                                   int iterations, String convergenceType, double saturationRatio) {}

    private @Nullable SettledSituation settleSituation(CognitionTickContext context, AppraisalResult appraisal) {
        var key = context.agentId() + ":" + context.tenantId();
        settledSituations.remove(key);
        if (capsEngine == null) {return null;}
        var state = capsEngine.loadState(context.tenantId(), context.agentId());
        if (state == null) {return null;}
        var inputs = assembleSocialContextInputs(context);
        var settled = capsEngine.settle(state, inputs);
        var rest = capsEngine.settle(state, Map.of()).activations();
        var result = new SettledSituation(appraisal, state, inputs,
                                          settled.activations() == null ? Map.of() : settled.activations(),
                                          rest == null ? Map.of() : rest,
                                          settled.attractors() == null ? List.of() : settled.attractors(),
                                          settled.iterations(),
                                          settled.convergence() != null ? settled.convergence().name() : "UNKNOWN",
                                          settled.saturationRatio());
        settledSituations.put(key, result);
        return result;
    }

    /**
     * The network's settled response to the situation appraised on this tick, if it has been
     * settled; empty on a tick without a fresh appraisal (a settled state is of its moment).
     */
    public Optional<SettledSituation> settledSituation(String agentId, String tenantId) {
        var cached = settledSituations.get(agentId + ":" + tenantId);
        if (cached == null) {return Optional.empty();}
        var fresh = appraisalParticipant.freshResult(agentId, tenantId).orElse(null);
        return fresh == cached.appraisal() ? Optional.of(cached) : Optional.empty();
    }

    /**
     * Strength of each regulation output the cascade can choose (one named by
     * {@link EmotionRegulationStrategy}): settled activation above the no-input activation, as an
     * attractor's strength is measured (§4.3), including outputs below the attractor margin.
     */
    Map<String, Double> regulationStrengths(SettledSituation s) {
        var strengths = new java.util.TreeMap<String, Double>();
        var topology = capsEngine != null ? capsEngine.topology() : null;
        if (topology != null && topology.nodes() != null) {
            for (var node : topology.nodes().values()) {
                if (node.type() != io.casehub.neocortex.caps.NodeType.OUTPUT || !"regulation".equals(node.category())) {
                    continue;
                }
                if (!isStrategy(node.id())) {continue;}
                strengths.put(node.id(), s.activations().getOrDefault(node.id(), 0.0)
                                         - s.rest().getOrDefault(node.id(), 0.0));
            }
        }
        for (var a : s.attractors()) {
            if ("regulation".equals(a.category()) && isStrategy(a.nodeId())) {
                strengths.put(a.nodeId(), a.strength());
            }
        }
        return strengths;
    }

    private static boolean isStrategy(String nodeId) {
        try {
            EmotionRegulationStrategy.valueOf(nodeId.toUpperCase(Locale.ROOT));
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    public EmotionRegulationTickParticipant(AppraisalTickParticipant appraisalParticipant,
                                            CognitionConfig config) {
        this(appraisalParticipant, config, null, null, null, null, null, null, null, null);
    }

    public EmotionRegulationTickParticipant(AppraisalTickParticipant appraisalParticipant,
                                            CognitionConfig config,
                                            @Nullable EmotionRegulationGenerationPhase generationPhase) {
        this(appraisalParticipant, config, generationPhase, null, null, null, null, null, null, null);
    }

    public EmotionRegulationTickParticipant(AppraisalTickParticipant appraisalParticipant,
                                            CognitionConfig config,
                                            @Nullable EmotionRegulationGenerationPhase generationPhase,
                                            @Nullable MindMapStore mindMapStore,
                                            @Nullable String cognitiveSubgraphId) {
        this(appraisalParticipant, config, generationPhase, mindMapStore, cognitiveSubgraphId, null, null, null, null, null);
    }

    public EmotionRegulationTickParticipant(AppraisalTickParticipant appraisalParticipant,
                                            CognitionConfig config,
                                            @Nullable EmotionRegulationGenerationPhase generationPhase,
                                            @Nullable MindMapStore mindMapStore,
                                            @Nullable String cognitiveSubgraphId,
                                            @Nullable EffectiveCognitiveDefaults effectiveDefaults,
                                            @Nullable CognitiveLoadEstimator loadEstimator) {
        this(appraisalParticipant, config, generationPhase, mindMapStore, cognitiveSubgraphId,
             effectiveDefaults, loadEstimator, null, null, null);
    }

    public EmotionRegulationTickParticipant(AppraisalTickParticipant appraisalParticipant,
                                            CognitionConfig config,
                                            @Nullable EmotionRegulationGenerationPhase generationPhase,
                                            @Nullable MindMapStore mindMapStore,
                                            @Nullable String cognitiveSubgraphId,
                                            @Nullable EffectiveCognitiveDefaults effectiveDefaults,
                                            @Nullable CognitiveLoadEstimator loadEstimator,
                                            @Nullable CapsEngine capsEngine,
                                            @Nullable RegulationCascadeConfig cascadeConfig) {
        this(appraisalParticipant, config, generationPhase, mindMapStore, cognitiveSubgraphId,
             effectiveDefaults, loadEstimator, capsEngine, cascadeConfig, null);
    }

    public EmotionRegulationTickParticipant(AppraisalTickParticipant appraisalParticipant,
                                            CognitionConfig config,
                                            @Nullable EmotionRegulationGenerationPhase generationPhase,
                                            @Nullable MindMapStore mindMapStore,
                                            @Nullable String cognitiveSubgraphId,
                                            @Nullable EffectiveCognitiveDefaults effectiveDefaults,
                                            @Nullable CognitiveLoadEstimator loadEstimator,
                                            @Nullable CapsEngine capsEngine,
                                            @Nullable RegulationCascadeConfig cascadeConfig,
                                            @Nullable RegulationTracker regulationTracker) {
        this(appraisalParticipant, config, generationPhase, mindMapStore, cognitiveSubgraphId,
             effectiveDefaults, loadEstimator, capsEngine, cascadeConfig, regulationTracker, null, null);
    }

    public EmotionRegulationTickParticipant(AppraisalTickParticipant appraisalParticipant,
                                            CognitionConfig config,
                                            @Nullable EmotionRegulationGenerationPhase generationPhase,
                                            @Nullable MindMapStore mindMapStore,
                                            @Nullable String cognitiveSubgraphId,
                                            @Nullable EffectiveCognitiveDefaults effectiveDefaults,
                                            @Nullable CognitiveLoadEstimator loadEstimator,
                                            @Nullable CapsEngine capsEngine,
                                            @Nullable RegulationCascadeConfig cascadeConfig,
                                            @Nullable RegulationTracker regulationTracker,
                                            @Nullable CopingMicroLoop copingMicroLoop) {
        this(appraisalParticipant, config, generationPhase, mindMapStore, cognitiveSubgraphId,
             effectiveDefaults, loadEstimator, capsEngine, cascadeConfig, regulationTracker,
             copingMicroLoop, null);
    }

    public EmotionRegulationTickParticipant(AppraisalTickParticipant appraisalParticipant,
                                            CognitionConfig config,
                                            @Nullable EmotionRegulationGenerationPhase generationPhase,
                                            @Nullable MindMapStore mindMapStore,
                                            @Nullable String cognitiveSubgraphId,
                                            @Nullable EffectiveCognitiveDefaults effectiveDefaults,
                                            @Nullable CognitiveLoadEstimator loadEstimator,
                                            @Nullable CapsEngine capsEngine,
                                            @Nullable RegulationCascadeConfig cascadeConfig,
                                            @Nullable RegulationTracker regulationTracker,
                                            @Nullable CopingMicroLoop copingMicroLoop,
                                            @Nullable GoalProposalOrchestrator goalOrchestrator) {
        this(appraisalParticipant, config, generationPhase, mindMapStore, cognitiveSubgraphId,
             effectiveDefaults, loadEstimator, capsEngine, cascadeConfig, regulationTracker,
             copingMicroLoop, goalOrchestrator, null, null, null, null);
    }

    public EmotionRegulationTickParticipant(AppraisalTickParticipant appraisalParticipant,
                                            CognitionConfig config,
                                            @Nullable EmotionRegulationGenerationPhase generationPhase,
                                            @Nullable MindMapStore mindMapStore,
                                            @Nullable String cognitiveSubgraphId,
                                            @Nullable EffectiveCognitiveDefaults effectiveDefaults,
                                            @Nullable CognitiveLoadEstimator loadEstimator,
                                            @Nullable CapsEngine capsEngine,
                                            @Nullable RegulationCascadeConfig cascadeConfig,
                                            @Nullable RegulationTracker regulationTracker,
                                            @Nullable CopingMicroLoop copingMicroLoop,
                                            @Nullable GoalProposalOrchestrator goalOrchestrator,
                                            @Nullable DriveOrchestrator driveOrchestrator,
                                            @Nullable CognitiveAttentionMediator attentionMediator,
                                            @Nullable CognitiveResourcePool cognitiveResourcePool,
                                            io.casehub.neocortex.cognition.mood.@Nullable MoodOrchestrator moodOrchestrator) {
        this.appraisalParticipant  = appraisalParticipant;
        this.config                = config;
        this.generationPhase       = generationPhase;
        this.mindMapStore          = mindMapStore;
        this.cognitiveSubgraphId   = cognitiveSubgraphId;
        this.cognitiveResourcePool = cognitiveResourcePool;
        this.regulationMonitor     = new RegulationMonitor();
        this.effectiveDefaults      = effectiveDefaults;
        this.loadEstimator         = loadEstimator;
        this.strategyPredictor     = (effectiveDefaults != null) ? new RegulationStrategyPredictor() : null;
        this.capsEngine            = capsEngine;
        this.cascadeConfig         = capsEngine != null && cascadeConfig == null
                                     ? RegulationCascadeConfig.defaults() : cascadeConfig;
        this.regulationTracker     = regulationTracker;
        this.copingMicroLoop       = copingMicroLoop;
        this.goalOrchestrator      = goalOrchestrator;
        this.driveOrchestrator     = driveOrchestrator;
        this.attentionMediator     = attentionMediator;
        this.moodOrchestrator      = moodOrchestrator;
    }


    @Override
    public void tick(CognitionTickContext context) {
        if (!config.regulationEnabled() || !config.appraisalEnabled()) {return;}

        // Regulate only what this tick appraised. On a tick with nothing new, the previous
        // appraisal and its regulation are still held for display; acting on the appraisal
        // again would spend effort and teach the network a second time for one event.
        var appraisal = appraisalParticipant.freshResult(
                context.agentId(), context.tenantId());
        if (appraisal.isEmpty()) {return;}

        // A regulation is of the emotion appraised when it ran. This tick appraised something
        // new, so the earlier regulation no longer describes the current state; it is replaced
        // below if this appraisal is regulated, and otherwise there is none (FINDING 24: a
        // regulation of an insult was still current, and fed a goal, after later neutral remarks).
        results.remove(context.agentId() + ":" + context.tenantId());

        if (appraisal.get().emotions().isEmpty()) {return;}

        // The network's response to this situation, settled once per fresh appraisal whether or
        // not regulation then acts: the CAPS cascade below and the situational-personality
        // detector (CAPS mediating evidence) both read it.
        var settledSituation = settleSituation(context, appraisal.get());

        // Normal regulation: non-positive-valence emotions drive maxDiscrepancy
        // Purely positive emotions skip regulation unless they hit the safety gate (intensity > 0.75)
        double maxDiscrepancy = appraisal.get().emotions().stream()
                                         .filter(e -> e.pad().pleasure() <= 0
                                                      || e.intensity() > SAFETY_INTENSITY_THRESHOLD)
                                         .mapToDouble(e -> discrepancy(e.intensity()))
                                         .max().orElse(0.0);
        if (maxDiscrepancy == 0.0) {return;}

        // Bosse et al. 2010: regulation effort v_n = α_n × d / d_max (proportional to discrepancy)
        double poolDepletion = cognitiveResourcePool != null
                ? cognitiveResourcePool.currentDepletion(context.agentId(), context.tenantId()) : 0.0;
        double temper = temper(context);
        double depletion = effectiveDepletion(poolDepletion, temper);
        double alpha = DEFAULT_ALPHA * (1.0 - depletion);
        double regulationEffort = alpha * maxDiscrepancy / D_MAX;

        if (regulationEffort < EFFORT_NOISE_FLOOR) {
            // Nothing to regulate. The pool recovers with time by itself.
            return;
        }

        double currentFatigue = depletion;
        var    pendingSignal  = failureSignals.remove(context.agentId() + ":" + context.tenantId());

        if (generationPhase == null) {return;}

        var peakEmotion = appraisal.get().emotions().stream()
                                   .max(java.util.Comparator.comparingDouble(e -> e.intensity()))
                                   .orElse(null);

        // Coping takes the episode when it finds something to work on. When it does not (the
        // emotion is below its opportunity threshold) ordinary regulation still applies;
        // otherwise turning coping on would switch regulation off for moderate emotions.
        if (config.copingEnabled() && copingMicroLoop != null
            && tickCopingPath(context, appraisal.get(), regulationEffort, currentFatigue, peakEmotion, pendingSignal)) {
            return;
        }

        EmotionRegulationStrategy                            pinnedStrategy       = null;
        String                                               strategySource       = "LLM";
        io.casehub.neocortex.cognitive.index.DispositionAxes axes                 = null;
        Map<String, Double>                                  capsInputActivations = null;
        AgentCapsState                                       capsState            = null;

        // Layer 1: Safety hard gate — resource or intensity override
        if (peakEmotion != null && (currentFatigue > SAFETY_FATIGUE_THRESHOLD
                                    || peakEmotion.intensity() > SAFETY_INTENSITY_THRESHOLD)) {
            pinnedStrategy = EmotionRegulationStrategy.ATTENTIONAL_DEPLOYMENT;
            strategySource = "SAFETY_GATE";
            var intensity = peakEmotion.intensity();
            LOG.fine(() -> String.format("safety hard gate: agent=%s → AD (fatigue=%.2f intensity=%.2f)",
                                         context.agentId(), currentFatigue, intensity));
        }

        // Layer 2: CAPS settling — once the network engages a regulation output, it chooses among
        // the regulation outputs in proportion to their learned strength (RegulationChoice).
        if (pinnedStrategy == null && settledSituation != null && cascadeConfig != null) {
            capsState            = settledSituation.state();
            capsInputActivations = settledSituation.inputs();
            var strengths = regulationStrengths(settledSituation);
            double top = strengths.values().stream().mapToDouble(Double::doubleValue).max().orElse(0.0);
            if (top >= cascadeConfig.regulationConfidenceThreshold()) {
                double u = RegulationChoice.draw(context.agentId(), context.tenantId(), capsState.generation());
                String chosen = RegulationChoice.choose(strengths, cascadeConfig.regulationChoiceTemperature(), u);
                if (chosen != null) {
                    pinnedStrategy = EmotionRegulationStrategy.valueOf(chosen.toUpperCase(Locale.ROOT));
                    strategySource = "CAPS";
                    var pinned = pinnedStrategy;
                    LOG.fine(() -> String.format("CAPS cascade: agent=%s → %s (strengths=%s)",
                                                 context.agentId(), pinned, strengths));
                }
            }
        }

        // Layer 3: Predictor fallback
        if (pinnedStrategy == null && strategyPredictor != null && effectiveDefaults != null && pendingSignal == null) {
            pinnedStrategy = tryPredictStrategy(context, appraisal.get(), currentFatigue, temper);
            if (pinnedStrategy != null) {
                strategySource = "PREDICTOR";
                var pinned = pinnedStrategy;
                LOG.fine(() -> String.format("regulation predictor: agent=%s strategy=%s (pinned)",
                                             context.agentId(), pinned));
            } else {
                LOG.fine(() -> String.format("regulation predictor: agent=%s fell-through → LLM",
                                             context.agentId()));
                var defaults = effectiveDefaults.forAgent(context.tenantId(), context.agentId());
                if (defaults != null && defaults.descriptor() != null) {
                    axes = defaults.descriptor().disposition();
                }
            }
        }

        var dominantType = peakEmotion != null ? peakEmotion.type() : null;
        var history = (mindMapStore != null)
                      ? EmotionRegulationMindMapAdapter.loadHistory(
                mindMapStore, context.agentId(), context.tenantId(), HISTORY_LIMIT)
                      : List.<EmotionRegulationResult>of();
        RegulationDefaults rd           = null;
        ShameContext       shameContext = null;
        if (effectiveDefaults != null) {
            var defs = effectiveDefaults.forAgent(context.tenantId(), context.agentId());
            if (defs != null) {
                rd = defs.regulationDefaults();
            }
        }
        if (dominantType != null && RegulationStrategyPredictor.emotionCategory(dominantType)
                                    == RegulationStrategyPredictor.EmotionCategory.SELF_CONSCIOUS) {
            shameContext = assembleShameContext(context, history);
            if (shameContext != null && shameContext.isSurfaceLevel()) {
                pinnedStrategy = EmotionRegulationStrategy.RESPONSE_MODULATION;
                strategySource = "SHAME_CONTEXT";
            }
        }

        Map<String, RegulationTracker.TrajectoryResult> distressTrajectories = assembleDistressTrajectories(context);

        var result = generationPhase.generate(context, appraisal.get(), history,
                                              regulationEffort, currentFatigue, pendingSignal, pinnedStrategy,
                                              axes, dominantType, rd, shameContext, null, distressTrajectories);
        result = handleRegulationResult(context, appraisal.get(), result, regulationEffort, dominantType, strategySource);

        // CAPS learning: in this social context, the strategy that was used worked to this degree.
        if (result != null && capsEngine != null && capsState != null && capsInputActivations != null) {
            learnAndSave(context, capsInputActivations, result.strategy().name(), result);
        }
    }

    /** @return true when coping handled the episode; false when it had nothing to act on */
    private boolean tickCopingPath(CognitionTickContext context,
                                AppraisalResult appraisal,
                                double regulationEffort, double currentFatigue,
                                @Nullable CognitiveEmotion peakEmotion,
                                @Nullable StrategyFailureSignal pendingSignal) {
        var safetyGate = new PreCopingSafetyGate();
        if (generationPhase != null && safetyGate.shouldSkipCoping(currentFatigue, appraisal.emotions())) {
            LOG.fine(() -> String.format("pre-coping safety gate: agent=%s → AD (fatigue=%.2f)",
                                         context.agentId(), currentFatigue));
            var history = (mindMapStore != null)
                          ? EmotionRegulationMindMapAdapter.loadHistory(
                    mindMapStore, context.agentId(), context.tenantId(), HISTORY_LIMIT)
                          : List.<EmotionRegulationResult>of();
            var result = generationPhase.generate(context, appraisal, history,
                                                  regulationEffort, currentFatigue, pendingSignal,
                                                  EmotionRegulationStrategy.ATTENTIONAL_DEPLOYMENT);
            handleRegulationResult(context, appraisal, result, regulationEffort,
                                   peakEmotion != null ? peakEmotion.type() : null, "SAFETY_GATE");
            return true;
        }

        var appraisalContext = appraisalParticipant.currentContext(context.agentId(), context.tenantId());
        if (appraisalContext.isEmpty()) {
            LOG.fine(() -> "Coping path: no AppraisalContext available for agent=" + context.agentId());
            return false;
        }

        CopingDefaults  copingDefaults = null;
        DispositionAxes axes           = null;
        if (effectiveDefaults != null) {
            var defs = effectiveDefaults.forAgent(context.tenantId(), context.agentId());
            if (defs != null) {
                copingDefaults = defs.copingDefaults();
                if (defs.descriptor() != null) {
                    axes = defs.descriptor().disposition();
                }
            }
        }

        CognitiveLoadLevel loadLevel = (loadEstimator != null)
                                       ? loadEstimator.estimate(context.agentId(), context.tenantId()).level()
                                       : null;

        var settled = settledSituations.get(context.agentId() + ":" + context.tenantId());
        List<CapsAttractor> attractors = settled != null ? settled.attractors() : List.of();

        var copingState = copingMicroLoop.execute(
                appraisalContext.get(), appraisal, copingDefaults, axes, loadLevel,
                context.tenantId(), attractors);

        if (copingState == null || copingState.strategiesAttempted().isEmpty()) {
            LOG.fine(() -> "Coping micro-loop produced no strategies for agent=" + context.agentId());
            return false;
        }

        var                     lastAttempt    = copingState.strategiesAttempted().get(copingState.strategiesAttempted().size() - 1);
        var                     copingStrategy = lastAttempt.strategy();
        EmotionRegulationResult result         = null;

        if (copingStrategy.isRegulationRouted()) {
            var regulationTarget = copingStrategy.regulationStrategy().orElseThrow();
            LOG.fine(() -> String.format("coping → regulation: agent=%s coping=%s → %s",
                                         context.agentId(), copingStrategy, regulationTarget));

            var history = (mindMapStore != null)
                          ? EmotionRegulationMindMapAdapter.loadHistory(
                    mindMapStore, context.agentId(), context.tenantId(), HISTORY_LIMIT)
                          : List.<EmotionRegulationResult>of();
            result = generationPhase.generateForCoping(context, appraisal, history,
                                                       regulationEffort, currentFatigue, copingStrategy, regulationTarget,
                                                       copingState.interpretationNarrative());
            result = handleRegulationResult(context, appraisal, result, regulationEffort,
                                            peakEmotion != null ? peakEmotion.type() : null,
                                            "COPING:" + copingStrategy.name());
        } else {
            LOG.fine(() -> String.format("coping → direct effect: agent=%s coping=%s (no regulation)",
                                         context.agentId(), copingStrategy));
            applyDirectCopingOutcome(context, appraisal, copingState, peakEmotion, copingStrategy.name(), regulationEffort);
        }
        copingStates.put(context.agentId() + ":" + context.tenantId(), copingState);

        // CAPS learning on the coping strategy that was used (not the regulation attractor)
        if (capsEngine != null && result != null && settled != null) {
            String copingNode = copingStrategy == io.casehub.neocortex.cognition.coping.CopingStrategy.ACCEPTANCE
                                ? "coping_acceptance" : copingStrategy.name();
            learnAndSave(context, settled.inputs(), copingNode, result);
        }

        // Dispatch accumulated effects from CopingState
        double peakIntensity = peakEmotion != null ? peakEmotion.intensity() : 0.5;
        dispatchCopingEffects(context, copingState, peakIntensity);
        return true;
    }

    /**
     * Applies a regulation outcome: stores it, replaces the felt-state wording, charges the
     * resource pool, records history, and shifts mood by the change in the regulated emotion
     * (Gross 1998: regulation alters the emotion itself, so mood must follow whichever path
     * produced it).
     *
     * @return the result that was applied, or null when there was none or it was discarded
     */
    private @Nullable EmotionRegulationResult handleRegulationResult(CognitionTickContext context,
                                        AppraisalResult appraisal,
                                        @Nullable EmotionRegulationResult result,
                                        double regulationEffort,
                                        @Nullable EmotionType dominantType,
                                        String strategySource) {
        if (result != null && result.isSocialStrategy() && result.targetAgentId() != null) {
            var regCtx = context.regulationContext();
            if (regCtx == null || regCtx.interactingAgents() == null
                || !regCtx.interactingAgents().contains(result.targetAgentId())) {
                var discarded = result;
                LOG.fine(() -> "Discarding social regulation result — targetAgentId '"
                               + discarded.targetAgentId() + "' not in interactingAgents");
                result = null;
            }
        }
        if (result != null) {
            result = leakThroughSuppression(context, result);
            String key = context.agentId() + ":" + context.tenantId();
            results.put(key, result);
            if (result.narrative() != null && !result.narrative().isBlank()) {
                appraisalParticipant.setRegulatedNarrative(
                        context.agentId(), context.tenantId(), result.narrative());
            }
            if (cognitiveResourcePool != null) {
                cognitiveResourcePool.recordEffort(context.agentId(), context.tenantId(),
                                                   regulationEffort * REGULATION_CONTRIBUTION_RATE);
            }
            var signal = regulationMonitor.record(context.agentId(), context.tenantId(), result);
            if (signal != null) {
                failureSignals.put(key, signal);
            }
            String historySubgraphId = historySubgraphId(context.tenantId());
            if (historySubgraphId != null) {
                EmotionRegulationMindMapAdapter.write(
                        mindMapStore, context.agentId(), context.tenantId(),
                        historySubgraphId, result,
                        dominantType != null ? dominantType.name() : null,
                        context.regulationContext(), strategySource, clock.instant());
            }
            if (moodOrchestrator != null && dominantType != null) {
                // The change regulation makes to the appraisal's own mood signal (the centre of
                // its emotions), so that it is on the scale of what the appraisal added.
                var shift = io.casehub.neocortex.cognition.mood.EmotionCentre.shiftWhenRegulated(
                        appraisal.emotions(), dominantType, result.regulatedIntensity());
                if (shift[0] != 0.0 || shift[1] != 0.0 || shift[2] != 0.0) {
                    moodOrchestrator.record(new io.casehub.neocortex.cognition.mood.MoodSignal.RegulatedShift(
                            shift[0], shift[1], shift[2],
                            result.strategy().name(), dominantType), context.agentId(), context.tenantId());
                }
            }
        } else {
        }
        return result;
    }

    /**
     * Holding an emotion in works less well when irritation has built up: response modulation
     * loses part of its effectiveness in proportion to the irritation, and the regulated
     * intensity is recomputed from what is left. Other strategies are unchanged.
     */
    EmotionRegulationResult leakThroughSuppression(CognitionTickContext context, EmotionRegulationResult result) {
        if (result.strategy() != EmotionRegulationStrategy.RESPONSE_MODULATION || interactionDynamics == null) {
            return result;
        }
        double temper = temper(context);
        if (temper <= 0) {return result;}
        double factor = 1.0 - interactionDynamics.config().suppressionLeak() * temper;
        double effectiveness = result.effectiveness() * factor;
        double peak = result.peakOriginalIntensity();
        double reduced = peak - result.regulatedIntensity();
        double regulated = Math.max(0.0, Math.min(1.0, peak - reduced * factor));
        return new EmotionRegulationResult(result.strategy(), result.targetEmotions(), result.targetDrives(),
                                           peak, regulated, effectiveness, result.narrative(),
                                           result.regulationAxis(), result.environmentalDirective(),
                                           result.targetAgentId());
    }

    private void dispatchCopingEffects(CognitionTickContext context, CopingState copingState,
                                       double peakIntensity) {
        if (goalOrchestrator != null) {
            for (var op : copingState.goalOperations()) {
                switch (op.type()) {
                    case CREATE -> {
                        var strategies = copingState.strategiesAttempted();
                        var strategyName = strategies.isEmpty()
                                ? "unknown"
                                : strategies.get(strategies.size() - 1).strategy().name();
                        var proposal = new io.casehub.neocortex.cognition.goal.DriveGoalProposal(
                                op.axis(), op.goalName(), op.goalDescription(),
                                op.formationReason(), peakIntensity, null,
                                Map.of("source", "coping", "copingStrategy", strategyName));
                        goalOrchestrator.appendGoals(context.agentId(), context.tenantId(), List.of(proposal));
                    }
                    case DROP -> goalOrchestrator.requestAbandonment(
                            context.agentId(), context.tenantId(), op.goalName(), op.formationReason());
                    case DEFER -> goalOrchestrator.requestDemotion(
                            context.agentId(), context.tenantId(), op.goalName(),
                            io.casehub.eidos.api.GoalPriority.SECONDARY, op.formationReason());
                }
            }
        }

        if (driveOrchestrator != null && !copingState.driveModulations().isEmpty()) {
            var modMap = new HashMap<DriveAxis, Double>();
            for (var mod : copingState.driveModulations()) {
                modMap.merge(mod.axis(), mod.intensityDelta(), Double::sum);
            }
            driveOrchestrator.recordAppraisalModulation(context.agentId(), context.tenantId(), modMap);
        }

        if (attentionMediator != null && !copingState.attentionDirectives().isEmpty()) {
            var signals = new java.util.ArrayList<AttentionSignal>();
            for (var dir : copingState.attentionDirectives()) {
                var category = dir.type() == AttentionDirectiveType.FOCUS
                               ? SignalCategory.COPING_FOCUS
                               : SignalCategory.COPING_SUPPRESS;
                signals.add(new AttentionSignal(
                        context.agentId(), context.tenantId(), category,
                        dir.target(), dir.target(), 0.8, dir.reason()));
            }
            var briefing = new AttentionBriefing(
                    context.agentId(), context.tenantId(), signals, 0.0, clock.instant());
            attentionMediator.queueBriefing(briefing);
        }
    }


    private @Nullable EmotionRegulationStrategy tryPredictStrategy(
            CognitionTickContext context,
            AppraisalResult appraisal,
            double currentFatigue,
            double temper) {
        var defaults = effectiveDefaults.forAgent(context.tenantId(), context.agentId());
        if (defaults == null || defaults.descriptor() == null) {return null;}
        var axes = defaults.descriptor().disposition();
        if (axes == null) {return null;}
        var rd = defaults.regulationDefaults();

        var peakEmotion = appraisal.emotions().stream()
                                   .max(java.util.Comparator.comparingDouble(e -> e.intensity()))
                                   .orElse(null);
        if (peakEmotion == null) {return null;}

        List<RegulationOutcome> recentOutcomes = List.of();
        if (rd != null && mindMapStore != null) {
            recentOutcomes = EmotionRegulationMindMapAdapter.loadOutcomes(
                    mindMapStore, context.agentId(), context.tenantId(), peakEmotion.type(),
                    RegulationCapacityModulator.PRIOR_FEEDBACK_WINDOW, clock.instant());
            var emotionOutcomes = recentOutcomes.subList(0, Math.min(HISTORY_LIMIT, recentOutcomes.size()));
            rd = RegulationCapacityModulator.modulate(rd, emotionOutcomes, clock.instant());
        }
        final var feedback = recentOutcomes;
        if (rd != null && temper > 0 && interactionDynamics != null) {
            rd = new RegulationDefaults(rd.reappraisalCapacity(),
                                        rd.suppressionCapacity() * (1.0 - interactionDynamics.config().suppressionLeak() * temper),
                                        rd.redirectTendency(), rd.socialRegulationTendency());
        }

        CognitiveLoadLevel loadLevel = (loadEstimator != null)
                                       ? loadEstimator.estimate(context.agentId(), context.tenantId()).level()
                                       : null;

        var prediction = strategyPredictor.predict(
                rd, axes, peakEmotion.type(), peakEmotion.intensity(), currentFatigue, loadLevel);

        if (LOG.isLoggable(java.util.logging.Level.FINE)) {
            if (prediction.isPresent()) {
                LOG.fine(String.format("regulation predictor detail: agent=%s emotion=%s intensity=%.2f → %s (confidence=%.2f)",
                                       context.agentId(), peakEmotion.type(), peakEmotion.intensity(),
                                       prediction.get().strategy(), prediction.get().confidence()));
            } else {
                LOG.fine(String.format("regulation predictor detail: agent=%s emotion=%s intensity=%.2f → fell-through (personality=%s/%s/%s/%s/%s)",
                                       context.agentId(), peakEmotion.type(), peakEmotion.intensity(),
                                       axes.socialOrient(), axes.ruleFollowing(), axes.riskAppetite(),
                                       axes.autonomy(), axes.conflictMode()));
            }
        }

        var predicted = prediction.map(RegulationPrediction::strategy).orElse(null);
        if (predicted != null && RegulationCapacityModulator.yieldsToFeedback(feedback, predicted)) {
            LOG.fine(() -> String.format("regulation predictor: agent=%s %s keeps failing for %s → not pinned",
                                         context.agentId(), predicted, peakEmotion.type()));
            return null;
        }
        return predicted;
    }


    /**
     * The situation as the CAPS network should see it when choosing how to regulate: what kind of
     * situation this is (the appraisal's classification) together with the social context around
     * it. Every social input comes from something the agent has itself observed or feels.
     */
    private Map<String, Double> assembleSocialContextInputs(CognitionTickContext context) {
        var    regCtx         = context.regulationContext();
        double maxTrust       = 0.0;
        double targetDistress = 0.0;
        RegulationTracker.Trajectory worstTrajectory = null;

        if (regCtx != null && regCtx.interactingAgents() != null) {
            for (var targetId : regCtx.interactingAgents()) {
                // One trust per person. In a hidden-role group the social-inference view (how far the
                // agent believes this person is on its side, from what they have done) is the trust
                // that decides whether their support can be relied on, and it is used where it exists.
                // Otherwise it is the relational trust the user model holds, which the relational
                // schema carries on the [-1, 1] scale.
                double trust = Double.NaN;
                var social = this.socialBeliefs;
                if (social != null) {
                    var earned = social.trust(context.agentId(), targetId);
                    if (earned.isPresent()) {trust = earned.getAsDouble();}
                }
                if (Double.isNaN(trust) && mindMapStore != null) {
                    var schema = resolveRelationalSchema(context.agentId(), targetId, context.tenantId());
                    if (schema != null) {trust = (schema.trust() + 1.0) / 2.0;}
                }
                if (!Double.isNaN(trust)) {maxTrust = Math.max(maxTrust, trust);}
                if (regulationTracker != null) {
                    targetDistress = Math.max(targetDistress,
                                              regulationTracker.latestDistress(context.agentId(), targetId).orElse(0.0));
                    var trajectory = regulationTracker.computeTrajectory(context.agentId(), targetId)
                                                      .map(RegulationTracker.TrajectoryResult::trajectory).orElse(null);
                    if (trajectory != null
                        && (worstTrajectory == null || trajectory.ordinal() > worstTrajectory.ordinal())) {
                        worstTrajectory = trajectory;
                    }
                }
            }
        }
        double ownDominance = moodOrchestrator != null
                              ? moodOrchestrator.currentMood(context.agentId(), context.tenantId())
                                                .map(m -> m.dominance()).orElse(0.0)
                              : 0.0;

        var inputs = new HashMap<String, Double>(
                appraisalParticipant.currentInputActivations(context.agentId(), context.tenantId()));
        SocialContextInputComputer.computeFromReadings(regCtx, maxTrust, worstTrajectory, targetDistress, ownDominance)
                                  .forEach((node, value) -> inputs.merge(node, value, Math::max));
        var dynamics = this.interactionDynamics;
        if (dynamics != null && config.interactionDynamicsEnabled()) {
            dynamics.capsInputs(context.agentId(), context.tenantId(), context.targetAgentId())
                    .forEach((node, value) -> inputs.merge(node, value, Math::max));
        }
        var social = this.socialBeliefs;
        if (social != null) {
            social.capsInputs(context.agentId()).forEach((node, value) -> inputs.merge(node, value, Math::max));
        }
        return Map.copyOf(inputs);
    }

    private @Nullable Map<String, RegulationTracker.TrajectoryResult> assembleDistressTrajectories(
            CognitionTickContext context) {
        if (regulationTracker == null || context.regulationContext() == null
                || context.regulationContext().interactingAgents() == null) {
            return null;
        }
        var trajectories = new HashMap<String, RegulationTracker.TrajectoryResult>();
        for (var targetId : context.regulationContext().interactingAgents()) {
            regulationTracker.computeTrajectory(context.agentId(), targetId).ifPresent(t -> trajectories.put(targetId, t));
        }
        return trajectories.isEmpty() ? null : trajectories;
    }

    private @Nullable ShameContext assembleShameContext(
            CognitionTickContext context,
            List<EmotionRegulationResult> history) {
        int               shameCount = 0;
        java.time.Instant mostRecent = null;
        var               cutoff     = clock.instant().minus(java.time.Duration.ofMinutes(30));
        for (var entry : history) {
            boolean isSelfConscious = entry.targetEmotions().stream()
                                           .anyMatch(e -> "SHAME".equals(e) || "REMORSE".equals(e));
            if (!isSelfConscious) {continue;}
            shameCount++;
            if (mostRecent == null) {mostRecent = clock.instant();}
        }

        double closeness = 0.0;
        String role      = null;
        if (context.targetAgentId() != null
            && !context.targetAgentId().equals(context.agentId())
            && mindMapStore != null) {
            var schema = resolveRelationalSchema(
                    context.agentId(), context.targetAgentId(), context.tenantId());
            if (schema != null) {
                closeness = schema.intimacy();
                role      = schema.role();
            }
        }

        double grandiosity = 0.0;
        double callousness = 0.0;
        if (effectiveDefaults != null) {
            var defaults = effectiveDefaults.forAgent(context.tenantId(), context.agentId());
            if (defaults != null && defaults.personalityProfile() != null) {
                var facets = defaults.personalityProfile().facets();
                if (facets != null) {
                    for (var f : facets) {
                        if (PersonalityFacet.GRANDIOSITY.equals(f.facet())) {
                            grandiosity = f.score();
                        } else if (PersonalityFacet.CALLOUSNESS.equals(f.facet())) {
                            callousness = f.score();
                        }
                    }
                }
            }
        }

        return new ShameContext(shameCount, mostRecent, closeness, role, grandiosity, callousness);
    }

    private @Nullable RelationalSchema resolveRelationalSchema(
            String observerAgentId, String targetAgentId, String tenantId) {
        var peopleSg = mindMapStore.listSubgraphs(tenantId).stream()
                                   .filter(sg -> SubgraphTypes.PERSON.equals(sg.type())
                                                 || SubgraphTypes.PERSON.equals(sg.name()))
                                   .findFirst();
        if (peopleSg.isEmpty()) {return null;}

        var nodes = mindMapStore.nodesIn(peopleSg.get().id(), tenantId);

        String targetNodeId = null;
        for (var node : nodes) {
            if (node.traits().contains("overlay")) {continue;}
            if (targetAgentId.equals(node.property("agentId").orElse(null))) {
                targetNodeId = node.id();
                break;
            }
        }
        if (targetNodeId == null) {return null;}

        for (var overlay : nodes) {
            if (!overlay.traits().contains("overlay")) {continue;}
            if (!observerAgentId.equals(overlay.property(OverlayRef.AGENT_ID).orElse(null))) {
                continue;
            }
            var sharedId = OverlayRef.sharedNodeId(overlay).orElse(null);
            if (targetNodeId.equals(sharedId)) {
                return RelationalSchema.fromProperties(overlay.properties());
            }
        }
        return null;
    }


    public Optional<EmotionRegulationResult> currentResult(String agentId, String tenantId) {
        // Regulation is of an emotion; once that emotion is no longer felt there is nothing
        // being regulated.
        if (appraisalParticipant.currentResult(agentId, tenantId).isEmpty()) {return Optional.empty();}
        return Optional.ofNullable(results.get(agentId + ":" + tenantId));
    }

    /**
     * Problem-focused coping changes the situation's meaning, not the emotion directly: the
     * loop re-appraises after each attempt (Lazarus &amp; Folkman 1984). The re-appraised
     * emotions are therefore the agent's current state. This carries them to the two places
     * that state is read: the felt-state wording and mood.
     */
    private void applyDirectCopingOutcome(CognitionTickContext context, AppraisalResult appraisal, CopingState copingState,
                                          @Nullable CognitiveEmotion peakEmotion, String strategyName,
                                          double regulationEffort) {
        String narrative = copingState.interpretationNarrative();
        if (narrative != null && !narrative.isBlank()) {
            appraisalParticipant.setRegulatedNarrative(context.agentId(), context.tenantId(), narrative);
        }
        if (cognitiveResourcePool != null) {
            cognitiveResourcePool.recordEffort(context.agentId(), context.tenantId(),
                                               regulationEffort * REGULATION_CONTRIBUTION_RATE);
        }
        if (moodOrchestrator == null || peakEmotion == null) {return;}
        double after = copingState.workingEmotions().stream()
                                  .filter(e -> e.type() == peakEmotion.type())
                                  .mapToDouble(CognitiveEmotion::intensity)
                                  .max().orElse(0.0);
        double intensityDelta = after - peakEmotion.intensity();
        if (Math.abs(intensityDelta) < 1e-6) {return;}
        var shift = io.casehub.neocortex.cognition.mood.EmotionCentre.shiftWhenRegulated(
                appraisal.emotions(), peakEmotion.type(), after);
        if (shift[0] == 0.0 && shift[1] == 0.0 && shift[2] == 0.0) {return;}
        moodOrchestrator.record(new io.casehub.neocortex.cognition.mood.MoodSignal.RegulatedShift(
                shift[0], shift[1], shift[2], strategyName, peakEmotion.type()),
                                context.agentId(), context.tenantId());
    }

    /**
     * The agent's regulation state as plain values, or null when it has none. The tenant's
     * history subgraph id is a lookup into the MindMap store and is not saved.
     */
    public io.casehub.neocortex.cognition.snapshot.@Nullable RegulationSnapshot snapshot(String agentId, String tenantId) {
        var key = agentId + ":" + tenantId;
        var result = results.get(key);
        var signal = failureSignals.get(key);
        var coping = copingStates.get(key);
        var monitor = regulationMonitor.snapshot(agentId, tenantId);
        var trajectories = regulationTracker != null ? regulationTracker.historyOf(agentId)
                                                     : Map.<String, List<List<Double>>>of();
        if (result == null && signal == null && coping == null && monitor == null && trajectories.isEmpty()) {
            return null;
        }
        var saved = result == null ? null : new io.casehub.neocortex.cognition.snapshot.RegulationSnapshot.Result(
                result.strategy(), result.targetEmotions(), result.targetDrives(), result.peakOriginalIntensity(),
                result.regulatedIntensity(), result.effectiveness(), result.narrative(), result.regulationAxis(),
                result.environmentalDirective(), result.targetAgentId());
        return new io.casehub.neocortex.cognition.snapshot.RegulationSnapshot(saved, signal, coping, monitor, trajectories);
    }

    /**
     * Replaces the agent's regulation state with a saved one; null clears it. The agent's readings
     * of others go back into the trajectory tracker this participant shares. Other agents are untouched.
     */
    public void restore(String agentId, String tenantId,
                        io.casehub.neocortex.cognition.snapshot.@Nullable RegulationSnapshot snapshot) {
        var key = agentId + ":" + tenantId;
        results.remove(key);
        failureSignals.remove(key);
        copingStates.remove(key);
        settledSituations.remove(key);
        regulationMonitor.restore(agentId, tenantId, snapshot != null ? snapshot.monitor() : null);
        if (regulationTracker != null) {
            regulationTracker.restoreHistory(agentId, snapshot != null ? snapshot.trajectories() : Map.of());
        }
        if (snapshot == null) {return;}
        var r = snapshot.result();
        if (r != null) {
            results.put(key, new EmotionRegulationResult(r.strategy(), r.targetEmotions(), r.targetDrives(),
                    r.peakOriginalIntensity(), r.regulatedIntensity(), r.effectiveness(), r.narrative(),
                    r.regulationAxis(), r.environmentalDirective(), r.targetAgentId()));
        }
        if (snapshot.failureSignal() != null) {failureSignals.put(key, snapshot.failureSignal());}
        if (snapshot.copingState() != null) {copingStates.put(key, snapshot.copingState());}
    }

    /** The outcome of the most recent coping episode for this agent, if coping has run. */
    public Optional<CopingState> currentCopingState(String agentId, String tenantId) {
        return Optional.ofNullable(copingStates.get(agentId + ":" + tenantId));
    }

    /**
     * The subgraph regulation history is written to. Subgraph ids are per tenant, so when no
     * fixed id was supplied the tenant's cognitive subgraph is looked up, and created the
     * first time it is needed. Without this, history is never persisted and the strategy
     * predictor and fatigue estimate never see a past attempt.
     */
    private @Nullable String historySubgraphId(String tenantId) {
        if (mindMapStore == null) {return null;}
        if (cognitiveSubgraphId != null) {return cognitiveSubgraphId;}
        return historySubgraphByTenant.computeIfAbsent(tenantId, t -> {
            try {
                return mindMapStore.listSubgraphs(t).stream()
                                   .filter(sg -> io.casehub.neocortex.mindmap.SubgraphTypes.COGNITIVE.equals(sg.type()))
                                   .map(io.casehub.neocortex.mindmap.MindMapSubgraph::id)
                                   .findFirst()
                                   .orElseGet(() -> mindMapStore.createSubgraph(
                                           new io.casehub.neocortex.mindmap.SubgraphInput(
                                                   io.casehub.neocortex.mindmap.SubgraphTypes.COGNITIVE,
                                                   io.casehub.neocortex.mindmap.SubgraphTypes.COGNITIVE, null), t));
            } catch (RuntimeException e) {
                return null;   // store without subgraph support: history stays in memory only
            }
        });
    }

    /**
     * Learns from the outcome against the agent's current stored state and saves it as one step.
     * The state loaded at the start of the tick may be stale by now (a model call sits between
     * load and save, and consolidation writes the same state), so the learning step is applied
     * to whatever is stored when it lands. A write that still conflicts is dropped: losing one
     * learning step is better than overwriting another writer's.
     */
    private void learnAndSave(CognitionTickContext context, Map<String, Double> inputActivations,
                              String actionName, EmotionRegulationResult result) {
        try {
            capsEngine.updateAndSave(context.tenantId(), context.agentId(),
                                     state -> learnActionOutcome(state, inputActivations, actionName, result));
        } catch (io.casehub.neocortex.caps.StaleCapsStateException e) {
            LOG.fine(() -> "CAPS learning step dropped after repeated conflicts for agent=" + context.agentId());
        }
    }

    /**
     * Teaches the CAPS network how well an action worked in the current social context. The
     * teaching value is the reported effectiveness, applied to the action's own output node,
     * so each strategy learns its own outcome instead of one good/bad signal reaching every node.
     *
     * <p>Effectiveness is still self-reported by the model that chose the strategy; it is the
     * weakest part of this loop and should be replaced by an observed outcome when one exists.
     */
    private AgentCapsState learnActionOutcome(AgentCapsState capsState, Map<String, Double> inputActivations,
                                              String actionName, EmotionRegulationResult result) {
        var settled = capsEngine.settle(capsState, inputActivations).activations();
        double outcomeIntensity = Math.abs(result.peakOriginalIntensity() - result.regulatedIntensity());
        return capsEngine.updateWeights(capsState, WeightUpdateContext.forTargets(
                settled,
                TeachingSignals.forActionOutcome(
                        actionName.toLowerCase(Locale.ROOT), result.effectiveness()),
                outcomeIntensity, result.peakOriginalIntensity(), "variable_ratio", 1.0));
    }
}
