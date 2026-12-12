package io.casehub.neocortex.cognition.core;

import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.ConstraintSeverity;
import io.casehub.neocortex.cognition.appraisal.AppraisalTickParticipant;
import io.casehub.neocortex.cognition.drive.DriveOrchestrator;
import io.casehub.neocortex.cognition.drive.NeedTierMappingProvider;
import io.casehub.neocortex.cognition.goal.DriveGoalBridgeParticipant;
import io.casehub.neocortex.cognition.goal.GoalProposalOrchestrator;
import io.casehub.neocortex.cognition.goal.GoalProposalTick;
import io.casehub.neocortex.cognition.gut.GutFeelingParticipant;
import io.casehub.neocortex.cognition.innerlife.InnerLifeOrchestrator;
import io.casehub.neocortex.cognition.memory.MemoryHygieneOrchestrator;
import io.casehub.neocortex.cognition.mentalmodel.CueType;
import io.casehub.neocortex.cognition.mentalmodel.MentalModelOrchestrator;
import io.casehub.neocortex.cognition.mentalmodel.MentalStateSignal;
import io.casehub.neocortex.cognition.mood.MoodOrchestrator;
import io.casehub.neocortex.cognition.mood.MoodSignal;
import io.casehub.neocortex.cognition.mood.MoodTick;
import io.casehub.neocortex.cognition.narrative.NarrativeOrchestrator;
import io.casehub.neocortex.cognition.need.NeedTier;
import io.casehub.neocortex.cognition.prompt.AppraisalPromptSection;
import io.casehub.neocortex.cognition.prompt.AttentionPromptSection;
import io.casehub.neocortex.cognition.prompt.BehavioralPromptSection;
import io.casehub.neocortex.cognition.prompt.ChannelEmphasisPromptSection;
import io.casehub.neocortex.cognition.prompt.CharacterDrivePromptSection;
import io.casehub.neocortex.cognition.prompt.CognitionPromptRenderer;
import io.casehub.neocortex.cognition.prompt.ConsolidationPromptSection;
import io.casehub.neocortex.cognition.prompt.ConstraintPromptSection;
import io.casehub.neocortex.cognition.prompt.DirectiveSection;
import io.casehub.neocortex.cognition.prompt.DrivePromptSection;
import io.casehub.neocortex.cognition.prompt.EmergentGoalPromptSection;
import io.casehub.neocortex.cognition.prompt.MentalModelPromptSection;
import io.casehub.neocortex.cognition.prompt.MoodPromptSection;
import io.casehub.neocortex.cognition.prompt.NarrativePromptSection;
import io.casehub.neocortex.cognition.prompt.NeedsPyramidPromptSection;
import io.casehub.neocortex.cognition.prompt.OtherModelPromptSection;
import io.casehub.neocortex.cognition.prompt.ReflectionPromptSection;
import io.casehub.neocortex.cognition.prompt.StrategyPromptSection;
import io.casehub.neocortex.cognition.prompt.TemporalFocusPromptSection;
import io.casehub.neocortex.cognition.prompt.UserModelPromptSection;
import io.casehub.neocortex.cognition.strategy.EngagementSignal;
import io.casehub.neocortex.cognition.strategy.StrategyLearningOrchestrator;
import io.casehub.neocortex.cognition.temporal.ReflectionRetrievalOrchestrator;
import io.casehub.neocortex.cognition.temporal.TemporalFocusOrchestrator;
import io.casehub.neocortex.cognition.usermodel.InteractionSignal;
import io.casehub.neocortex.cognition.usermodel.UserModelOrchestrator;
import io.casehub.neocortex.knowledge.TermNormalizer;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.engagement.EngagementEvent;
import io.casehub.neocortex.memory.mood.MoodState;
import io.casehub.neocortex.memory.relationship.QualitySignal;
import io.casehub.neocortex.mindmap.AttentionBriefing;
import io.casehub.neocortex.mindmap.ConsolidationArtifact;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.SignalCategory;
import io.casehub.platform.agent.AgentEvent;
import io.casehub.platform.agent.AgentSessionInit;
import io.casehub.platform.agent.session.SessionPipeline;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * The composition root of the <b>emergent</b> stream of character: a character that gets everything
 * from its memories, emotions and personality facets and is never told who it is. In the default
 * {@link io.casehub.neocortex.cognition.character.CharacterSource#EMERGENT} mode no author briefing,
 * voice, archetype or soft constraint reaches any prompt this module builds; see
 * {@link #setCharacterSource} for the BRIEFED opt-in and {@link #emergentLintGate()} for the run-time
 * lint. The briefed stream is {@code cognitive-runtime} ({@code CognitiveAvatar}).
 */
public class CognitionCore implements io.casehub.neocortex.cognition.prompt.CognitiveLifecycle, io.casehub.neocortex.cognition.trace.CognitionStateProvider {

    private static final System.Logger LOG =
            System.getLogger(CognitionCore.class.getName());
    private static final String MOOD_APPRAISAL_PROMPT = """
            Rate the emotional tone of this conversation exchange from the \
            perspective of the agent who just responded. Score each PAD axis \
            as a delta (change from neutral):
            - pleasure: how pleasant/unpleasant was this exchange? [-0.3, +0.3]
            - arousal: how energizing/calming? [-0.3, +0.3]
            - dominance: how empowering/diminishing? [-0.3, +0.3]

            Respond with JSON only:
            {"pleasure":0.15,"arousal":0.1,"dominance":0.05,"cause":"mutual intellectual recognition"}""";
    private static final String BDI_EXTRACTION_PROMPT = """
            Extract mental state signals from what this person said. \
            Classify each statement as a belief (what they think is true), \
            desire (what they want), or intention (what they plan to do).

            Respond with JSON only. Use short descriptive keys (2-4 words, \
            kebab-case). Only include clear, confident signals — skip vague \
            or ambiguous statements.

            {"beliefs":[{"key":"values-universal-energy","text":"Believes energy should be freely available to all","type":"BELIEF_STATEMENT"}],\
            "desires":[{"key":"recognition-for-ac","text":"Wants recognition for alternating current work","type":"DESIRE_EXPRESSION"}],\
            "intentions":[{"key":"build-wardenclyffe","text":"Plans to build the Wardenclyffe tower","type":"INTENTION_DECLARATION"}]}""";

    private final MoodOrchestrator mood;
    private final DriveOrchestrator drives;
    private final @Nullable UserModelOrchestrator userModel;
    private final @Nullable MentalModelOrchestrator mentalModel;
    private final @Nullable StrategyLearningOrchestrator strategy;
    private final @Nullable NarrativeOrchestrator narrative;
    private final @Nullable GoalProposalOrchestrator goals;
    private final @Nullable MemoryHygieneOrchestrator memoryHygiene;
    private final @Nullable SessionPipeline sessionPipeline;
    private final CognitionConfig config;
    private final Map<CognitionPhase, List<CognitionTickParticipant>> customParticipants = new EnumMap<>(CognitionPhase.class);
    private final @Nullable MindMapStore mindMapStore;
    private final Map<String, Set<NeedTier>> needTierMapping;
    private final @Nullable CognitiveAttentionMediator attentionMediator;
    private final @Nullable Consumer<EngagementEvent> engagementPersister;
    private final @Nullable TemporalFocusOrchestrator temporalFocus;
    private final @Nullable ReflectionRetrievalOrchestrator reflectionOrchestrator;
    private final @Nullable InnerLifeOrchestrator innerLife;
    private final @Nullable ConsolidationMediator consolidationMediator;

    /**
     * Which kind of character this pipeline runs ({@link io.casehub.neocortex.cognition.character.CharacterSource})
     * and its run-time lint. EMERGENT by default: no author briefing, voice, archetype or soft constraint
     * reaches any prompt; the lint policy comes from {@code casehub.cognition.emergent-lint} (WARN when unset).
     */
    private final io.casehub.neocortex.cognition.character.EmergentLintGate lintGate =
            io.casehub.neocortex.cognition.character.EmergentLintGate.defaults();

    /**
     * What one agent's last tick left behind for prompt assembly. Immutable, so a reader sees
     * one agent's state as a whole and never a mixture of two agents'.
     */
    private record AgentView(String agentId, String tenantId,
                             @Nullable AgentDescriptor descriptor,
                             @Nullable AttentionBriefing briefing,
                             @Nullable List<ConsolidationArtifact> consolidationArtifacts,
                             @Nullable Map<String, io.casehub.neocortex.mindmap.ContinuumPosition> continuumMap,
                             @Nullable String targetAgentId) {}

    /** The agent the current call is about. Set for the length of a tick or a prompt assembly. */
    private final ThreadLocal<AgentView> scopedView = new ThreadLocal<>();
    /** The most recently ticked agent; used only by the legacy accessors that name no agent. */
    private volatile @Nullable AgentView latestView;

    private @Nullable AgentView view() {
        var scoped = scopedView.get();
        return scoped != null ? scoped : latestView;
    }

    private <T> T withView(@Nullable AgentView view, java.util.function.Supplier<T> body) {
        var previous = scopedView.get();
        scopedView.set(view);
        try {
            return body.get();
        } finally {
            if (previous == null) {scopedView.remove();} else {scopedView.set(previous);}
        }
    }

    private @Nullable AgentView viewOf(String agentId, String tenantId) {
        var state = agentState.get(new AgentKey(agentId, tenantId));
        return state != null ? state.view : null;
    }

    private UnaryOperator<List<CognitionPromptRenderer>> sectionCustomizer;
    private volatile @Nullable AppraisalTickParticipant  appraisalParticipant;
    private volatile @Nullable GutFeelingParticipant gutFeelingParticipant;
    private volatile io.casehub.neocortex.cognition.subthought.SubThoughtTickParticipant subThoughtParticipant;
    private volatile io.casehub.neocortex.cognition.regulation.EmotionRegulationTickParticipant regulationParticipant;
    private volatile io.casehub.neocortex.cognition.settlement.@org.jspecify.annotations.Nullable CapsSettlementParticipant settlementParticipant;
    private volatile @Nullable CognitiveResourcePool cognitiveResourcePool;
    private volatile io.casehub.neocortex.cognition.situational.@org.jspecify.annotations.Nullable SituationalPersonalityParticipant situationalPersonalityParticipant;
    private volatile io.casehub.neocortex.cognition.dissonance.@org.jspecify.annotations.Nullable DissonanceDetectionPhase           dissonancePhase;
    private volatile io.casehub.neocortex.cognition.dissonance.@org.jspecify.annotations.Nullable DissonanceTickParticipant          dissonanceParticipant;


    private volatile @Nullable Consumer<MoodState> moodPersister;
    private volatile io.casehub.neocortex.cognition.prompt.TierFilterCustomizer tierFilter;
    private volatile io.casehub.neocortex.cognitive.index.@Nullable EffectiveCognitiveDefaults effectiveDefaults;
private volatile           io.casehub.neocortex.cognitive.index.@org.jspecify.annotations.Nullable CognitiveMemoryRetriever cognitiveMemoryRetriever;
private volatile           io.casehub.neocortex.mindmap.intelligence.consolidation.@org.jspecify.annotations.Nullable BehavioralSynthesisPhase behavioralSynthesis;
private volatile           io.casehub.neocortex.cognition.tom.@org.jspecify.annotations.Nullable TheoryOfMindBridge                            theoryOfMindBridge;

    private volatile           io.casehub.neocortex.cognitive.observability.@org.jspecify.annotations.Nullable PipelineSnapshotStore               pipelineSnapshotStore;
private final              java.util.concurrent.atomic.AtomicInteger                                                                           tickCounter = new java.util.concurrent.atomic.AtomicInteger();
private volatile           io.casehub.neocortex.cognition.journal.CognitiveJournal                                                             cognitiveJournal = io.casehub.neocortex.cognition.journal.CognitiveJournal.NOOP;
private volatile           io.casehub.neocortex.cognition.personality.@org.jspecify.annotations.Nullable DispositionSignalRecorder             dispositionSignalRecorder;
private volatile @org.jspecify.annotations.Nullable CacheEvictionScheduler                                                                     cacheEvictionScheduler;
private volatile @org.jspecify.annotations.Nullable Consumer<String>                                                                           tenantRegistrar;
private volatile io.casehub.neocortex.cognition.interaction.@org.jspecify.annotations.Nullable InteractionDynamics                   interactionDynamics;
private volatile io.casehub.neocortex.cognition.habit.HabitConfig                                                                    habitConfig = io.casehub.neocortex.cognition.habit.HabitConfig.defaults();
    private volatile io.casehub.neocortex.cognition.goal.CognitiveGoalConfig cognitiveGoalConfig = io.casehub.neocortex.cognition.goal.CognitiveGoalConfig.defaults();

    public void setHabitConfig(io.casehub.neocortex.cognition.habit.HabitConfig config) {
        this.habitConfig = config;
    }

    public io.casehub.neocortex.cognition.habit.HabitConfig habitConfig() {
        return habitConfig;
    }

    public void setCognitiveGoalConfig(io.casehub.neocortex.cognition.goal.CognitiveGoalConfig config) {
        this.cognitiveGoalConfig = config != null ? config : io.casehub.neocortex.cognition.goal.CognitiveGoalConfig.defaults();
    }


    private volatile io.casehub.neocortex.cognition.drive.@org.jspecify.annotations.Nullable CuriosityDrive                                curiosityDriveForDynamics;


    private final java.util.concurrent.atomic.AtomicLong moodSuccess = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong moodSkipped = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong moodFallback = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong moodError = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong bdiSuccess = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong bdiFallback = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong bdiSkipped = new java.util.concurrent.atomic.AtomicLong();
    private static final double MOOD_FALLBACK_DECAY = 0.5;
    private final java.util.concurrent.ConcurrentHashMap<String, double[]> lastMoodDelta = new java.util.concurrent.ConcurrentHashMap<>();
    /** The mood last handed to the mood persister, per agent and tenant, [pleasure, arousal, dominance]. */
    private final java.util.concurrent.ConcurrentHashMap<String, double[]> lastPersistedMood = new java.util.concurrent.ConcurrentHashMap<>();
    /**
     * Mood history records a mood only when it has moved at least this far (Euclidean distance
     * in PAD) from the last mood recorded. Exponential decay never lands exactly on the
     * baseline, so recording every changed tick wrote one memory a tick for ever after a single
     * event while the mood itself had long since recovered. Design choice: 0.02 is one per cent
     * of an axis's full range, below anything a prompt or a consumer distinguishes.
     */
    static final double MOOD_HISTORY_STEP = 0.02;

    private record AgentKey(String agentId, String tenantId) {}

    private static final class PerTickState {
        volatile @Nullable AgentView view;
    }

    private final java.util.concurrent.ConcurrentHashMap<AgentKey, PerTickState> agentState = new java.util.concurrent.ConcurrentHashMap<>();

    private volatile @Nullable ColdStartSeeder coldStartSeeder;
    private final java.util.Set<AgentKey> coldStartChecked = java.util.concurrent.ConcurrentHashMap.newKeySet();

    void configureColdStart(ColdStartSeeder seeder) {
        this.coldStartSeeder = seeder;
    }

    CognitionCore(MoodOrchestrator mood,
                  DriveOrchestrator drives,
                  @Nullable UserModelOrchestrator userModel,
                  @Nullable MentalModelOrchestrator mentalModel,
                  @Nullable StrategyLearningOrchestrator strategy,
                  @Nullable NarrativeOrchestrator narrative,
                  @Nullable GoalProposalOrchestrator goals,
                  @Nullable MemoryHygieneOrchestrator memoryHygiene) {
        this(mood, drives, userModel, mentalModel, strategy, narrative,
             goals, memoryHygiene, null, CognitionConfig.all(), null);
    }

    CognitionCore(MoodOrchestrator mood,
                  DriveOrchestrator drives,
                  @Nullable UserModelOrchestrator userModel,
                  @Nullable MentalModelOrchestrator mentalModel,
                  @Nullable StrategyLearningOrchestrator strategy,
                  @Nullable NarrativeOrchestrator narrative,
                  @Nullable GoalProposalOrchestrator goals,
                  @Nullable MemoryHygieneOrchestrator memoryHygiene,
                  @Nullable InnerLifeOrchestrator innerLife,
                  CognitionConfig config,
                  @Nullable SessionPipeline sessionPipeline) {
        this(mood, drives, userModel, mentalModel, strategy, narrative,
             goals, memoryHygiene, innerLife, config, null, null, null, null, null, null, null, sessionPipeline);
    }

    CognitionCore(MoodOrchestrator mood,
                         DriveOrchestrator drives,
                         @Nullable UserModelOrchestrator userModel,
                         @Nullable MentalModelOrchestrator mentalModel,
                         @Nullable StrategyLearningOrchestrator strategy,
                         @Nullable NarrativeOrchestrator narrative,
                         @Nullable GoalProposalOrchestrator goals,
                         @Nullable MemoryHygieneOrchestrator memoryHygiene,
                         @Nullable InnerLifeOrchestrator innerLife,
                         CognitionConfig config,
                         @Nullable MindMapStore mindMapStore,
                         @Nullable NeedTierMappingProvider needTierMappingProvider,
                         @Nullable CognitiveAttentionMediator attentionMediator,
                         @Nullable Consumer<EngagementEvent> engagementPersister,
                         @Nullable TemporalFocusOrchestrator temporalFocus,
                         @Nullable ReflectionRetrievalOrchestrator reflectionOrchestrator,
                         @Nullable ConsolidationMediator consolidationMediator,
                         @Nullable SessionPipeline sessionPipeline) {
        this.mood = mood;
        this.drives = drives;
        this.userModel = userModel;
        this.mentalModel = mentalModel;
        this.strategy = strategy;
        this.narrative = narrative;
        this.goals = goals;
        this.memoryHygiene = memoryHygiene;
        this.innerLife = config.innerLifeEnabled() ? innerLife : null;
        if (this.innerLife != null) {
            this.innerLife.setCharacterSource(lintGate.source());
            this.innerLife.setLintGate(lintGate);
        }
        this.config = config;
        this.mindMapStore = mindMapStore;
        this.needTierMapping = (needTierMappingProvider != null ? needTierMappingProvider : NeedTierMappingProvider.empty()).tierMapping();
        this.attentionMediator = attentionMediator;
        this.engagementPersister = engagementPersister;
        this.temporalFocus = temporalFocus;
        this.reflectionOrchestrator = reflectionOrchestrator;
        this.consolidationMediator = consolidationMediator;
        this.sessionPipeline = sessionPipeline;
        if (userModel != null) {
            // Trust forms at the agent's derived rate and reads conflict as its derived interpretation.
            userModel.setTrustDisposition(this::trustDisposition);
        }
    }

    private UserModelOrchestrator.@Nullable TrustDisposition trustDisposition(String agentId, String tenantId) {
        var defaults = this.effectiveDefaults;
        if (defaults == null) {return null;}
        var profile = defaults.restingFor(tenantId, agentId);
        if (profile == null) {return null;}
        return new UserModelOrchestrator.TrustDisposition(
                profile.trustFormationRate() != null ? profile.trustFormationRate() : 0.5,
                profile.conflictInterpretation() != null ? profile.conflictInterpretation()
                        : io.casehub.neocortex.cognitive.index.ConflictInterpretation.NEUTRAL);
    }

    /**
     * Writes the relational schema the appraisal, regulation, situational personality and interaction
     * dynamics read, from the user model's trust in {@code subjectId}: one source, projected.
     */
    private void writeRelationalSchema(String agentId, String subjectId, String tenantId) {
        var store = this.mindMapStore;
        var um = this.userModel;
        if (store == null || um == null || subjectId.equals(agentId)) {return;}
        var trust = um.relationalTrust(agentId, subjectId, tenantId);
        if (trust == null) {return;}
        var defaults = this.effectiveDefaults;
        var facets = defaults != null ? defaults.restingFor(tenantId, agentId).facets() : null;
        io.casehub.neocortex.cognition.relationship.RelationalSchemaWriter.write(
                store, agentId, subjectId, tenantId, trust, facets);
    }

    public void tick(String agentId, String tenantId,
                     @Nullable AgentDescriptor descriptor,
                     SubjectResolver resolver) {
        tick(agentId, tenantId, descriptor, resolver, null, null);
    }

    public void tick(String agentId, String tenantId,
                     @Nullable AgentDescriptor descriptor,
                     SubjectResolver resolver,
                     @Nullable String observation) {
        tick(agentId, tenantId, descriptor, resolver, observation, null);
    }

    public void tick(String agentId, String tenantId,
                     @Nullable AgentDescriptor descriptor,
                     SubjectResolver resolver,
                     @Nullable String observation,
                     @Nullable String targetAgentId) {tick(agentId, tenantId, descriptor, resolver, observation, targetAgentId, null);}


    @Override
    public void tick(String agentId, String tenantId, java.util.Set<String> activeSubjects) {
        // Reuse this agent's own descriptor from its previous tick, never another agent's.
        var known = viewOf(agentId, tenantId);
        tick(agentId, tenantId, known != null ? known.descriptor() : null, (aid, tid) -> activeSubjects);
    }

    public void tick(String agentId, String tenantId,
                     @Nullable AgentDescriptor descriptor,
                     SubjectResolver resolver,
                     @Nullable String observation,
                     @Nullable String targetAgentId,
                     io.casehub.neocortex.cognition.regulation.@Nullable RegulationContext regulationContext) {
        int tickNumber = tickCounter.incrementAndGet();
        lintGate.noticeInputs(descriptor);
        if (coldStartSeeder != null
                && coldStartChecked.add(new AgentKey(agentId, tenantId))) {
            try {
                var seedResult = coldStartSeeder.seed(agentId, tenantId);
                if (!seedResult.alreadySeeded() && seedResult.memoriesCreated() > 0) {
                    System.getLogger(CognitionCore.class.getName()).log(
                            System.Logger.Level.INFO,
                            "Cold-start seeded agent {0}: {1} memories, {2} nodes",
                            agentId, seedResult.memoriesCreated(), seedResult.nodesCreated());
                }
            } catch (RuntimeException e) {
                coldStartChecked.remove(new AgentKey(agentId, tenantId));
                System.getLogger(CognitionCore.class.getName()).log(
                        System.Logger.Level.WARNING,
                        "Cold-start seeding failed for agent {0}: {1}",
                        agentId, e.getMessage());
            }
        }
        var tickEventRef = io.casehub.neocortex.cognition.journal.EventRef.tick(tickNumber);
        if (cognitiveJournal instanceof ScopedCognitiveJournal scoped) scoped.beginScope(e -> true);
        try {

        var registrar = this.tenantRegistrar;
        if (registrar != null) {
            registrar.accept(tenantId);
        }

        AttentionBriefing tickBriefing = null;
        if (attentionMediator != null) {
            var briefing = attentionMediator.drainAttention(agentId);
            if (config.attentionEnabled()) {
                tickBriefing = briefing.orElse(null);
                cognitiveJournal.record(new io.casehub.neocortex.cognition.journal.CognitiveEntry.AttentionBriefed(
                        tenantId, agentId, tickEventRef, clock.instant(),
                        tickBriefing != null ? tickBriefing.toString() : null));
            }
        }
        List<ConsolidationArtifact> tickArtifacts = null;
        Map<String, io.casehub.neocortex.mindmap.ContinuumPosition> tickContinuum = null;
        if (consolidationMediator != null && config.consolidationEnabled()) {
            var artifacts = consolidationMediator.drainForAgent(agentId, tenantId);
            if (!artifacts.isEmpty()) {
                tickArtifacts = artifacts;
                var continuumMap = new java.util.HashMap<String, io.casehub.neocortex.mindmap.ContinuumPosition>();
                for (var artifact : artifacts) {
                    if (artifact instanceof ConsolidationArtifact.RecurringThoughtDetected r) {
                        continuumMap.put(r.assessment().topicNodeId(), r.assessment().position());
                    }
                    if (artifact instanceof ConsolidationArtifact.GoalOutcomeDetected g) {
                        if (dispositionSignalRecorder != null) {
                            safeRun(() -> dispositionSignalRecorder.onGoalOutcome(g));
                        }
                    }
                }
                if (!continuumMap.isEmpty()) {
                    tickContinuum = java.util.Map.copyOf(continuumMap);
                }
            }
        }
        var agentKey = new AgentKey(agentId, tenantId);
        var perTick = agentState.computeIfAbsent(agentKey, k -> new PerTickState());
        var previousView = perTick.view;
        var previousDescriptor = previousView != null ? previousView.descriptor() : null;
        var tickView = new AgentView(agentId, tenantId, descriptor, tickBriefing, tickArtifacts, tickContinuum, targetAgentId);
        perTick.view = tickView;
        this.latestView = tickView;
        scopedView.set(tickView);
        if (config.temporalFocusEnabled() && temporalFocus != null) {
            var subjects = resolver.relevantSubjects(agentId, tenantId);
            safeRun(() -> temporalFocus.tick(agentId, tenantId, subjects));
            cognitiveJournal.record(new io.casehub.neocortex.cognition.journal.CognitiveEntry.TemporalFocusTicked(
                    tenantId, agentId, tickEventRef, clock.instant(), subjects.size()));
        }
        var context = new CognitionTickContext(agentId, tenantId, descriptor, resolver, observation, tickBriefing, targetAgentId, regulationContext, tickEventRef);

        if (effectiveDefaults != null && descriptor != null && descriptor.disposition() != null) {
            if (previousDescriptor == null || !descriptor.disposition().equals(previousDescriptor.disposition())) {
                var view = io.casehub.neocortex.cognitive.eidos.EidosCognitiveProfileBridge.toDescriptorView(descriptor);
                effectiveDefaults.updateBase(tenantId, view, tickEventRef.toString());
            }
        }
        if (regulationCapsEngine != null && descriptor != null && descriptor.disposition() != null) {
            safeRun(() -> initialiseCapsIfAbsent(agentId, tenantId, descriptor));
        }

        if (config.moodEnabled()) {
            safeRun(() -> tickMood(agentId, tenantId));
            mood.currentMood(agentId, tenantId).ifPresent(m -> cognitiveJournal.record(
                    new io.casehub.neocortex.cognition.journal.CognitiveEntry.MoodShifted(
                            tenantId, agentId, tickEventRef, clock.instant(),
                            null, new io.casehub.neocortex.memory.mood.MoodBaseline(m.pleasure(), m.arousal(), m.dominance()),
                            "pre-appraisal")));
        }
        if (config.memoryHygieneEnabled() && memoryHygiene != null) {
            safeRun(() -> memoryHygiene.tick(agentId, tenantId));
            cognitiveJournal.record(new io.casehub.neocortex.cognition.journal.CognitiveEntry.MemoryHygieneTicked(
                    tenantId, agentId, tickEventRef, clock.instant()));
        }
        runCustomParticipants(CognitionPhase.FOUNDATION, context);

        if (cognitiveMemoryRetriever != null) {
            var moodState = mood.currentMood(agentId, tenantId).orElse(null);
            var personality = effectiveDefaults != null
                              ? effectiveDefaults.forAgentOrDefaults(tenantId, agentId).personality()
                              : null;
            cognitiveMemoryRetriever.setTickContext(
                    new io.casehub.neocortex.cognitive.index.ModulationContext(
                            agentId, tenantId, moodState, personality, Set.of()));
        }

        if (config.narrativeEnabled() && narrative != null) {
            var narrativeTick = safeCall(() -> narrative.tick(agentId, tenantId));
            int episodeCount = 0;
            List<String> themeLabels = List.of();
            if (narrativeTick instanceof io.casehub.neocortex.cognition.narrative.NarrativeTick.Updated u) {
                episodeCount = u.newEpisodeIds().size();
                themeLabels = u.newThemeLabels();
            }
            cognitiveJournal.record(new io.casehub.neocortex.cognition.journal.CognitiveEntry.NarrativeUpdated(
                    tenantId, agentId, tickEventRef, clock.instant(),
                    episodeCount, themeLabels));
        }
        if (config.strategyEnabled() && strategy != null) {
            var strategyTick = safeCall(() -> strategy.tick(agentId, tenantId));
            int signals = 0;
            double engagement = 0.0;
            int cases = 0;
            if (strategyTick instanceof io.casehub.neocortex.cognition.strategy.StrategyLearningTick.Learned l) {
                signals = l.signalsProcessed();
                engagement = l.engagementRate();
                cases = l.casesStored();
            } else if (strategyTick instanceof io.casehub.neocortex.cognition.strategy.StrategyLearningTick.Observed o) {
                signals = o.signalsProcessed();
                engagement = o.engagementRate();
            }
            cognitiveJournal.record(new io.casehub.neocortex.cognition.journal.CognitiveEntry.StrategyUpdated(
                    tenantId, agentId, tickEventRef, clock.instant(),
                    signals, engagement, cases));
        }
        if (config.reflectionEnabled() && reflectionOrchestrator != null) {
            safeRun(() -> reflectionOrchestrator.tick(agentId, tenantId));
            cognitiveJournal.record(new io.casehub.neocortex.cognition.journal.CognitiveEntry.ReflectionRetrieved(
                    tenantId, agentId, tickEventRef, clock.instant()));
        }
        runCustomParticipants(CognitionPhase.SOURCE, context);

        for (String subjectId : resolver.relevantSubjects(agentId, tenantId)) {
            if (config.userModelEnabled() && userModel != null) {
                safeRun(() -> userModel.tick(agentId, subjectId, tenantId));
                safeRun(() -> writeRelationalSchema(agentId, subjectId, tenantId));
                cognitiveJournal.record(new io.casehub.neocortex.cognition.journal.CognitiveEntry.UserModelUpdated(
                        tenantId, agentId, tickEventRef, clock.instant(), subjectId));
            }
            if (config.mentalModelEnabled() && mentalModel != null) {
                safeRun(() -> mentalModel.tick(agentId, subjectId, tenantId));
                cognitiveJournal.record(new io.casehub.neocortex.cognition.journal.CognitiveEntry.MentalModelUpdated(
                        tenantId, agentId, tickEventRef, clock.instant(), subjectId));
            }
        }

        if (config.drivesEnabled() && descriptor != null) {
            safeRun(() -> drives.tick(agentId, tenantId, descriptor));
            cognitiveJournal.record(new io.casehub.neocortex.cognition.journal.CognitiveEntry.DriveActivated(
                    tenantId, agentId, tickEventRef, clock.instant(),
                    activatedDriveCategories(), driveIntensities()));
        }
        runCustomParticipants(CognitionPhase.DERIVED, context);

        // Reading another's state needs evidence about that person. The only evidence a tick
        // carries is the exchange itself, so the inference is made for the person the exchange
        // was with, from this tick's appraisal of it, and never over a reading that came from
        // directly observing them. It is the agent's impression from how the exchange went
        // (egocentric inference, Epley et al. 2004), not knowledge of the other's state.
        if (theoryOfMindBridge != null && mentalModel != null && appraisalParticipant != null
            && targetAgentId != null && !targetAgentId.equals(agentId)
            && !observedTom.contains(tomKey(agentId, targetAgentId, tenantId))) {
            appraisalParticipant.freshResult(agentId, tenantId).ifPresent(appraisalResult ->
                    safeRun(() -> {
                        var mod = tomModulation(agentId, tenantId);
                        var posterior = theoryOfMindBridge.infer(appraisalResult, mod);
                        mentalModel.recordTomPosterior(agentId, targetAgentId, tenantId, posterior);
                        cognitiveJournal.record(new io.casehub.neocortex.cognition.journal.CognitiveEntry.TheoryOfMindInferred(
                                tenantId, agentId, tickEventRef, clock.instant(), targetAgentId,
                                posterior.dominantValence(), posterior.dominantProbability()));
                    }));
        }

        if (config.appraisalEnabled() && appraisalParticipant != null) {
            appraisalParticipant.currentResult(agentId, tenantId).ifPresent(appraisalResult ->
                    cognitiveJournal.record(new io.casehub.neocortex.cognition.journal.CognitiveEntry.AppraisalRecorded(
                            tenantId, agentId, tickEventRef, clock.instant(),
                            appraisalResult, appraisalParticipant.currentConcernSalience(agentId, tenantId))));
        }
        if (regulationParticipant != null) {
            regulationParticipant.currentResult(agentId, tenantId).ifPresent(regResult ->
                    cognitiveJournal.record(new io.casehub.neocortex.cognition.journal.CognitiveEntry.RegulationDecided(
                            tenantId, agentId, tickEventRef, clock.instant(), regResult)));
        }

        if (config.appraisalEnabled() && appraisalParticipant != null && observation != null) {
            appraisalParticipant.currentResult(agentId, tenantId).ifPresent(r -> {
                if (config.moodEnabled()) {
                    bridgeAppraisalToMood(r, agentId, tenantId);
                }
                if (config.drivesEnabled()) {
                    var driveDeltas = io.casehub.neocortex.cognition.drive.AppraisalDriveModulator.modulate(r.emotions());
                    var driveDescriptions = io.casehub.neocortex.cognition.drive.AppraisalDriveModulator.dominantContributions(r.emotions());
                    drives.recordAppraisalModulation(agentId, tenantId, driveDeltas, driveDescriptions);
                }
            });
            if (config.moodEnabled()) {
                safeRun(() -> tickMood(agentId, tenantId));
                mood.currentMood(agentId, tenantId).ifPresent(m -> cognitiveJournal.record(
                        new io.casehub.neocortex.cognition.journal.CognitiveEntry.MoodShifted(
                                tenantId, agentId, tickEventRef, clock.instant(),
                                null, new io.casehub.neocortex.memory.mood.MoodBaseline(m.pleasure(), m.arousal(), m.dominance()),
                                "post-appraisal")));
            }
            if (config.drivesEnabled() && descriptor != null) {
                safeRun(() -> drives.recomposeWithModulations(agentId, tenantId, descriptor));
            }
        }

        if (config.goalsEnabled() && goals != null && descriptor != null) {
            var goalResult = safeCall(() -> goals.tick(agentId, tenantId, descriptor));
            if (goalResult instanceof GoalProposalTick.Changes changes) {
                LOG.log(System.Logger.Level.DEBUG,
                        "Goal tick: {0} proposals, {1} abandonments",
                        changes.newProposals().size(), changes.abandonedGoalNames().size());
                var goalsFormed = changes.newProposals().stream()
                        .map(io.casehub.neocortex.cognition.goal.DriveGoalProposal::goalName).toList();
                var goalsRevised = new java.util.ArrayList<>(changes.abandonedGoalNames());
                changes.priorityAdjustments().forEach(a -> goalsRevised.add(a.goalName() + " → " + a.newPriority()));
                cognitiveJournal.record(new io.casehub.neocortex.cognition.journal.CognitiveEntry.GoalDecided(
                        tenantId, agentId, tickEventRef, clock.instant(), goalsFormed, List.copyOf(goalsRevised)));
            }
        }
        runCustomParticipants(CognitionPhase.TERMINAL, context);

        } finally {
            scopedView.remove();
            if (cognitiveJournal instanceof ScopedCognitiveJournal scoped) scoped.endScope();
        }

        if (pipelineSnapshotStore != null) {
            currentTrace(agentId, tenantId).ifPresent(trace ->
                    pipelineSnapshotStore.store(tenantId, agentId, tickNumber, clock.instant(), trace));
        }

        if (cacheEvictionScheduler != null) {
            cacheEvictionScheduler.onTick(tickNumber);
        }
    }


    @Override
    public void recordInteraction(String agentId, String tenantId,
                                  @Nullable String subjectId,
                                  String userMessage, String response) {
        recordInteraction(agentId, tenantId, subjectId, userMessage, response, null);
    }

    public void recordInteraction(String agentId, String tenantId,
                                  @Nullable String subjectId,
                                  String userMessage, String response,
                                  @Nullable CognitiveImpact impact) {
        if (config.moodEnabled()) {
            if (impact != null && impact.moodSignal() != null) {
                var sig = impact.moodSignal();
                lastMoodDelta.put(moodDeltaKey(agentId, tenantId),
                                  new double[]{sig.pleasureDelta(), sig.arousalDelta(), sig.dominanceDelta()});
                mood.record(sig, agentId, tenantId);
            } else if (!(config.appraisalEnabled() && appraisalParticipant != null)) {
                // One event, one mood input. When appraisal is live the tick has already moved
                // mood for this exchange; a second, separate mood appraisal of the same exchange
                // would count it twice.
                safeRun(() -> appraiseMood(agentId, tenantId, userMessage, response));
            }
        }

        var dynamics = this.interactionDynamics;
        if (subjectId != null && dynamics != null && config.interactionDynamicsEnabled()
            && response != null && !response.isBlank() && !subjectId.equals(agentId)) {
            safeRun(() -> dynamics.recordOwnTurn(agentId, tenantId, subjectId, response));
        }
        InteractionSignal derivedSignal = null;
        if (subjectId != null) {
            if (config.userModelEnabled() && userModel != null) {
                var signal = (impact != null && impact.userModelSignal() != null)
                             ? impact.userModelSignal()
                             : (derivedSignal = deriveQualitySignal(agentId, tenantId, userMessage));
                safeRun(() -> userModel.record(signal, agentId, subjectId, tenantId));
            }
            if (config.mentalModelEnabled() && mentalModel != null
                && (impact == null || !impact.suppressBdiExtraction())) {
                safeRun(() -> extractAndRecordMentalState(
                        agentId, subjectId, tenantId, userMessage));
            }
            if (config.strategyEnabled() && strategy != null) {
                if (impact != null && impact.strategySignal() != null) {
                    var strategySignal = impact.strategySignal();
                    safeRun(() -> strategy.record(strategySignal,
                                                  agentId, subjectId, tenantId));
                } else {
                    String caseId = (impact != null && impact.conversationId() != null)
                                    ? impact.conversationId() : null;
                    safeRun(() -> strategy.record(
                            new EngagementSignal.TurnOutcome(
                                    new EngagementEvent(agentId, subjectId,
                                                        tenantId, caseId,
                                                        idSource.next(),
                                                        clock.instant(),
                                                        userMessage.isBlank()
                                                        ? "[interaction]"
                                                        : userMessage,
                                                        null, Map.of(), true, null,
                                                        (int) response.length(),
                                                        null, null, null),
                                    Map.of(), response),
                            agentId, subjectId, tenantId));
                }
            }
            if (engagementPersister != null) {
                var engagementEvent = (impact != null && impact.strategySignal() instanceof EngagementSignal.TurnOutcome t)
                                      ? t.event()
                                      : new EngagementEvent(agentId, subjectId,
                                              tenantId,
                                              (impact != null && impact.conversationId() != null)
                                                  ? impact.conversationId() : null,
                                              idSource.next(),
                                              clock.instant(),
                                              userMessage.isBlank() ? "[interaction]" : userMessage,
                                              null, Map.of(), true, null,
                                              (int) response.length(),
                                              null, null, null);
                safeRun(() -> engagementPersister.accept(engagementEvent));
            }
        }
        if (dispositionSignalRecorder != null) {
            var quality = (impact != null && impact.userModelSignal() != null)
                          ? impact.userModelSignal().quality()
                          : (derivedSignal != null ? derivedSignal
                             : (derivedSignal = deriveQualitySignal(agentId, tenantId, userMessage))).quality();
            var appraised = new io.casehub.neocortex.cognition.personality.InteractionAppraised(
                    tenantId, agentId, subjectId, quality, clock.instant());
            safeRun(() -> dispositionSignalRecorder.onInteractionAppraised(appraised));
        }
    }

    public record CognitiveTickMetrics(long moodSuccess, long moodFallback, long moodSkipped, long moodError,
                                       long bdiSuccess, long bdiFallback, long bdiSkipped) {
        public long moodTotal() { return moodSuccess + moodFallback + moodSkipped + moodError; }
        public long bdiTotal() { return bdiSuccess + bdiFallback + bdiSkipped; }
        public double moodSuccessRate() { return moodTotal() == 0 ? 0 : (double) moodSuccess / moodTotal(); }
        public double moodSignalRate() { return moodTotal() == 0 ? 0 : (double) (moodSuccess + moodFallback) / moodTotal(); }
        public double bdiSuccessRate() { return bdiTotal() == 0 ? 0 : (double) bdiSuccess / bdiTotal(); }
    }

    public CognitiveTickMetrics tickMetrics() {
        return new CognitiveTickMetrics(
            moodSuccess.get(), moodFallback.get(), moodSkipped.get(), moodError.get(),
            bdiSuccess.get(), bdiFallback.get(), bdiSkipped.get());
    }

    public void seedMoodFallback(String agentId, double p, double a, double d) {
        lastMoodDelta.put(agentId, new double[]{p, a, d});
    }

    private static String moodDeltaKey(String agentId, String tenantId) {
        return agentId + ":" + tenantId;
    }

    /** The last mood delta for this agent in this tenant; falls back to an agent-only seed. */
    private double @Nullable [] moodDelta(String agentId, String tenantId) {
        var scoped = lastMoodDelta.get(moodDeltaKey(agentId, tenantId));
        return scoped != null ? scoped : lastMoodDelta.get(agentId);
    }

    private void appraiseMood(String agentId, String tenantId,
                              String userMessage, String response) {
        if (sessionPipeline == null) {
            applyMoodFallback(agentId, tenantId);
            return;
        }
        long t0 = System.nanoTime();
        try {
            var truncatedMsg = userMessage.length() > 200
                               ? userMessage.substring(0, 200) + "..." : userMessage;
            var truncatedResp = response.length() > 200
                                ? response.substring(0, 200) + "..." : response;
            var userPrompt = "Other person said:\n" + truncatedMsg
                             + "\n\nAgent responded:\n" + truncatedResp;
            var session = sessionPipeline.openSession("mood-appraisal-" + agentId + "-" + tenantId, AgentSessionInit.of(MOOD_APPRAISAL_PROMPT));
            var responseText = new StringBuilder();
            session.query(userPrompt).subscribe().asStream()
                .filter(e -> e instanceof AgentEvent.TextDelta)
                .map(e -> ((AgentEvent.TextDelta) e).text())
                .forEach(responseText::append);
            var json = responseText.toString();
            var jsonStart = json.indexOf('{');
            var jsonEnd = json.lastIndexOf('}');
            if (jsonStart >= 0 && jsonEnd > jsonStart) {
                json = json.substring(jsonStart, jsonEnd + 1);
                double p = extractDouble(json, "pleasure");
                double a = extractDouble(json, "arousal");
                double d = extractDouble(json, "dominance");
                var cause = extractJsonString(json, "cause");
                p = Math.clamp(p, -0.3, 0.3);
                a = Math.clamp(a, -0.3, 0.3);
                d = Math.clamp(d, -0.3, 0.3);
                lastMoodDelta.put(moodDeltaKey(agentId, tenantId), new double[]{p, a, d});
                mood.record(new MoodSignal.InteractionAppraisal(p, a, d,
                                                                cause.isEmpty() ? "interaction" : cause),
                            agentId, tenantId);
                moodSuccess.incrementAndGet();
                double fp = p; double fa = a; double fd = d;
                LOG.log(System.Logger.Level.INFO,
                        () -> "%s: mood-appraisal %dms P=%.3f A=%.3f D=%.3f cause=%s".formatted(
                                agentId, (System.nanoTime() - t0) / 1_000_000, fp, fa, fd, cause));
            }
        } catch (Exception e) {
            applyMoodFallback(agentId, tenantId);
            moodError.incrementAndGet();
            LOG.log(System.Logger.Level.WARNING, "Mood appraisal failed, applied fallback", e);
        }
    }

    private void applyMoodFallback(String agentId, String tenantId) {
        double[] prior = moodDelta(agentId, tenantId);
        if (prior == null) {
            moodSkipped.incrementAndGet();
            return;
        }
        double p = prior[0] * MOOD_FALLBACK_DECAY;
        double a = prior[1] * MOOD_FALLBACK_DECAY;
        double d = prior[2] * MOOD_FALLBACK_DECAY;
        prior[0] = p;
        prior[1] = a;
        prior[2] = d;
        if (Math.abs(p) < 0.01 && Math.abs(a) < 0.01 && Math.abs(d) < 0.01) {
            lastMoodDelta.remove(moodDeltaKey(agentId, tenantId));
            lastMoodDelta.remove(agentId);
            moodSkipped.incrementAndGet();
            return;
        }
        mood.record(new MoodSignal.InteractionAppraisal(p, a, d, "fallback"), agentId, tenantId);
        moodFallback.incrementAndGet();
    }

    /**
     * Whether the exchange went well or badly for the agent. Valence decides the sign; arousal
     * says how strongly it was felt, not which way. A hostile exchange is unpleasant and
     * arousing, and is negative. The valence is the exchange's appraised conduciveness when it
     * was appraised on this tick, otherwise the valence it moved mood by.
     */
    InteractionSignal deriveQualitySignal(String agentId, String tenantId,
                                          String userMessage) {
        Double pleasure = null;
        var    delta    = moodDelta(agentId, tenantId);
        // The event as appraised on this exchange: its conduciveness says whether it was good or
        // bad for the agent before habituation weakens how strongly that is felt. A repeated
        // insult is felt less each time but is still an insult; reading the faded felt valence
        // counted it as neutral once it fell inside the band, and familiarity grew with each
        // further insult (long-run audit, finding 9).
        var freshAppraisal = appraisalParticipant == null ? java.util.Optional.<io.casehub.neocortex.cognition.appraisal.AppraisalResult>empty()
                : appraisalParticipant.freshResult(agentId, tenantId);
        Double conduciveness = freshAppraisal
                .map(r -> r.secDimensions().get(io.casehub.neocortex.cognition.appraisal.SecDimensions.CONDUCIVENESS))
                .filter(Double::isFinite)
                .orElse(null);
        if (conduciveness != null) {
            pleasure = conduciveness;
        } else if (delta != null) {
            pleasure = delta[0];
        } else if (freshAppraisal.isPresent()) {
            var emotions = freshAppraisal.get().emotions();
            double total = emotions.stream().mapToDouble(e -> e.intensity()).sum();
            if (total > 0) {
                pleasure = emotions.stream().mapToDouble(e -> e.intensity() * e.pad().pleasure()).sum() / total;
            }
        }
        QualitySignal quality = QualitySignal.NEUTRAL;
        if (pleasure != null) {
            if (pleasure > QUALITY_VALENCE_BAND) {
                quality = QualitySignal.POSITIVE;
            } else if (pleasure < -QUALITY_VALENCE_BAND) {
                quality = QualitySignal.NEGATIVE;
            }
        }
        // How good or bad the exchange was is the size trust is updated by: the appraised
        // conduciveness when there is one, otherwise the default size.
        if (conduciveness != null) {
            // When the appraisal read the relationship, its size already carries the history with the
            // other; trust then does not discount the gain by wariness again (rationale §10.4).
            boolean relationshipAppraised = appraisalParticipant.freshAppraisalReadRelationship(agentId, tenantId);
            return new InteractionSignal.CustomSignal(userMessage, quality, Math.abs(conduciveness),
                                                      relationshipAppraised);
        }
        return new InteractionSignal.CustomSignal(userMessage, quality);
    }

    /** Valence inside this band is too weak to call the exchange good or bad. */
    private static final double QUALITY_VALENCE_BAND = 0.05;

    public void deferredBdiExtraction(String agentId, String subjectId,
                                       String tenantId, String utterance) {
        if (config.mentalModelEnabled() && mentalModel != null) {
            extractAndRecordMentalState(agentId, subjectId, tenantId, utterance);
        }
    }

    private void extractAndRecordMentalState(String agentId, String subjectId,
                                             String tenantId, String utterance) {
        if (sessionPipeline != null) {
            long t0 = System.nanoTime();
            try {
                var truncated = utterance.length() > 500
                                ? utterance.substring(0, 500) + "..." : utterance;
                var userPrompt = "What " + subjectId + " said:\n" + truncated;
                var session = sessionPipeline.openSession("bdi-extraction-" + agentId + "-" + tenantId, AgentSessionInit.of(BDI_EXTRACTION_PROMPT));
                var responseText = new StringBuilder();
                session.query(userPrompt).subscribe().asStream()
                    .filter(e -> e instanceof AgentEvent.TextDelta)
                    .map(e -> ((AgentEvent.TextDelta) e).text())
                    .forEach(responseText::append);
                var json = responseText.toString();
                recordExtractedSignals(agentId, subjectId, tenantId, json);
                bdiSuccess.incrementAndGet();
                LOG.log(System.Logger.Level.INFO,
                        () -> "%s: bdi-extraction %dms".formatted(
                                agentId, (System.nanoTime() - t0) / 1_000_000));
                return;
            } catch (Exception e) {
                bdiFallback.incrementAndGet();
                LOG.log(System.Logger.Level.WARNING,
                        "LLM BDI extraction failed, falling back to heuristic", e);
            }
        } else {
            bdiSkipped.incrementAndGet();
        }
        mentalModel.record(new MentalStateSignal.VerbalCue(
                utterance.length() > 100 ? utterance.substring(0, 100) : utterance,
                CueType.BELIEF_STATEMENT), agentId, subjectId, tenantId);
    }

    private static final com.fasterxml.jackson.databind.ObjectMapper BDI_JSON = new com.fasterxml.jackson.databind.ObjectMapper();

    private void recordExtractedSignals(String agentId, String subjectId,
                                        String tenantId, String json) {
        var jsonStart = json.indexOf('{');
        var jsonEnd = json.lastIndexOf('}');
        if (jsonStart < 0 || jsonEnd < 0) return;
        json = json.substring(jsonStart, jsonEnd + 1);
        try {
            var tree = BDI_JSON.readTree(json);
            recordSignalArray(agentId, subjectId, tenantId, tree, "beliefs", CueType.BELIEF_STATEMENT);
            recordSignalArray(agentId, subjectId, tenantId, tree, "desires", CueType.DESIRE_EXPRESSION);
            recordSignalArray(agentId, subjectId, tenantId, tree, "intentions", CueType.INTENTION_DECLARATION);
        } catch (Exception e) {
            LOG.log(System.Logger.Level.WARNING, "Failed to parse BDI JSON", e);
        }
    }

    private void recordSignalArray(String agentId, String subjectId,
                                   String tenantId, com.fasterxml.jackson.databind.JsonNode tree,
                                   String arrayName, CueType cueType) {
        var array = tree.get(arrayName);
        if (array == null || !array.isArray()) return;
        for (var item : array) {
            var textNode = item.get("text");
            if (textNode != null && textNode.isTextual() && !textNode.asText().isEmpty()) {
                mentalModel.record(new MentalStateSignal.VerbalCue(textNode.asText(), cueType),
                                   agentId, subjectId, tenantId);
            }
        }
    }

    private static double extractDouble(String json, String key) {
        var pattern = Pattern.compile("\"" + key + "\"\\s*:\\s*(-?\\d+\\.?\\d*)");
        var matcher = pattern.matcher(json);
        return matcher.find() ? Double.parseDouble(matcher.group(1)) : 0.0;
    }

    private static String extractJsonString(String json, String key) {
        var pattern = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]+)\"");
        var matcher = pattern.matcher(json);
        return matcher.find() ? matcher.group(1) : "";
    }

    private volatile boolean searchBudgetConfigured;
    private volatile boolean curiosityConfigured;
    private volatile boolean cognitiveProfileConfigured;
    private volatile boolean domainActivationConfigured;

    /**
     * Lists every cognitive capability with its flag and whether this pipeline has anything
     * wired behind it. A capability that is enabled but not wired silently does nothing, so
     * hosts should log this at start-up and record it with every measured run.
     *
     * <p>"Wired" means the collaborator is present. It cannot tell a real implementation from
     * a no-op default bean, and it does not mean the host ticks or renders the capability.
     */
    public List<CapabilityStatus> capabilityManifest() {
        var c = config;
        boolean store = mindMapStore != null;
        boolean appraisal = appraisalParticipant != null;
        var out = new ArrayList<CapabilityStatus>();
        for (var subsystem : CognitionConfig.Subsystem.values()) {
            boolean enabled = c.isEnabled(subsystem);
            out.add(switch (subsystem) {
                case MOOD -> CapabilityStatus.flagged(subsystem, enabled, mood != null, "mood orchestrator");
                case DRIVES -> CapabilityStatus.flagged(subsystem, enabled, drives != null, "drive orchestrator; ticks only when a descriptor is passed");
                case MENTAL_MODEL -> CapabilityStatus.flagged(subsystem, enabled, mentalModel != null, "mental-model orchestrator");
                case USER_MODEL -> CapabilityStatus.flagged(subsystem, enabled, userModel != null, "user-model orchestrator");
                case STRATEGY -> CapabilityStatus.flagged(subsystem, enabled, strategy != null, "strategy orchestrator");
                case NARRATIVE -> CapabilityStatus.flagged(subsystem, enabled, narrative != null, "narrative orchestrator");
                case GOALS -> CapabilityStatus.flagged(subsystem, enabled, goals != null, "goal orchestrator; ticks only when a descriptor is passed");
                case MEMORY_HYGIENE -> CapabilityStatus.flagged(subsystem, enabled, memoryHygiene != null, "memory-hygiene orchestrator");
                case INNER_LIFE -> CapabilityStatus.flagged(subsystem, enabled, innerLife != null, "inner-life orchestrator; the host must call it, tick() does not");
                case DIRECTIVE_PROMPTS -> CapabilityStatus.flagged(subsystem, enabled, true, "rendering option");
                case CHARACTER_DRIVES -> CapabilityStatus.flagged(subsystem, enabled, store, "MindMap store; section is suppressed while appraisal is live");
                case NEEDS_PYRAMID -> CapabilityStatus.flagged(subsystem, enabled, store, "MindMap store");
                case ATTENTION -> CapabilityStatus.flagged(subsystem, enabled, attentionMediator != null, "attention mediator");
                case TEMPORAL_FOCUS -> CapabilityStatus.flagged(subsystem, enabled, temporalFocus != null, "temporal-focus orchestrator");
                case REFLECTION -> CapabilityStatus.flagged(subsystem, enabled, reflectionOrchestrator != null, "reflection-retrieval orchestrator");
                case CONSOLIDATION -> CapabilityStatus.flagged(subsystem, enabled, consolidationMediator != null, "consolidation mediator");
                case ENTITY_KNOWLEDGE, PERSPECTIVE_COMPARISON -> CapabilityStatus.flagged(subsystem, enabled, cognitiveProfileConfigured, "cognitive profile");
                case DOMAIN_ACTIVATION -> CapabilityStatus.flagged(subsystem, enabled, domainActivationConfigured, "domain activation + MindMap store");
                case APPRAISAL -> CapabilityStatus.flagged(subsystem, enabled, appraisal, "appraisal participant; needs an observation on tick()");
                case SALIENCE -> CapabilityStatus.flagged(subsystem, enabled, appraisal, "appraisal participant");
                case BEHAVIORAL -> CapabilityStatus.flagged(subsystem, enabled, store, "MindMap store; attractors come from consolidation");
                case SUB_THOUGHTS -> CapabilityStatus.flagged(subsystem, enabled, subThoughtParticipant != null, "sub-thought participant");
                case OTHER_MODEL -> CapabilityStatus.flagged(subsystem, enabled, store, "MindMap store");
                case REGULATION -> CapabilityStatus.flagged(subsystem, enabled, regulationParticipant != null, "regulation participant; needs appraisal");
                case COPING -> CapabilityStatus.flagged(subsystem, enabled, copingWired, "coping loop; needs regulation, an appraisal strategy and a session pipeline");
                case SITUATIONAL_PERSONALITY -> CapabilityStatus.flagged(subsystem, enabled, situationalPersonalityParticipant != null, "situational-personality participant");
                case DISSONANCE -> CapabilityStatus.flagged(subsystem, enabled,
                        dissonanceParticipant != null && dissonancePhase != null && dissonancePhase.config().enabled(),
                        "dissonance participant and an enabled detection phase (casehub.cognition.dissonance.enabled)");
                case INTERACTION_DYNAMICS -> CapabilityStatus.flagged(subsystem, enabled,
                        interactionDynamics != null && appraisal,
                        "interaction dynamics + appraisal; acts on ticks that carry an observation and a target");
                case SOCIAL_INFERENCE -> CapabilityStatus.flagged(subsystem, enabled,
                        socialBeliefs != null,
                        "social inference; acts for agents registered with it");
                case ANTICIPATION -> CapabilityStatus.flagged(subsystem, enabled,
                        anticipationParticipant != null,
                        "standing prospects over the MindMap store; pulls on mood when mood is on");
            });
        }
        out.add(CapabilityStatus.unflagged("search-budget", searchBudgetConfigured, "search-budget participant"));
        out.add(CapabilityStatus.unflagged("curiosity-section", curiosityConfigured, "curiosity drive + channel computer"));
        out.add(CapabilityStatus.unflagged("theory-of-mind", theoryOfMindBridge != null && mentalModel != null && appraisal, "bridge + mental model + appraisal"));
        out.add(CapabilityStatus.unflagged("gut-feeling", gutFeelingParticipant != null, "gut-feeling participant"));
        out.add(CapabilityStatus.optIn("proactive-regulation", proactiveRegulationParticipant != null,
                "proactive-regulation participant; opt-in (builder proactiveRegulation(...), factory casehub.cognition.proactive-regulation.enabled); acts on ticks whose regulation context names a location"));
        out.add(CapabilityStatus.unflagged("cognitive-goals", cognitiveGoalOrchestrator != null && goalEmotionMoodBridge != null,
                "cognitive goal orchestrator (MindMap GOAL nodes -> goal emotions) + goal-emotion mood bridge"));
        out.add(CapabilityStatus.unflagged("caps-engine", regulationCapsEngine != null,
                "CAPS engine: per-tick settlement, regulation cascade, CAPS learning; agents are initialised from their descriptor on first tick"));
        out.add(CapabilityStatus.unflagged("resource-pool", cognitiveResourcePool != null, "shared fatigue pool"));
        out.add(CapabilityStatus.unflagged("journal", cognitiveJournal != io.casehub.neocortex.cognition.journal.CognitiveJournal.NOOP, "per-tick cognitive journal"));
        out.add(CapabilityStatus.unflagged("snapshot-store", pipelineSnapshotStore != null, "per-tick pipeline snapshots"));
        out.add(CapabilityStatus.unflagged("cache-eviction", cacheEvictionScheduler != null, "idle-state eviction"));
        boolean emergent = lintGate.emergent();
        out.add(CapabilityStatus.unflagged("character-source", true, emergent
                ? "EMERGENT: no author briefing, voice, archetype or soft constraint in any prompt; character from memories, emotions and personality facets"
                : "BRIEFED: descriptor briefing, voice and soft constraints reach the prompts (opt-in)"));
        out.add(CapabilityStatus.unflagged("emergent-lint", lintGate.active(), emergent
                ? "policy " + lintGate.policy() + ": host sections, standing context and inner-life prompts checked for briefing and scripting"
                : "not applied in BRIEFED mode"));
        return List.copyOf(out);
    }

    private final Set<String> observedTom = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static String tomKey(String agentId, String subjectId, String tenantId) {
        return agentId + "\u0000" + subjectId + "\u0000" + tenantId;
    }

    /**
     * Records what {@code agentId} infers about {@code subjectId} from directly observing them
     * (their behaviour, the threat they are under). A reading that rests on observation takes
     * precedence over the tick's own inference from how an exchange felt.
     */
    public void recordObservedTomPosterior(String agentId, String subjectId, String tenantId,
                                           io.casehub.neocortex.cognition.mentalmodel.TheoryOfMindPosterior posterior) {
        if (mentalModel == null) {return;}
        observedTom.add(tomKey(agentId, subjectId, tenantId));
        mentalModel.recordTomPosterior(agentId, subjectId, tenantId, posterior);
    }

    /** Names of capabilities whose flag is on but which have nothing wired behind them. */
    public List<String> enabledButUnwired() {
        return capabilityManifest().stream()
                                   .filter(s -> s.flagged() && s.enabled() && !s.wired())
                                   .map(CapabilityStatus::name)
                                   .toList();
    }

    public CognitionConfig config() { return config; }
    public MoodOrchestrator mood() { return mood; }
    public DriveOrchestrator drives() { return drives; }
    public @Nullable UserModelOrchestrator userModel() { return userModel; }
    public @Nullable MentalModelOrchestrator mentalModel() { return mentalModel; }
    public @Nullable StrategyLearningOrchestrator strategy() { return strategy; }
    public @Nullable NarrativeOrchestrator narrative() { return narrative; }
    public @Nullable GoalProposalOrchestrator goals() { return goals; }
    public @Nullable MemoryHygieneOrchestrator memoryHygiene() { return memoryHygiene; }
    public @Nullable InnerLifeOrchestrator innerLife() { return innerLife; }
    /** Briefing of the most recently ticked agent. Prefer {@link #briefing(String, String)}. */
    public @Nullable AttentionBriefing lastBriefing() { var v = view(); return v != null ? v.briefing() : null; }
    /** Descriptor of the most recently ticked agent. Prefer {@link #descriptor(String, String)}. */
    public @Nullable AgentDescriptor lastDescriptor() { var v = view(); return v != null ? v.descriptor() : null; }

    public @Nullable AttentionBriefing briefing(String agentId, String tenantId) {
        var v = viewOf(agentId, tenantId);
        return v != null ? v.briefing() : null;
    }

    public @Nullable AgentDescriptor descriptor(String agentId, String tenantId) {
        var v = viewOf(agentId, tenantId);
        return v != null ? v.descriptor() : null;
    }

    /** Drive categories currently activated for the given agent. */
    public java.util.List<String> activatedDriveCategories(String agentId, String tenantId) {
        return withView(viewOf(agentId, tenantId), this::activatedDriveCategories);
    }

    /** Drive intensities for the given agent. */
    public java.util.Map<String, Double> driveIntensities(String agentId, String tenantId) {
        return withView(viewOf(agentId, tenantId), this::driveIntensities);
    }

    /** Per-axis drive evaluations for the given agent. */
    public java.util.List<io.casehub.neocortex.cognition.drive.DriveEvaluation> driveEvaluations(String agentId, String tenantId) {
        return withView(viewOf(agentId, tenantId), this::driveEvaluations);
    }

    public java.util.List<String> activatedDriveCategories() {
        var agentView = view();
        if (appraisalParticipant == null || agentView == null) {
            return List.of();
        }
        String lastAgentId = agentView.agentId();
        String lastTenantId = agentView.tenantId();
        var thresholds = appraisalParticipant.thresholds();
        var activated  = new java.util.LinkedHashSet<String>();

        if (drives != null) {
            var profileOpt = drives.currentDrives(lastAgentId, lastTenantId);
            if (profileOpt.isPresent()) {
                profileOpt.get().allDrives().stream()
                          .filter(d -> d.intensity() > thresholds.driveActivationThreshold())
                          .map(io.casehub.neocortex.cognition.appraisal.Drive::name)
                          .forEach(activated::add);
            }
        }

        appraisalParticipant.currentConcernSalience(lastAgentId, lastTenantId)
                            .entrySet().stream()
                            .filter(e -> e.getValue() > thresholds.concernSalienceThreshold())
                            .map(java.util.Map.Entry::getKey)
                            .forEach(activated::add);

        return List.copyOf(activated);
    }

    public java.util.Map<String, Double> driveIntensities() {
        var agentView = view();
        if (drives == null || agentView == null) {
            return Map.of();
        }
        String lastAgentId = agentView.agentId();
        String lastTenantId = agentView.tenantId();
        var profileOpt = drives.currentDrives(lastAgentId, lastTenantId);
        if (profileOpt.isEmpty()) return Map.of();
        var intensities = new java.util.LinkedHashMap<String, Double>();
        for (var di : profileOpt.get().drives().entrySet()) {
            intensities.put(di.getKey().name().toLowerCase(), di.getValue().intensity());
        }
        return java.util.Map.copyOf(intensities);
    }

    public java.util.List<io.casehub.neocortex.cognition.drive.DriveEvaluation> driveEvaluations() {
        var agentView = view();
        if (drives == null || agentView == null) {
            return List.of();
        }
        String lastAgentId = agentView.agentId();
        String lastTenantId = agentView.tenantId();
        double threshold = appraisalParticipant != null
                           ? appraisalParticipant.thresholds().driveActivationThreshold()
                           : io.casehub.neocortex.cognition.appraisal.AppraisalThresholds.defaults().driveActivationThreshold();
        return drives.lastDriveEvaluations(lastAgentId, lastTenantId).stream()
                     .map(e -> e.withActivated(e.composedIntensity() > threshold))
                     .toList();
    }


    public List<CognitionPromptRenderer> promptSections(String agentId, String tenantId) {
        var agentView = viewOf(agentId, tenantId);
        if (agentView == null) return List.of();
        return withView(agentView, this::promptSectionsInternal);
    }

    /**
     * Sections for the most recently ticked agent. Only correct for a core that serves one
     * agent; with several agents use {@link #promptSections(String, String)}.
     */
    public List<CognitionPromptRenderer> promptSections() {
        return promptSectionsInternal();
    }

    private List<CognitionPromptRenderer> promptSectionsInternal() {
        var sections = new ArrayList<CognitionPromptRenderer>();
        var agentView = view();
        var desc     = agentView != null ? agentView.descriptor() : null;
        var lastBriefing = agentView != null ? agentView.briefing() : null;
        var lastConsolidationArtifacts = agentView != null ? agentView.consolidationArtifacts() : null;
        String lastAgentId = agentView != null ? agentView.agentId() : null;
        String lastTenantId = agentView != null ? agentView.tenantId() : null;
        // Soft constraints are author rules for how the character behaves: briefed characters only.
        if (lintGate.source() == io.casehub.neocortex.cognition.character.CharacterSource.BRIEFED
            && desc != null && desc.constraints() != null && !desc.constraints().isEmpty()) {
            var softConstraints = desc.constraints().stream()
                                      .filter(c -> c.severity() != ConstraintSeverity.HARD)
                                      .toList();
            if (!softConstraints.isEmpty()) {
                sections.add(new ConstraintPromptSection(softConstraints));
            }
        }
        var appraisalActive = config.appraisalEnabled() && appraisalParticipant != null;
        if (isEnabled(config.moodEnabled(), AttentionRelevance.MOOD) && !appraisalActive) {
            sections.add(new MoodPromptSection(mood));
        }
        if (isEnabled(config.drivesEnabled(), AttentionRelevance.DRIVES)) {
            sections.add(new DrivePromptSection(drives));
        }
        if (config.narrativeEnabled() && narrative != null) {
            sections.add(new NarrativePromptSection(narrative));
        }
        if (isEnabled(config.userModelEnabled(), AttentionRelevance.USER_MODEL) && userModel != null) {
            sections.add(new UserModelPromptSection(userModel));
        }
        if (isEnabled(config.mentalModelEnabled(), AttentionRelevance.MENTAL_MODEL) && mentalModel != null) {
            sections.add(new MentalModelPromptSection(mentalModel));
        }
        if (config.subThoughtsEnabled() && subThoughtParticipant != null) {
            sections.add(new io.casehub.neocortex.cognition.subthought.SubThoughtPromptSection(subThoughtParticipant));
        }
        if (config.strategyEnabled() && strategy != null) {
            sections.add(new StrategyPromptSection(strategy));
        }
        if (isEnabled(config.goalsEnabled(), AttentionRelevance.GOALS) && goals != null) {
            var cogGoals = participant(io.casehub.neocortex.cognition.goal.CognitiveGoalOrchestrator.class);
            sections.add(new EmergentGoalPromptSection(goals, cogGoals, cognitiveGoalConfig));
        }
        if (appraisalActive) {
            sections.add(new AppraisalPromptSection(appraisalParticipant));
            sections.add(new ChannelEmphasisPromptSection(appraisalParticipant));
        }
        if (config.characterDrivesEnabled() && !appraisalActive && mindMapStore != null) {
            sections.add(new CharacterDrivePromptSection(mindMapStore));
        }
        if (config.needsPyramidEnabled() && mindMapStore != null) {
            sections.add(new NeedsPyramidPromptSection(mindMapStore, needTierMapping));
        }
        if (config.behavioralEnabled() && mindMapStore != null) {
            java.util.function.BiFunction<String, String, java.util.Optional<java.util.Map<String, Double>>> classificationAcc =
                    appraisalParticipant != null ? appraisalParticipant::freshInputActivations : (a, t) -> java.util.Optional.empty();
            java.util.function.BiFunction<String, String, java.util.Optional<io.casehub.neocortex.cognition.habit.ArousalContext>> arousalAcc = (agentId, tenantId) -> {
                var moodState = mood.currentMood(agentId, tenantId).orElse(null);
                if (moodState == null) return java.util.Optional.empty();
                double baseline = effectiveDefaults != null
                        ? effectiveDefaults.forAgentOrDefaults(tenantId, agentId).moodBaseline().arousal() : 0.0;
                return java.util.Optional.of(new io.casehub.neocortex.cognition.habit.ArousalContext(moodState.arousal(), baseline));
            };
            java.util.Map<String, java.util.Set<String>> competitionMap;
            if (regulationCapsEngine != null) {
                var groups = new java.util.HashMap<String, java.util.Set<String>>();
                for (var group : regulationCapsEngine.topology().competitionGroups()) {
                    var memberSet = new java.util.HashSet<>(group.members());
                    for (String member : group.members()) groups.put(member, memberSet);
                }
                competitionMap = java.util.Map.copyOf(groups);
            } else {
                competitionMap = java.util.Map.of();
            }
            java.util.function.Supplier<java.util.Map<String, java.util.Set<String>>> competitionAcc = () -> competitionMap;
            java.util.function.BiFunction<String, String, io.casehub.neocortex.cognitive.index.HabitDefaults> habitDefaultsAcc =
                    effectiveDefaults != null
                            ? (a, t) -> { var d = effectiveDefaults.forAgent(t, a); return d != null ? d.habitDefaults() : null; }
                            : null;
            sections.add(new BehavioralPromptSection(mindMapStore, gutFeelingParticipant, null,
                    classificationAcc, arousalAcc, competitionAcc, habitConfig, habitDefaultsAcc));
        }
        if (config.dissonanceEnabled() && dissonancePhase != null && lastAgentId != null) {
            var tensions = dissonancePhase.activeTensionSnapshots(lastAgentId, lastTenantId);
            if (!tensions.isEmpty()) {
                sections.add(new io.casehub.neocortex.cognition.dissonance.DissonancePromptSection(
                        tensions, dissonancePhase.config()));
            }
        }
        if (config.situationalPersonalityEnabled() && situationalPersonalityParticipant != null) {
            sections.add(new io.casehub.neocortex.cognition.situational.ShadowArchetypePromptSection(
                    situationalPersonalityParticipant::currentSnapshot,
                    mindMapStore,
                    io.casehub.neocortex.cognition.situational.ShadowFrameConfig.defaults(),
                    null));
        }
        if (config.otherModelEnabled() && mindMapStore != null) {
            sections.add(new OtherModelPromptSection(mindMapStore));
        }
        if (config.interactionDynamicsEnabled() && interactionDynamics != null) {
            sections.add(new io.casehub.neocortex.cognition.interaction.InteractionDynamicsPromptSection(interactionDynamics));
        }
        if (config.socialInferenceEnabled() && socialBeliefs != null) {
            sections.add(new io.casehub.neocortex.cognition.social.SocialBeliefsPromptSection(socialBeliefs));
        }
        if (config.anticipationEnabled() && anticipationParticipant != null) {
            sections.add(new io.casehub.neocortex.cognition.anticipation.AnticipationPromptSection(
                    anticipationParticipant, anticipationClock != null ? anticipationClock : clock));
        }
        if (config.attentionEnabled() && lastBriefing != null) {
            sections.add(new AttentionPromptSection(lastBriefing));
        }
        if (config.consolidationEnabled() && lastConsolidationArtifacts != null
            && !lastConsolidationArtifacts.isEmpty()) {
            sections.add(new ConsolidationPromptSection(lastConsolidationArtifacts));
        }
        if (config.temporalFocusEnabled() && temporalFocus != null) {
            var items = lastAgentId != null ? temporalFocus.lastFocus(lastAgentId, lastTenantId) : temporalFocus.lastFocus();
            if (!items.isEmpty()) {
                sections.add(new TemporalFocusPromptSection(items));
            }
        }
        if (config.reflectionEnabled() && reflectionOrchestrator != null) {
            var reflections = lastAgentId != null
                              ? reflectionOrchestrator.lastReflections(lastAgentId, lastTenantId)
                              : reflectionOrchestrator.lastReflections();
            if (!reflections.isEmpty()) {
                sections.add(new ReflectionPromptSection(reflections));
            }
        }
        if (sectionCustomizer != null) {
            sections = new ArrayList<>(sectionCustomizer.apply(sections));
        }
        if (lintGate.active()) {
            // Sections a host added through a customizer are checked for briefing and scripting when
            // rendered; the module's own sections are fixed wording over state, linted by its tests.
            final AgentDescriptor lintDescriptor = desc;
            var linted = new ArrayList<CognitionPromptRenderer>(sections.size());
            for (var section : sections) {
                linted.add(lintHostSections(section, () -> lintDescriptor));
            }
            sections = linted;
        }
        if (config.directivePrompts()) {
            return sections.stream()
                .map(DirectiveSection::wrap)
                .sorted(java.util.Comparator.comparingInt(s ->
                    s.blockTag() != null ? s.blockTag().sortOrdinal() : 999))
                .toList();
        }
        return sections;
    }

    /**
     * The section with every host-contributed renderer inside it wrapped by the lint, keeping the
     * module's own wrappers (entity rendering, directive preface) outermost.
     */
    private CognitionPromptRenderer lintHostSections(CognitionPromptRenderer section,
                                                     java.util.function.Supplier<@Nullable AgentDescriptor> descriptor) {
        if (section instanceof io.casehub.neocortex.cognition.character.EmergentLintGate.LintedSection) {return section;}
        if (section instanceof DirectiveSection ds) {
            var inner = lintHostSections(ds.delegate(), descriptor);
            return inner == ds.delegate() ? section : DirectiveSection.wrap(inner);
        }
        if (section instanceof io.casehub.neocortex.cognition.prompt.EntityRenderingSection ers) {
            var inner = lintHostSections(ers.delegate(), descriptor);
            return inner == ers.delegate() ? section
                    : new io.casehub.neocortex.cognition.prompt.EntityRenderingSection(inner, ers.identityLookup());
        }
        return io.casehub.neocortex.cognition.character.ModuleCode.isOwn(section.getClass())
               ? section : lintGate.lintHostSection(section, descriptor);
    }

    /**
     * Sets which kind of character this pipeline runs. EMERGENT (the default): the character comes
     * from memories, emotions and personality facets, and no author briefing, voice, archetype or soft
     * constraint reaches any prompt this module builds. BRIEFED: those reach the prompts as before.
     * Propagates to the inner-life orchestrator; logs once at INFO when set to BRIEFED.
     */
    public void setCharacterSource(io.casehub.neocortex.cognition.character.CharacterSource source) {
        lintGate.setSource(source);
        if (innerLife != null) {innerLife.setCharacterSource(source);}
        if (source == io.casehub.neocortex.cognition.character.CharacterSource.BRIEFED) {
            System.getLogger(CognitionCore.class.getName()).log(System.Logger.Level.INFO,
                    "Cognition pipeline running BRIEFED: descriptor briefings, voice and soft constraints reach the prompts; the emergent lint is not applied");
        }
    }

    public io.casehub.neocortex.cognition.character.CharacterSource characterSource() {
        return lintGate.source();
    }

    /** The run-time lint policy for EMERGENT mode (OFF / WARN / FAIL). */
    public void setEmergentLint(io.casehub.neocortex.cognition.character.LintPolicy policy) {
        lintGate.setPolicy(policy);
    }

    /** The pipeline's run-time lint, for host code that assembles prompts of its own. */
    public io.casehub.neocortex.cognition.character.EmergentLintGate emergentLintGate() {
        return lintGate;
    }

    /** A system-prompt renderer in this pipeline's character source. */
    public io.casehub.neocortex.cognition.prompt.CognitiveSystemPromptRenderer systemPromptRenderer() {
        return new io.casehub.neocortex.cognition.prompt.CognitiveSystemPromptRenderer(config, lintGate.source());
    }

    public void setSectionCustomizer(UnaryOperator<List<CognitionPromptRenderer>> customizer) {
        this.sectionCustomizer = customizer;
    }

    public void chainSectionCustomizer(UnaryOperator<List<CognitionPromptRenderer>> next) {
        var prev = this.sectionCustomizer;
        this.sectionCustomizer = prev == null
                                 ? next
                                 : sections -> next.apply(new ArrayList<>(prev.apply(sections)));
    }

    public void setAppraisalParticipant(AppraisalTickParticipant appraisalParticipant) {
        this.appraisalParticipant = appraisalParticipant;
        if (appraisalParticipant != null) {appraisalParticipant.setLintGate(lintGate);}
    }

    public @Nullable AppraisalTickParticipant appraisalParticipant() {
        return appraisalParticipant;
    }
    public @Nullable String lastTargetAgentId() {
        var v = view();
        return v != null ? v.targetAgentId() : null;
    }


    public void configureAppraisal(
            io.casehub.neocortex.cognition.appraisal.AppraisalStrategy appraisalStrategy,
            io.casehub.neocortex.cognition.appraisal.SalienceStrategy salienceStrategy,
            io.casehub.neocortex.cognitive.index.@Nullable EffectiveCognitiveDefaults effectiveDefaults) {
        configureAppraisal(appraisalStrategy, salienceStrategy, effectiveDefaults, null);
    }

    public void configureAppraisal(
            io.casehub.neocortex.cognition.appraisal.AppraisalStrategy appraisalStrategy,
            io.casehub.neocortex.cognition.appraisal.SalienceStrategy salienceStrategy,
            io.casehub.neocortex.cognitive.index.@Nullable EffectiveCognitiveDefaults effectiveDefaults,
            io.casehub.neocortex.caps.@Nullable SituationClassifier situationClassifier) {
        this.regulationAppraisalStrategy = appraisalStrategy;
        this.appraisalParticipant = new io.casehub.neocortex.cognition.appraisal.AppraisalTickParticipant(
                salienceStrategy, appraisalStrategy, drives, mood, effectiveDefaults, config, mindMapStore,
                io.casehub.neocortex.cognition.appraisal.AppraisalThresholds.defaults(), situationClassifier);
        this.appraisalParticipant.setClock(clock);
        this.appraisalParticipant.setLintGate(lintGate);
        if (userModel != null && config.userModelEnabled()) {
            // The appraisal is told the relationship in graded terms (trust, how well known, how warmly
            // held, an unrecovered betrayal) from the one user-model state.
            var um = userModel;
            this.appraisalParticipant.setPartnerStandingSource((agentId, partnerId, tenantId) -> {
                var profile = um.currentProfile(agentId, partnerId, tenantId);
                var trust = um.relationalTrust(agentId, partnerId, tenantId);
                return profile == null && trust == null ? null
                       : new io.casehub.neocortex.cognition.appraisal.PartnerStanding(partnerId, profile, trust);
            });
        }
        if (appraisalStrategy instanceof io.casehub.neocortex.cognition.appraisal.LlmAppraisalStrategy llm) {
            // The onset it stamps on each emotion is read by fading and prospect settling.
            llm.setClock(clock);
        }
        if (interactionDynamics != null) {
            this.appraisalParticipant.setClock(interactionDynamics.clock());
            this.appraisalParticipant.setInteractionDynamics(interactionDynamics);
        }
        addParticipant(CognitionPhase.DERIVED, this.appraisalParticipant);
    }

    public void configureAppraisal(
            io.casehub.neocortex.cognition.appraisal.AppraisalStrategy appraisalStrategy,
            io.casehub.neocortex.cognition.appraisal.SalienceStrategy salienceStrategy) {
        configureAppraisal(appraisalStrategy, salienceStrategy, this.effectiveDefaults);
    }


    public void configureDissonance(io.casehub.neocortex.cognition.dissonance.DissonanceDetectionPhase phase,
                                    io.casehub.neocortex.cognition.dissonance.DissonanceDetectionConfig dissonanceConfig) {
        this.dissonancePhase       = phase;
        this.dissonanceParticipant = new io.casehub.neocortex.cognition.dissonance.DissonanceTickParticipant(
                phase, dissonanceConfig, mood, attentionMediator);
        this.dissonanceParticipant.setClock(clock);
        addParticipant(CognitionPhase.DERIVED, this.dissonanceParticipant);
    }

    /** Sets the shared resource pool handed to regulation (and search budget). Call before configureRegulation. */
    public void setCognitiveResourcePool(@Nullable CognitiveResourcePool cognitiveResourcePool) {
        this.cognitiveResourcePool = cognitiveResourcePool;
        if (interactionDynamics != null) {
            interactionDynamics.setResourcePool(cognitiveResourcePool);
        }
    }

    private io.casehub.neocortex.cognition.appraisal.@Nullable AppraisalStrategy regulationAppraisalStrategy;
    private io.casehub.neocortex.caps.@Nullable CapsEngine regulationCapsEngine;
    private final io.casehub.neocortex.cognition.prompt.observation.RegulationTracker regulationTracker =
            new io.casehub.neocortex.cognition.prompt.observation.RegulationTracker();
    private boolean copingWired;

    /**
     * Sets the CAPS engine regulation uses for its strategy cascade and for learning which
     * strategies work in which social context. Call before configureRegulation.
     */
    public void setRegulationCapsEngine(io.casehub.neocortex.caps.@Nullable CapsEngine capsEngine) {
        this.regulationCapsEngine = capsEngine;
    }

    /** Emotional-trajectory tracker shared between regulation and the observation builder. */
    public io.casehub.neocortex.cognition.prompt.observation.RegulationTracker regulationTracker() {
        return regulationTracker;
    }

    public void configureRegulation() {
        if (!config.regulationEnabled() || appraisalParticipant == null) {return;}
        var loadEstimator = new io.casehub.neocortex.cognition.regulation.CognitiveLoadEstimator(
                drives, goals, mentalModel);
        var generationPhase = sessionPipeline != null
                              ? new io.casehub.neocortex.cognition.regulation.EmotionRegulationGenerationPhase(
                                      sessionPipeline, loadEstimator)
                              : null;
        registerRegulation(generationPhase, loadEstimator, regulationCapsEngine, null);
    }

    public void configureRegulation(io.casehub.neocortex.cognition.regulation.EmotionRegulationGenerationPhase generationPhase) {
        if (!config.regulationEnabled() || appraisalParticipant == null) {return;}
        registerRegulation(generationPhase,
                           new io.casehub.neocortex.cognition.regulation.CognitiveLoadEstimator(drives, goals, mentalModel),
                           regulationCapsEngine, null);
    }

    public void configureRegulation(io.casehub.neocortex.caps.CapsEngine capsEngine,
                                    io.casehub.neocortex.cognition.regulation.RegulationCascadeConfig cascadeConfig) {
        if (!config.regulationEnabled() || appraisalParticipant == null) {return;}
        var loadEstimator = new io.casehub.neocortex.cognition.regulation.CognitiveLoadEstimator(
                drives, goals, mentalModel);
        var generationPhase = sessionPipeline != null
                              ? new io.casehub.neocortex.cognition.regulation.EmotionRegulationGenerationPhase(
                sessionPipeline, loadEstimator)
                              : null;
        registerRegulation(generationPhase, loadEstimator, capsEngine, cascadeConfig);
    }

    /**
     * The one place regulation is assembled, so every entry point passes the same collaborators:
     * load estimate, CAPS cascade, trajectory tracker, coping loop, goals, drives, attention,
     * the shared resource pool and mood. A collaborator the core does not have is passed as null
     * and that part of regulation stays off.
     */
    private void registerRegulation(
            io.casehub.neocortex.cognition.regulation.@Nullable EmotionRegulationGenerationPhase generationPhase,
            io.casehub.neocortex.cognition.regulation.CognitiveLoadEstimator loadEstimator,
            io.casehub.neocortex.caps.@Nullable CapsEngine capsEngine,
            io.casehub.neocortex.cognition.regulation.@Nullable RegulationCascadeConfig cascadeConfig) {
        io.casehub.neocortex.cognition.coping.CopingMicroLoop copingLoop = null;
        if (config.copingEnabled() && regulationAppraisalStrategy != null && sessionPipeline != null) {
            // Coping re-appraises the situation after each attempt (Lazarus & Folkman 1984), so it
            // needs the appraisal strategy and a model to generate the attempt.
            copingLoop = new io.casehub.neocortex.cognition.coping.CopingMicroLoop(
                    new io.casehub.neocortex.cognition.coping.CopingStrategyPredictor(),
                    new io.casehub.neocortex.cognition.coping.CopingGenerationPhase(sessionPipeline),
                    regulationAppraisalStrategy,
                    io.casehub.neocortex.cognition.coping.CopingConfig.defaults(),
                    cascadeConfig);
        }
        this.copingWired = copingLoop != null;

        // ORDERING: settlement MUST be registered after appraisal and before regulation.
        // CapsSettlementParticipant produces the per-tick settlement artifact that
        // regulation and situational personality consume.
        if (this.settlementParticipant != null) {
            var derived = customParticipants.get(CognitionPhase.DERIVED);
            if (derived != null) {derived.remove(this.settlementParticipant);}
        }
        if (capsEngine != null) {
            this.settlementParticipant = new io.casehub.neocortex.cognition.settlement.CapsSettlementParticipant(
                    appraisalParticipant, capsEngine, cognitiveJournal, config,
                    mindMapStore, regulationTracker, mood);
            this.settlementParticipant.setClock(clock);
            if (interactionDynamics != null) {
                this.settlementParticipant.setInteractionDynamics(interactionDynamics);
            }
            if (socialBeliefs != null) {
                this.settlementParticipant.setSocialBeliefs(socialBeliefs);
            }
            addParticipant(CognitionPhase.DERIVED, this.settlementParticipant);
        }

        if (this.regulationParticipant != null) {
            var derived = customParticipants.get(CognitionPhase.DERIVED);
            if (derived != null) {derived.remove(this.regulationParticipant);}
        }
        this.regulationParticipant = new io.casehub.neocortex.cognition.regulation.EmotionRegulationTickParticipant(
                appraisalParticipant, config, generationPhase, mindMapStore, null,
                effectiveDefaults, loadEstimator, capsEngine, cascadeConfig, regulationTracker,
                copingLoop, goals, drives, attentionMediator, cognitiveResourcePool, mood,
                this.settlementParticipant);
        this.regulationParticipant.setClock(clock);
        if (interactionDynamics != null) {
            this.regulationParticipant.setInteractionDynamics(interactionDynamics);
        }
        if (socialBeliefs != null) {
            this.regulationParticipant.setSocialBeliefs(socialBeliefs);
        }
        addParticipant(CognitionPhase.DERIVED, this.regulationParticipant);
    }


    /**
     * An agent with no CAPS state gets one from its descriptor's disposition (and its derived
     * coping defaults), as behavioural synthesis and biography import do when they find none; once
     * the state exists it is never overwritten here. Without it per-tick settlement and the
     * regulation cascade skip the agent until a consolidation pass creates the state.
     */
    private void initialiseCapsIfAbsent(String agentId, String tenantId, AgentDescriptor descriptor) {
        var engine = regulationCapsEngine;
        if (engine == null || engine.loadState(tenantId, agentId) != null) {return;}
        var axes = io.casehub.neocortex.cognitive.eidos.EidosCognitiveProfileBridge.toDescriptorView(descriptor).disposition();
        var coping = effectiveDefaults != null ? effectiveDefaults.forAgentOrDefaults(tenantId, agentId).copingDefaults() : null;
        if (coping != null) {
            engine.initializeAgent(tenantId, agentId, axes, coping);
        } else {
            engine.initializeAgent(tenantId, agentId, axes);
        }
    }

    public io.casehub.neocortex.cognition.regulation.@Nullable EmotionRegulationTickParticipant regulationParticipant() {
        return regulationParticipant;
    }

    public io.casehub.neocortex.cognition.settlement.@org.jspecify.annotations.Nullable CapsSettlementParticipant settlementParticipant() {
        return settlementParticipant;
    }

    private io.casehub.neocortex.cognition.regulation.ProactiveRegulationParticipant proactiveRegulationParticipant;

    public void configureProactiveRegulation(
            io.casehub.neocortex.cognition.goal.GoalProposalOrchestrator goalOrchestrator,
            io.casehub.neocortex.mindmap.MindMapStore mindMapStore,
            io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults effectiveDefaults,
            String cognitiveSubgraphId,
            io.casehub.neocortex.cognition.regulation.ProactiveAvoidanceMode mode,
            int decayTimeConstant,
            double tickIntervalSeconds) {
        this.proactiveRegulationParticipant = new io.casehub.neocortex.cognition.regulation.ProactiveRegulationParticipant(
                mindMapStore, goalOrchestrator, effectiveDefaults,
                cognitiveSubgraphId, mode, decayTimeConstant, tickIntervalSeconds);
        this.proactiveRegulationParticipant.setClock(clock);
        addParticipant(CognitionPhase.FOUNDATION, this.proactiveRegulationParticipant);
    }

    public io.casehub.neocortex.cognition.regulation.ProactiveRegulationParticipant proactiveRegulationParticipant() {
        return proactiveRegulationParticipant;
    }


    public void configureRegulationGoals() {
        if (regulationParticipant == null || goals == null) {return;}
        var goalParticipant = new io.casehub.neocortex.cognition.regulation.EmotionRegulationGoalParticipant(
                regulationParticipant, goals);
        addParticipant(CognitionPhase.TERMINAL, goalParticipant);
    }


    public void setGutFeelingParticipant(GutFeelingParticipant participant) {
        this.gutFeelingParticipant = participant;
    }

    public void configureGutFeeling(
            @Nullable CaseMemoryStore memoryStore,
            @Nullable MoodOrchestrator moodOrchestrator) {
        if (memoryStore == null) {return;}
        this.gutFeelingParticipant = new GutFeelingParticipant(cognitiveMemoryRetriever, memoryStore, moodOrchestrator, config);
        this.gutFeelingParticipant.setClock(clock);
        addParticipant(CognitionPhase.DERIVED, this.gutFeelingParticipant);
    }

    public void configureSituationalPersonality(
            io.casehub.neocortex.cognition.situational.PersonalityStateService stateService,
            io.casehub.neocortex.cognition.situational.SituationalDetector detector,
            io.casehub.neocortex.cognition.situational.PersonalityStateIntegrator integrator,
            io.casehub.neocortex.cognition.situational.SituationalPersonalityConfig sitConfig,
            io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults effDefaults) {
        if (!config.situationalPersonalityEnabled() || appraisalParticipant == null) {return;}

        io.casehub.neocortex.cognition.situational.SituationalPersonalityParticipant.AppraisalAccessor appraisalAccessor =
                new io.casehub.neocortex.cognition.situational.SituationalPersonalityParticipant.AppraisalAccessor() {
                    @Override
                    public java.util.Map<String, Double> currentInputActivations(String agentId, String tenantId) {
                        return appraisalParticipant.currentInputActivations(agentId, tenantId);
                    }

                    @Override
                    public java.util.Map<String, Double> currentSecDimensions(String agentId, String tenantId) {
                        return appraisalParticipant.currentResult(agentId, tenantId)
                                                   .map(io.casehub.neocortex.cognition.appraisal.AppraisalResult::secDimensions)
                                                   .orElse(Map.of());
                    }
                };

        io.casehub.neocortex.cognition.situational.SituationalPersonalityParticipant.MoodAccessor moodAccessor =
                new io.casehub.neocortex.cognition.situational.SituationalPersonalityParticipant.MoodAccessor() {
                    @Override
                    public double pleasure(String agentId, String tenantId) {
                        return mood != null ? mood.currentMood(agentId, tenantId).map(io.casehub.neocortex.memory.mood.MoodState::pleasure).orElse(0.0) : 0.0;
                    }

                    @Override
                    public double arousal(String agentId, String tenantId) {
                        return mood != null ? mood.currentMood(agentId, tenantId).map(io.casehub.neocortex.memory.mood.MoodState::arousal).orElse(0.0) : 0.0;
                    }

                    @Override
                    public double dominance(String agentId, String tenantId) {
                        return mood != null ? mood.currentMood(agentId, tenantId).map(io.casehub.neocortex.memory.mood.MoodState::dominance).orElse(0.0) : 0.0;
                    }
                };

        io.casehub.neocortex.cognition.situational.SituationalPersonalityParticipant.TrustAccessor trustAccessor = null;
        if (mindMapStore != null) {
            var resolver = new io.casehub.neocortex.cognition.relationship.RelationalSchemaResolver(mindMapStore);
            trustAccessor = (observer, target, tenant) -> {
                var schema = resolver.resolve(observer, target, tenant);
                return schema != null ? schema.trust() : 0.0;
            };
        }

        this.situationalPersonalityParticipant = new io.casehub.neocortex.cognition.situational.SituationalPersonalityParticipant(
                stateService, detector, integrator, sitConfig, effDefaults,
                appraisalAccessor, moodAccessor, trustAccessor, this.settlementParticipant,
                cognitiveJournal, clock);
        if (mindMapStore != null) {
            this.situationalPersonalityParticipant.setMindMapStore(mindMapStore);
        }
        addParticipant(CognitionPhase.TERMINAL, this.situationalPersonalityParticipant);

        if (appraisalParticipant != null) {
            var sitParticipant = this.situationalPersonalityParticipant;
            appraisalParticipant.setSituationalModeAccessor((agentId, tenantId) -> {
                var snapshot = sitParticipant.currentSnapshot(agentId, tenantId);
                if (snapshot.isEmpty()) return null;
                var s = snapshot.get();
                double affIntensity = s.affectiveWinner() != null ? s.modeIntensities().getOrDefault(s.affectiveWinner(), 0.0) : 0.0;
                double socIntensity = s.socialWinner() != null ? s.modeIntensities().getOrDefault(s.socialWinner(), 0.0) : 0.0;
                return new io.casehub.neocortex.cognition.appraisal.SituationalModeContext(
                        s.affectiveWinner(), affIntensity, s.socialWinner(), socIntensity);
            });
        }
    }


    /**
     * Activates the search budget cognitive exploration model.
     * Must be called AFTER configureAppraisal() and configureGutFeeling()
     * to ensure intra-DERIVED phase ordering — participants execute in
     * registration order.
     */
    private volatile io.casehub.neocortex.cognition.search.@Nullable SearchBudgetTickParticipant searchBudgetParticipant;

    /** The search-budget participant this core ticks, if search budget is wired. */
    public io.casehub.neocortex.cognition.search.@Nullable SearchBudgetTickParticipant searchBudgetParticipant() {
        return searchBudgetParticipant;
    }

    public void configureSearchBudget(
            DriveOrchestrator driveOrchestrator,
            @Nullable MoodOrchestrator moodOrchestrator,
            io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults effectiveDefaults,
            io.casehub.neocortex.mindmap.MindMapStore mindMapStore,
            io.casehub.neocortex.cognition.drive.@Nullable CuriosityDrive curiosityDrive,
            @Nullable CognitiveResourcePool cognitiveResourcePool) {
        this.searchBudgetConfigured = true;
        var participant = new io.casehub.neocortex.cognition.search.SearchBudgetTickParticipant(
                driveOrchestrator,
                this.appraisalParticipant,
                this.gutFeelingParticipant,
                moodOrchestrator,
                effectiveDefaults,
                config,
                curiosityDrive,
                cognitiveResourcePool);
        participant.setClock(clock);
        // Configuring twice replaces the participant. It used to add a second one, so the budget
        // was computed twice per tick and its section rendered twice in every prompt.
        var previous = this.searchBudgetParticipant;
        if (previous != null) {
            var derived = customParticipants.get(CognitionPhase.DERIVED);
            if (derived != null) {derived.remove(previous);}
        }
        this.searchBudgetParticipant = participant;
        addParticipant(CognitionPhase.DERIVED, participant);
        if (this.appraisalParticipant != null) {
            this.appraisalParticipant.setSearchBudgetAccessor(participant::currentBudget);
        }
        if (previous != null) {return;}   // the section below reads the current participant
        chainSectionCustomizer(sections -> {
            var result = new java.util.ArrayList<>(sections);
            // Bind to the agent these sections are being assembled for, not whoever ticks next.
            var agentView = view();
            java.util.function.Supplier<io.casehub.neocortex.cognition.appraisal.AppraisalResult> appraisalSup =
                    appraisalParticipant != null && agentView != null
                            ? () -> appraisalParticipant.currentResult(agentView.agentId(), agentView.tenantId()).orElse(null)
                            : () -> null;
            result.add(new io.casehub.neocortex.cognition.search.SearchBudgetPromptSection(this.searchBudgetParticipant, mindMapStore,
                    agentView != null ? agentView.continuumMap() : null, appraisalSup));
            return result;
        });
    }

    /**
     * Wire the curiosity prompt section into the cognitive pipeline.
     * Called after drives are initialised — the prompt section reads
     * gap data from CuriosityDrive and renders four-channel curiosity
     * with proportional baseline deviation and drive rank context.
     */
    public void configureCuriosity(
            io.casehub.neocortex.cognition.drive.CuriosityDrive curiosityDrive,
            io.casehub.neocortex.mindmap.intelligence.CuriosityChannelComputer channelComputer,
            io.casehub.neocortex.mindmap.MindMapStore mindMapStore,
            double deprivationBias,
            double baselineIntensity) {
        this.curiosityConfigured = true;
        this.curiosityDriveForDynamics = curiosityDrive;
        if (interactionDynamics != null) {
            interactionDynamics.setCuriosity(curiosityDrive::lastChannel);
        }
        chainSectionCustomizer(sections -> {
            var result = new java.util.ArrayList<>(sections);
            result.add(new io.casehub.neocortex.cognition.prompt.CuriosityPromptSection(
                    curiosityDrive, channelComputer, drives, mindMapStore,
                    deprivationBias, baselineIntensity, continuumMapInView()));
            return result;
        });
    }

    /**
     * As {@link #configureCuriosity(io.casehub.neocortex.cognition.drive.CuriosityDrive,
     * io.casehub.neocortex.mindmap.intelligence.CuriosityChannelComputer, MindMapStore, double, double)},
     * with the section reading the channel the drive computed with its own deprivation bias, so the
     * drive and the section never disagree about it.
     */
    public void configureCuriosity(
            io.casehub.neocortex.cognition.drive.CuriosityDrive curiosityDrive,
            io.casehub.neocortex.mindmap.intelligence.CuriosityChannelComputer channelComputer,
            io.casehub.neocortex.mindmap.MindMapStore mindMapStore,
            double baselineIntensity) {
        configureCuriosity(curiosityDrive, channelComputer, mindMapStore, Double.NaN, baselineIntensity);
    }


    /** Platform must call this during CognitionCore initialization to activate the sub-thought tick pipeline. */
    public void configureSubThoughts(io.casehub.neocortex.cognition.subthought.SubThoughtTickParticipant participant) {
        this.subThoughtParticipant = participant;
        addParticipant(CognitionPhase.FOUNDATION, participant);
        if (drives != null) {
            drives.setSubThoughtParticipant(participant);
        }
    }


    public void configureDriveGoalBridge(MindMapStore mindMapStore, TermNormalizer termNormalizer) {
        if (config.goalsEnabled() && goals != null) {
            addParticipant(CognitionPhase.TERMINAL,
                           new DriveGoalBridgeParticipant(goals, mindMapStore, termNormalizer, config));
        }
    }

    public void configureCognitiveProfile(io.casehub.neocortex.cognitive.index.CognitiveProfile profile) {
        this.cognitiveProfileConfigured = true;
        var participant = new CognitiveProfileParticipant(profile, temporalFocus, config);
        addParticipant(CognitionPhase.TERMINAL, participant);
        chainSectionCustomizer(sections -> {
            var result    = new ArrayList<>(sections);
            var knowledge = participant.lastEntityKnowledge();
            if (!knowledge.isEmpty()) {
                result.add(new io.casehub.neocortex.cognition.prompt.EntityKnowledgePromptSection(knowledge));
            }
            var socialComparisons = participant.lastSocialComparisons();
            if (!socialComparisons.isEmpty()) {
                result.add(new io.casehub.neocortex.cognition.prompt.SocialComparisonPromptSection(socialComparisons));
            }
            return result;
        });
    }

    public void configureDomainActivation(io.casehub.neocortex.cognitive.index.DomainActivation domainActivation) {
        if (mindMapStore == null) {return;}
        this.domainActivationConfigured = true;
        var participant = new DomainActivationParticipant(
                domainActivation, mindMapStore, consolidationMediator, config);
        participant.setClock(clock);
        this.domainActivationParticipant = participant;
        addParticipant(CognitionPhase.TERMINAL, participant);
        chainSectionCustomizer(sections -> {
            var result   = new ArrayList<>(sections);
            var snapshot = participant.lastSnapshot();
            if (snapshot != null && snapshot.hasRenderableCorrelations()) {
                result.add(new io.casehub.neocortex.cognition.prompt.DomainActivationPromptSection(snapshot));
            }
            return result;
        });
    }

    private io.casehub.neocortex.cognition.goal.@Nullable CognitiveGoalOrchestrator cognitiveGoalOrchestrator;
    private io.casehub.neocortex.cognition.mood.@Nullable GoalEmotionMoodBridge goalEmotionMoodBridge;

    public void configureCognitiveGoalOrchestrator(io.casehub.neocortex.cognition.goal.CognitiveGoalOrchestrator orchestrator) {
        this.cognitiveGoalOrchestrator = orchestrator;
        addParticipant(CognitionPhase.TERMINAL, orchestrator);
    }

    public void configureGoalEmotionMoodBridge(io.casehub.neocortex.cognition.mood.GoalEmotionMoodBridge bridge) {
        this.goalEmotionMoodBridge = bridge;
        addParticipant(CognitionPhase.TERMINAL, bridge);
    }

    public void configureCognitiveMemoryRetriever(io.casehub.neocortex.cognitive.index.CognitiveMemoryRetriever retriever) {
        this.cognitiveMemoryRetriever = retriever;
    }

    public void configureCognitiveJournal(io.casehub.neocortex.cognition.journal.CognitiveJournal journal) {
        this.cognitiveJournal = journal;
    }

    public void setDispositionSignalRecorder(io.casehub.neocortex.cognition.personality.DispositionSignalRecorder recorder) {
        this.dispositionSignalRecorder = recorder;
    }


    public io.casehub.neocortex.cognition.journal.CognitiveJournal cognitiveJournal() {
        return cognitiveJournal;
    }

    public io.casehub.neocortex.cognitive.index.@org.jspecify.annotations.Nullable CognitiveMemoryRetriever cognitiveMemoryRetriever() {
        return cognitiveMemoryRetriever;
    }

    public void configureBehavioralSynthesis(io.casehub.neocortex.mindmap.intelligence.consolidation.BehavioralSynthesisPhase phase) {
        this.behavioralSynthesis = phase;
    }

    public void configurePipelineSnapshotStore(io.casehub.neocortex.cognitive.observability.PipelineSnapshotStore store) {
        this.pipelineSnapshotStore = store;
    }

    public void configureCacheEviction(CacheEvictionScheduler scheduler) {
        this.cacheEvictionScheduler = scheduler;
        if (effectiveDefaults != null) {
            scheduler.register(effectiveDefaults::evictIdle);
        }
        if (appraisalParticipant != null) {
            scheduler.register(appraisalParticipant::evictIdle);
        }
        scheduler.register(mood::evictIdle);
        if (drives != null) {
            scheduler.register(drives::evictIdle);
        }
        if (goals != null) {
            scheduler.register(goals::evictIdle);
        }
        if (gutFeelingParticipant != null) {
            scheduler.register(gutFeelingParticipant::evictIdle);
        }
        if (innerLife != null) {
            scheduler.register(innerLife::evictIdle);
        }
        if (narrative != null) {
            scheduler.register(narrative::evictIdle);
        }
        if (strategy != null) {
            scheduler.register(strategy::evictIdle);
        }
        if (interactionDynamics != null) {
            scheduler.register(interactionDynamics::evictIdle);
        }
        if (anticipationParticipant != null) {
            scheduler.register(anticipationParticipant::evictIdle);
        }
        for (var participants : customParticipants.values()) {
            for (var participant : participants) {
                if (participant instanceof io.casehub.neocortex.cognition.search.SearchBudgetTickParticipant sbp) {
                    scheduler.register(sbp::evictIdle);
                }
            }
        }
    }


    public void configureTenantRegistrar(Consumer<String> registrar) {
        this.tenantRegistrar = registrar;
    }

    private volatile io.casehub.neocortex.cognition.social.@Nullable SocialBeliefs socialBeliefs;

    /**
     * Turns on hidden-role belief: who the agent suspects, who it thinks suspects it, whom it
     * trusts and who has turned on it, kept from the evidence across rounds. Being suspected
     * biases mood, being suspected or betrayed is a situation input to regulation, earned trust
     * is the trust regulation uses, and the position is described in the prompt. Needs the
     * {@code socialInference} subsystem flag; acts for agents registered through
     * {@link io.casehub.neocortex.cognition.social.SocialBeliefs#register}. May be called
     * before or after regulation is configured.
     */
    public void configureSocialInference(io.casehub.neocortex.social.inference.SocialInference inference) {
        this.socialBeliefs = new io.casehub.neocortex.cognition.social.SocialBeliefs(inference, mood, config);
        addParticipant(CognitionPhase.FOUNDATION, this.socialBeliefs);
        if (settlementParticipant != null) {
            settlementParticipant.setSocialBeliefs(socialBeliefs);
        }
        if (regulationParticipant != null) {
            regulationParticipant.setSocialBeliefs(socialBeliefs);
        }
        if (appraisalParticipant != null) {
            var socialText = new io.casehub.neocortex.cognition.social.SocialBeliefsPromptSection(socialBeliefs);
            appraisalParticipant.addStandingContextSource((agentId, tenantId) -> config.socialInferenceEnabled()
                    ? socialText.render(new io.casehub.neocortex.cognition.prompt.CognitionRenderContext(agentId, tenantId, null))
                    : null);
        }
    }

    /** The agent-facing entry point for social events, or null when social inference is not configured. */
    public io.casehub.neocortex.cognition.social.@Nullable SocialBeliefs socialBeliefs() {
        return socialBeliefs;
    }

    private volatile io.casehub.neocortex.cognition.anticipation.@Nullable AnticipationTickParticipant anticipationParticipant;
    private volatile java.time.@Nullable Clock anticipationClock;

    private volatile java.time.Clock clock = java.time.Clock.systemUTC();
    private volatile io.casehub.neocortex.cognitive.world.IdSource idSource =
            io.casehub.neocortex.cognitive.world.IdSource.randomUuid();

    /**
     * Where the ids the core mints come from (the turn ids of the engagement events it records).
     * Random UUIDs unless set; a {@link io.casehub.neocortex.cognitive.world.SequenceIdSource} makes
     * a run replayable, and its position is part of a world save point.
     */
    public void setIdSource(io.casehub.neocortex.cognitive.world.IdSource idSource) {
        this.idSource = java.util.Objects.requireNonNull(idSource, "idSource");
    }

    public io.casehub.neocortex.cognitive.world.IdSource idSource() {
        return idSource;
    }

    private final java.util.Map<String, Object> worldComponents = new java.util.LinkedHashMap<>();

    /**
     * Names a store or tracker as part of this pipeline's world, so a world save point
     * ({@code CognitiveWorld.of(core, tenant)}) finds it without the host listing it again. The
     * builder registers the stores it was given ({@code mindmap}, {@code memory}, {@code caps}),
     * the effective defaults ({@code defaults}) and the memory hygiene it built ({@code hygiene}).
     */
    public void registerWorldComponent(String name, Object component) {
        java.util.Objects.requireNonNull(name, "name");
        java.util.Objects.requireNonNull(component, "component");
        synchronized (worldComponents) {worldComponents.put(name, component);}
    }

    /** The world components registered with this core, in registration order. */
    public java.util.Map<String, Object> worldComponents() {
        synchronized (worldComponents) {return java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(worldComponents));}
    }

    /** How many ticks this core has run, over all agents (the tick event references count from it). */
    public int tickCount() {
        return tickCounter.get();
    }

    /** Sets the tick count, so a restored core numbers its next tick as the original would have. */
    public void setTickCount(int ticks) {
        if (ticks < 0) {throw new IllegalArgumentException("ticks must not be negative: " + ticks);}
        tickCounter.set(ticks);
    }

    /**
     * The clock the pipeline tells time by. Set it before the configure calls (the builder
     * does) so that everything the core constructs reads the same clock; a host that wants
     * to save, replay or run faster than real time passes its own. Parts built outside the
     * core and handed in keep whatever clock they were built with.
     */
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
        if (appraisalParticipant != null && interactionDynamics == null) {
            appraisalParticipant.setClock(clock);
        }
        // Participants the core built before the clock was set move to it as well.
        if (regulationAppraisalStrategy instanceof io.casehub.neocortex.cognition.appraisal.LlmAppraisalStrategy llm) {
            llm.setClock(clock);
        }
        var d = dissonanceParticipant;
        if (d != null) {d.setClock(clock);}
        var r = regulationParticipant;
        if (r != null) {r.setClock(clock);}
        var pr = proactiveRegulationParticipant;
        if (pr != null) {pr.setClock(clock);}
        var g = gutFeelingParticipant;
        if (g != null) {g.setClock(clock);}
        var sb = searchBudgetParticipant;
        if (sb != null) {sb.setClock(clock);}
        var da = domainActivationParticipant;
        if (da != null) {da.setClock(clock);}
    }

    private volatile @Nullable DomainActivationParticipant domainActivationParticipant;

    public java.time.Clock clock() {
        return clock;
    }

    /**
     * Turns on anticipation: the agent holds a fear or a hope about each dated event ahead of it,
     * growing as the event nears. Held prospects pull on mood, supply the prior that turns news
     * of the event into relief, fears confirmed, satisfaction or disappointment, and are
     * described in the prompt. Needs the {@code anticipation} subsystem flag. Call after
     * {@link #configureAppraisal} (the builder does).
     */
    public void configureAnticipation(io.casehub.neocortex.cognitive.index.prospect.StandingProspects prospects,
                                      java.time.Clock clock) {
        this.anticipationClock = clock;
        this.anticipationParticipant = new io.casehub.neocortex.cognition.anticipation.AnticipationTickParticipant(
                prospects, config.moodEnabled() ? mood : null, config, clock);
        addParticipant(CognitionPhase.FOUNDATION, this.anticipationParticipant);
        if (appraisalParticipant != null) {
            var participant = this.anticipationParticipant;
            appraisalParticipant.setStandingPriorSource(new AppraisalTickParticipant.StandingPriorSource() {
                @Override
                public io.casehub.neocortex.cognition.appraisal.ProspectEmotions.Prior priorFor(
                        String agentId, String tenantId, @Nullable String observation) {
                    return participant.priorFor(agentId, tenantId, observation);
                }

                @Override
                public void outcome(String agentId, String tenantId, @Nullable String observation,
                                    java.util.Set<io.casehub.neocortex.cognitive.EmotionType> outcomeEmotions) {
                    participant.outcome(agentId, tenantId, observation, outcomeEmotions);
                }
            });
            var anticipationText = new io.casehub.neocortex.cognition.anticipation.AnticipationPromptSection(
                    anticipationParticipant, clock);
            appraisalParticipant.addStandingContextSource((agentId, tenantId) -> config.anticipationEnabled()
                    ? anticipationText.render(new io.casehub.neocortex.cognition.prompt.CognitionRenderContext(agentId, tenantId, null))
                    : null);
        }
        if (cacheEvictionScheduler != null) {
            cacheEvictionScheduler.register(anticipationParticipant::evictIdle);
        }
    }

    public io.casehub.neocortex.cognition.anticipation.@Nullable AnticipationTickParticipant anticipationParticipant() {
        return anticipationParticipant;
    }

    /**
     * Turns on the interaction dynamics: history per partner, sensitisation alongside
     * habituation, accumulating irritation, patience, tangents, the agent's own repetition and
     * boredom. Needs the {@code interactionDynamics} subsystem flag and an appraisal participant;
     * call after {@link #configureAppraisal} and {@link #configureRegulation()} (the builder does).
     * The appraisal participant adopts the dynamics' clock.
     */
    public void configureInteractionDynamics(io.casehub.neocortex.cognition.interaction.InteractionDynamics dynamics) {
        this.interactionDynamics = dynamics;
        if (effectiveDefaults != null) {
            dynamics.setEffectiveDefaults(effectiveDefaults);
        }
        dynamics.setResourcePool(cognitiveResourcePool);
        dynamics.setMoodOrchestrator(config.moodEnabled() ? mood : null);
        dynamics.setJournal(() -> cognitiveJournal);
        if (curiosityDriveForDynamics != null) {
            dynamics.setCuriosity(curiosityDriveForDynamics::lastChannel);
        }
        if (userModel != null && config.userModelEnabled()) {
            var um = userModel;
            dynamics.setRelationshipSink((agentId, partnerId, tenantId, quality, description) ->
                    um.record(new io.casehub.neocortex.cognition.usermodel.InteractionSignal.CustomSignal(description, quality),
                              agentId, partnerId, tenantId));
            dynamics.setStandingSource((agentId, partnerId, tenantId) -> {
                var profile = um.currentProfile(agentId, partnerId, tenantId);
                if (profile == null) {return null;}
                int total = profile.positiveSignals() + profile.negativeSignals() + profile.neutralSignals();
                double balance = total == 0 ? 0.0
                        : (double) (profile.positiveSignals() - profile.negativeSignals()) / (total + 1);
                // Trust on the relational-schema scale [-1, 1], from the one trust value.
                var trust = profile.trust();
                return new io.casehub.neocortex.cognition.interaction.InteractionDynamics.Standing(
                        trust != null ? trust.signed() : 0.0, 0.0, balance);
            });
        }
        var appraisal = this.appraisalParticipant;
        if (appraisal != null) {
            appraisal.setClock(dynamics.clock());
            appraisal.setInteractionDynamics(dynamics);
        }
        var settlement = this.settlementParticipant;
        if (settlement != null) {
            settlement.setInteractionDynamics(dynamics);
        }
        var regulation = this.regulationParticipant;
        if (regulation != null) {
            regulation.setInteractionDynamics(dynamics);
        }
        addParticipant(CognitionPhase.FOUNDATION,
                       new io.casehub.neocortex.cognition.interaction.InteractionDynamicsTickParticipant(dynamics, config));
        var scheduler = this.cacheEvictionScheduler;
        if (scheduler != null) {
            scheduler.register(dynamics::evictIdle);
        }
    }

    public io.casehub.neocortex.cognition.interaction.@Nullable InteractionDynamics interactionDynamics() {
        return interactionDynamics;
    }

    /** The partner interrupted the agent; counted against patience on the partner's next turn. */
    public void noteInterruption(String agentId, String tenantId, String partnerId) {
        var dynamics = this.interactionDynamics;
        if (dynamics != null && config.interactionDynamicsEnabled()) {
            dynamics.noteInterruption(agentId, tenantId, partnerId);
        }
    }

    /** What the agent is trying to get done with this partner; turns far from it count as tangents. */
    public void setConversationTopic(String agentId, String tenantId, String partnerId, @Nullable String topic) {
        var dynamics = this.interactionDynamics;
        if (dynamics != null) {
            dynamics.setConversationTopic(agentId, tenantId, partnerId, topic);
        }
    }

    /** What the agent has already said to this partner that matches a draft, before it says it. */
    public io.casehub.neocortex.cognition.interaction.OwnRepetition ownRepetition(
            String agentId, String tenantId, String partnerId, String draft) {
        var dynamics = this.interactionDynamics;
        return dynamics != null && config.interactionDynamicsEnabled()
               ? dynamics.ownRepetition(agentId, tenantId, partnerId, draft)
               : io.casehub.neocortex.cognition.interaction.OwnRepetition.none(partnerId);
    }

    public void configureTheoryOfMind() {
        this.theoryOfMindBridge = new io.casehub.neocortex.cognition.tom.TheoryOfMindBridge();
    }

    public io.casehub.neocortex.mindmap.intelligence.tom.TomPersonalityModulation tomModulation(String agentId, String tenantId) {
        if (effectiveDefaults == null) {
            return io.casehub.neocortex.mindmap.intelligence.tom.TomPersonalityModulation.NEUTRAL;
        }
        var defaults = effectiveDefaults.forAgentOrDefaults(tenantId, agentId);
        var profile  = defaults.personalityProfile();
        if (profile == null || profile.facets().isEmpty()) {
            return io.casehub.neocortex.mindmap.intelligence.tom.TomPersonalityModulation.NEUTRAL;
        }
        double anxiousness    = tomFacetScore(profile.facets(), io.casehub.neocortex.cognitive.index.PersonalityFacet.ANXIOUSNESS, 0.5);
        double callousness    = tomFacetScore(profile.facets(), io.casehub.neocortex.cognitive.index.PersonalityFacet.CALLOUSNESS, 0.0);
        double suspiciousness = tomFacetScore(profile.facets(), io.casehub.neocortex.cognitive.index.PersonalityFacet.SUSPICIOUSNESS, 0.0);
        return new io.casehub.neocortex.mindmap.intelligence.tom.TomPersonalityModulation(anxiousness, callousness, suspiciousness);
    }

    private static double tomFacetScore(java.util.List<io.casehub.neocortex.cognitive.index.PersonalityFacet> facets, String name, double defaultValue) {
        return facets.stream()
                     .filter(f -> name.equals(f.facet()))
                     .findFirst()
                     .map(io.casehub.neocortex.cognitive.index.PersonalityFacet::score)
                     .orElse(defaultValue);
    }


    @Override
    public java.util.Optional<io.casehub.neocortex.cognition.trace.PipelineTrace> currentTrace(String agentId, String tenantId) {
        var traceView = viewOf(agentId, tenantId);
        if (traceView == null) {return java.util.Optional.empty();}
        return withView(traceView, () -> buildTrace(agentId, tenantId));
    }

    /** Recurring-thought positions from the most recently ticked agent's last consolidation drain. */
    @Nullable Map<String, io.casehub.neocortex.mindmap.ContinuumPosition> lastContinuumMap() {
        return continuumMapInView();
    }

    private @Nullable Map<String, io.casehub.neocortex.mindmap.ContinuumPosition> continuumMapInView() {
        var v = view();
        return v != null ? v.continuumMap() : null;
    }

    private java.util.Optional<io.casehub.neocortex.cognition.trace.PipelineTrace> buildTrace(String agentId, String tenantId) {
        String lastTargetAgentId = lastTargetAgentId();

        io.casehub.neocortex.cognition.appraisal.AppraisalResult      appraisal       = null;
        Map<String, Double>                                           concernSalience = Map.of();
        io.casehub.neocortex.cognition.appraisal.ChannelWeightProfile channelWeights  = null;
        io.casehub.neocortex.cognition.appraisal.HabituationState     habituation     = null;
        if (appraisalParticipant != null) {
            appraisal       = appraisalParticipant.currentResult(agentId, tenantId).orElse(null);
            concernSalience = appraisalParticipant.currentConcernSalience(agentId, tenantId);
            channelWeights  = appraisalParticipant.currentChannelWeights(agentId, tenantId).orElse(null);
            habituation     = appraisalParticipant.currentHabituation(agentId, tenantId);
        }

        io.casehub.neocortex.cognition.regulation.EmotionRegulationResult regulation = null;
        if (regulationParticipant != null) {
            regulation = regulationParticipant.currentResult(agentId, tenantId).orElse(null);
        }

        io.casehub.neocortex.cognition.trace.PipelineTrace.CapsSettlingSnapshot capsSnapshot = null;
        Map<String, Double>                                                     capsInputs   = Map.of();
        if (behavioralSynthesis != null) {
            capsInputs = behavioralSynthesis.lastInputActivations(tenantId, agentId);
            var settling = behavioralSynthesis.lastSettlingResult(tenantId, agentId);
            if (settling.isPresent()) {
                var sr = settling.get();
                var attractorSnapshots = sr.attractors().stream()
                        .map(a -> new io.casehub.neocortex.cognition.trace.PipelineTrace.AttractorSnapshot(
                                a.category(), a.nodeId(), a.strength()))
                        .toList();
                capsSnapshot = new io.casehub.neocortex.cognition.trace.PipelineTrace.CapsSettlingSnapshot(
                        sr.activations(), sr.iterations(), sr.convergence().name(), sr.saturationRatio(),
                        attractorSnapshots);
            }
        }

        var renderContext = new io.casehub.neocortex.cognition.prompt.CognitionRenderContext(
                agentId, tenantId, lastTargetAgentId, activatedDriveCategories());
        Map<String, String> renderedSections = new java.util.LinkedHashMap<>();
        for (var renderer : promptSections(agentId, tenantId)) {
            try {
                String text = renderer.render(renderContext);
                if (text != null) {
                    var    tag = renderer.blockTag();
                    String key = tag != null ? tag.name() : renderer.getClass().getSimpleName();
                    renderedSections.put(key, text);
                }
            } catch (Exception e) {
                // skip sections with unresolvable dependencies
            }
        }

        io.casehub.neocortex.cognition.trace.PipelineTrace.SituationalPersonalitySnapshot sitSnapshot = null;
        if (situationalPersonalityParticipant != null) {
            sitSnapshot = situationalPersonalityParticipant.currentSnapshot(agentId, tenantId).orElse(null);
        }

        var driveEvals = driveEvaluations();
        return java.util.Optional.of(new io.casehub.neocortex.cognition.trace.PipelineTrace(
                appraisal, concernSalience, capsInputs, capsSnapshot,
                regulation, channelWeights, habituation,
                activatedDriveCategories(), driveIntensities(), driveEvals, renderedSections,
                sitSnapshot));
    }

    @Override
    public List<String> activeAgents(String tenantId) {
        return agentState.keySet().stream()
                .filter(k -> tenantId.equals(k.tenantId()))
                .map(AgentKey::agentId)
                .toList();
    }


    // ---------------------------------------------------------------------------------------
    // Save point
    // ---------------------------------------------------------------------------------------

    /**
     * Everything this pipeline holds in memory for one agent, as plain values. Each wired
     * subsystem contributes its part; one that is not wired contributes null.
     *
     * <p>The stores (case memory, MindMap, CBR records) and the CAPS engine's per-agent state
     * are not included: the host persists those. A full save of the agent is those stores plus
     * this snapshot, taken at the same moment. Levels are saved with the instant they were set
     * at, so decay is applied on read from whatever the clock shows when the agent is next read.
     *
     * <p>Take it between ticks, not while the agent is ticking.
     */
    public io.casehub.neocortex.cognition.snapshot.AgentSnapshot snapshot(String agentId, String tenantId) {
        java.util.Objects.requireNonNull(agentId, "agentId");
        java.util.Objects.requireNonNull(tenantId, "tenantId");
        var appraisal = appraisalParticipant;
        var regulation = regulationParticipant;
        var pool = cognitiveResourcePool;
        var gut = gutFeelingParticipant;
        var budget = searchBudgetParticipant;
        var situational = situationalPersonalityParticipant;
        var subThoughts = subThoughtParticipant;
        var dissonance = dissonanceParticipant;
        var anticipation = anticipationParticipant;
        var dynamics = interactionDynamics;
        var social = socialBeliefs;
        var curiosity = curiosityDrive();

        io.casehub.neocortex.cognition.snapshot.RegulationSnapshot regulationSnapshot;
        if (regulation != null) {
            regulationSnapshot = regulation.snapshot(agentId, tenantId);
        } else {
            var trajectories = regulationTracker.historyOf(agentId);
            regulationSnapshot = trajectories.isEmpty() ? null
                    : new io.casehub.neocortex.cognition.snapshot.RegulationSnapshot(null, null, null, null, trajectories);
        }

        return new io.casehub.neocortex.cognition.snapshot.AgentSnapshot(
                io.casehub.neocortex.cognition.snapshot.AgentSnapshot.FORMAT_VERSION, agentId, tenantId, clock.instant(),
                coreSnapshot(agentId, tenantId),
                mood.snapshot(agentId, tenantId),
                drives != null ? drives.snapshot(agentId, tenantId) : null,
                curiosity != null ? curiosity.snapshot(agentId) : null,
                appraisal != null ? appraisal.snapshot(agentId, tenantId) : null,
                regulationSnapshot,
                pool != null ? pool.snapshot(agentId, tenantId) : null,
                mentalModel != null ? mentalModel.snapshot(agentId, tenantId) : null,
                userModel != null ? userModel.snapshot(agentId, tenantId) : null,
                strategy != null ? strategy.snapshot(agentId, tenantId) : null,
                goals != null ? goals.snapshot(agentId, tenantId) : null,
                participant(DriveGoalBridgeParticipant.class) != null
                        ? participant(DriveGoalBridgeParticipant.class).snapshot(agentId, tenantId) : null,
                participant(io.casehub.neocortex.cognition.goal.CognitiveGoalOrchestrator.class) != null
                        ? participant(io.casehub.neocortex.cognition.goal.CognitiveGoalOrchestrator.class).snapshot(agentId, tenantId)
                        : null,
                gut != null ? gut.snapshot(agentId, tenantId) : null,
                budget != null ? budget.snapshot(agentId, tenantId) : null,
                situational != null ? situational.snapshot(agentId, tenantId) : null,
                subThoughts != null ? subThoughts.snapshot(agentId, tenantId) : null,
                dissonance != null ? dissonance.snapshot(agentId, tenantId) : null,
                anticipation != null ? anticipation.snapshot(agentId, tenantId) : null,
                dynamics != null ? dynamics.snapshot(agentId, tenantId) : null,
                social != null ? social.snapshot(agentId) : null);
    }

    /**
     * Replaces everything this pipeline holds in memory for the snapshot's agent with what the
     * snapshot holds. Nothing is merged: a wired subsystem whose part of the snapshot is null
     * forgets the agent. Other agents are untouched. A subsystem that is not wired ignores its
     * part.
     *
     * <p>Nothing is re-based in time: the agent carries on from whatever the clock now shows, so
     * restoring an hour after the snapshot was taken shows an hour of decay.
     *
     * <p>The view the last tick left for prompt assembly (descriptor, attention briefing,
     * consolidation artifacts) is cleared, not restored: it is rebuilt by the agent's next tick,
     * which must carry the agent's descriptor. Until then the agent has no prompt sections.
     *
     * @throws IllegalArgumentException if the snapshot was written by a newer format than this code reads
     */
    public void restore(io.casehub.neocortex.cognition.snapshot.AgentSnapshot snapshot) {
        java.util.Objects.requireNonNull(snapshot, "snapshot");
        if (snapshot.formatVersion() > io.casehub.neocortex.cognition.snapshot.AgentSnapshot.FORMAT_VERSION) {
            throw new IllegalArgumentException("Agent snapshot format version " + snapshot.formatVersion()
                    + " is newer than this code supports (" + io.casehub.neocortex.cognition.snapshot.AgentSnapshot.FORMAT_VERSION
                    + "); restore it with a newer version of the cognitive pipeline");
        }
        String agentId = snapshot.agentId();
        String tenantId = snapshot.tenantId();

        restoreCore(agentId, tenantId, snapshot.core());
        mood.restore(agentId, tenantId, snapshot.mood());
        if (drives != null) {drives.restore(agentId, tenantId, snapshot.drives());}
        var curiosity = curiosityDrive();
        if (curiosity != null) {curiosity.restore(agentId, snapshot.curiosity());}
        var appraisal = appraisalParticipant;
        if (appraisal != null) {appraisal.restore(agentId, tenantId, snapshot.appraisal());}
        var regulation = regulationParticipant;
        if (regulation != null) {
            regulation.restore(agentId, tenantId, snapshot.regulation());
        } else {
            regulationTracker.restoreHistory(agentId, snapshot.regulation() != null
                                                      ? snapshot.regulation().trajectories() : Map.of());
        }
        var pool = cognitiveResourcePool;
        if (pool != null) {pool.restore(agentId, tenantId, snapshot.pool());}
        if (mentalModel != null) {mentalModel.restore(agentId, tenantId, snapshot.mentalModel());}
        if (userModel != null) {userModel.restore(agentId, tenantId, snapshot.userModel());}
        if (strategy != null) {strategy.restore(agentId, tenantId, snapshot.strategy());}
        if (goals != null) {goals.restore(agentId, tenantId, snapshot.goals());}
        var bridge = participant(DriveGoalBridgeParticipant.class);
        if (bridge != null) {bridge.restore(agentId, tenantId, snapshot.goalBridge());}
        var cognitiveGoals = participant(io.casehub.neocortex.cognition.goal.CognitiveGoalOrchestrator.class);
        if (cognitiveGoals != null) {cognitiveGoals.restore(agentId, tenantId, snapshot.cognitiveGoals());}
        var gut = gutFeelingParticipant;
        if (gut != null) {gut.restore(agentId, tenantId, snapshot.gutFeeling());}
        var budget = searchBudgetParticipant;
        if (budget != null) {budget.restore(agentId, tenantId, snapshot.searchBudget());}
        var situational = situationalPersonalityParticipant;
        if (situational != null) {situational.restore(agentId, tenantId, snapshot.situational());}
        var subThoughts = subThoughtParticipant;
        if (subThoughts != null) {subThoughts.restore(agentId, tenantId, snapshot.subThoughts());}
        var dissonance = dissonanceParticipant;
        if (dissonance != null) {dissonance.restore(agentId, tenantId, snapshot.dissonance());}
        var anticipation = anticipationParticipant;
        if (anticipation != null) {anticipation.restore(agentId, tenantId, snapshot.anticipation());}
        var dynamics = interactionDynamics;
        if (dynamics != null) {
            if (snapshot.interaction() != null) {
                dynamics.restore(snapshot.interaction());
            } else {
                dynamics.forget(agentId, tenantId);
            }
        }
        var social = socialBeliefs;
        if (social != null) {
            if (snapshot.social() != null) {
                social.restore(agentId, snapshot.social());
            } else {
                social.forget(agentId);
            }
        }
        // Derived caches that the next tick recomputes from the stores; dropped so nothing of
        // what this pipeline held for the agent before survives the restore.
        if (narrative != null) {narrative.forget(agentId, tenantId);}
    }

    private io.casehub.neocortex.cognition.snapshot.@Nullable CoreSnapshot coreSnapshot(String agentId, String tenantId) {
        var scoped = lastMoodDelta.get(moodDeltaKey(agentId, tenantId));
        var seeded = lastMoodDelta.get(agentId);
        String prefix = agentId + "\u0000";
        String suffix = "\u0000" + tenantId;
        var observed = new java.util.TreeSet<String>();
        for (var key : observedTom) {
            if (key.startsWith(prefix) && key.endsWith(suffix) && key.length() >= prefix.length() + suffix.length()) {
                observed.add(key.substring(prefix.length(), key.length() - suffix.length()));
            }
        }
        var persisted = lastPersistedMood.get(moodDeltaKey(agentId, tenantId));
        if (scoped == null && seeded == null && observed.isEmpty() && persisted == null) {return null;}
        return new io.casehub.neocortex.cognition.snapshot.CoreSnapshot(
                scoped != null ? List.of(scoped[0], scoped[1], scoped[2]) : null,
                seeded != null ? List.of(seeded[0], seeded[1], seeded[2]) : null,
                observed,
                persisted != null ? List.of(persisted[0], persisted[1], persisted[2]) : null);
    }

    private void restoreCore(String agentId, String tenantId,
                             io.casehub.neocortex.cognition.snapshot.@Nullable CoreSnapshot saved) {
        agentState.remove(new AgentKey(agentId, tenantId));
        lastMoodDelta.remove(moodDeltaKey(agentId, tenantId));
        lastPersistedMood.remove(moodDeltaKey(agentId, tenantId));
        String prefix = agentId + "\u0000";
        String suffix = "\u0000" + tenantId;
        observedTom.removeIf(k -> k.startsWith(prefix) && k.endsWith(suffix));
        if (saved == null) {return;}
        var persisted = saved.lastPersistedMood();
        if (persisted != null) {
            lastPersistedMood.put(moodDeltaKey(agentId, tenantId),
                                  new double[]{persisted.get(0), persisted.get(1), persisted.get(2)});
        }
        var scoped = saved.lastMoodDelta();
        if (scoped != null) {
            lastMoodDelta.put(moodDeltaKey(agentId, tenantId), new double[]{scoped.get(0), scoped.get(1), scoped.get(2)});
        }
        // A seed is held for the agent id in every tenant; it is replaced only when the
        // snapshot carries one, so restoring one tenant's agent does not clear another's.
        var seeded = saved.seededMoodDelta();
        if (seeded != null) {
            lastMoodDelta.put(agentId, new double[]{seeded.get(0), seeded.get(1), seeded.get(2)});
        }
        for (var subjectId : saved.observedTomSubjects()) {observedTom.add(tomKey(agentId, subjectId, tenantId));}
    }

    private io.casehub.neocortex.cognition.drive.@Nullable CuriosityDrive curiosityDrive() {
        if (curiosityDriveForDynamics != null) {return curiosityDriveForDynamics;}
        return drives != null && drives.curiositySource() instanceof io.casehub.neocortex.cognition.drive.CuriosityDrive c
               ? c : null;
    }

    private <T> @Nullable T participant(Class<T> type) {
        for (var participants : customParticipants.values()) {
            for (var participant : participants) {
                if (type.isInstance(participant)) {return type.cast(participant);}
            }
        }
        return null;
    }

    public void setEffectiveDefaults(io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults effectiveDefaults) {
        this.effectiveDefaults = effectiveDefaults;
        if (interactionDynamics != null) {
            interactionDynamics.setEffectiveDefaults(effectiveDefaults);
        }
        if (mood != null) {
            mood.setBaselineSupplier((agentId, tenantId) ->
                    effectiveDefaults.forAgentOrDefaults(tenantId, agentId).moodBaseline());
        }
        configureTierFilterFromEffectiveDefaults();
    }

    private void configureTierFilterFromEffectiveDefaults() {
        if (effectiveDefaults == null) {return;}
        if (tierFilter != null) {return;}
        tierFilter = new io.casehub.neocortex.cognition.prompt.TierFilterCustomizer(
                () -> {
                    var agentView = view();
                    String aid = agentView != null ? agentView.agentId() : null;
                    String tid = agentView != null ? agentView.tenantId() : null;
                    if (aid == null || tid == null) {return 0.0;}
                    return mood.currentMood(aid, tid)
                               .map(io.casehub.neocortex.memory.mood.MoodState::arousal)
                               .orElse(0.0);
                },
                () -> {
                    var agentView = view();
                    String aid = agentView != null ? agentView.agentId() : null;
                    String tid = agentView != null ? agentView.tenantId() : null;
                    if (aid == null || tid == null || effectiveDefaults == null) {return 0.5;}
                    var defaults = effectiveDefaults.forAgent(tid, aid);
                    if (defaults == null) return 0.5;
                    var pd = defaults.personalityDominance();
                    return pd != null ? pd : 0.5;
                }
        );
        chainSectionCustomizer(tierFilter);
    }


    public void configureTierFilter(double personalityDominance) {
        if (tierFilter != null) {
            tierFilter.setPersonalityDominance(personalityDominance);
            return;
        }
        tierFilter = new io.casehub.neocortex.cognition.prompt.TierFilterCustomizer(
                () -> {
                    var agentView = view();
                    String aid = agentView != null ? agentView.agentId() : null;
                    String tid = agentView != null ? agentView.tenantId() : null;
                    if (aid == null || tid == null) {return 0.0;}
                    return mood.currentMood(aid, tid)
                               .map(io.casehub.neocortex.memory.mood.MoodState::arousal)
                               .orElse(0.0);
                },
                personalityDominance
        );
        chainSectionCustomizer(tierFilter);
    }


    public void configureEntityRendering(
            java.util.function.@Nullable BiFunction<String, String,
                                                           io.casehub.neocortex.entity.token.EntityIdentity> identityLookup) {
        chainSectionCustomizer(sections -> sections.stream()
                                                   .<io.casehub.neocortex.cognition.prompt.CognitionPromptRenderer>map(
                                                           s -> new io.casehub.neocortex.cognition.prompt.EntityRenderingSection(
                                                                   s, identityLookup))
                                                   .toList());
    }

    public void setMoodPersister(@Nullable Consumer<MoodState> moodPersister) {
        this.moodPersister = moodPersister;
    }

    private boolean isEnabled(boolean configFlag, Set<SignalCategory> relevance) {
        var briefing = lastBriefing();
        return configFlag || (briefing != null && config.attentionEnabled()
                              && AttentionRelevance.overrides(briefing, relevance));
    }

    public void addParticipant(CognitionPhase phase, CognitionTickParticipant participant) {
        if (phase == CognitionPhase.SOURCE_PER_SUBJECT) {
            throw new IllegalArgumentException("SOURCE_PER_SUBJECT does not accept custom participants");
        }
        customParticipants.computeIfAbsent(phase, k -> new java.util.ArrayList<>()).add(participant);
    }

    private void runCustomParticipants(CognitionPhase phase, CognitionTickContext context) {
        var participants = customParticipants.get(phase);
        if (participants == null) return;
        for (var participant : participants) {
            safeRun(() -> participant.tick(context));
        }
    }


    private void bridgeAppraisalToMood(io.casehub.neocortex.cognition.appraisal.AppraisalResult result,
                                       String agentId, String tenantId) {
        var centre = io.casehub.neocortex.cognition.mood.EmotionCentre.signal(result.emotions());
        if (centre == null) {return;}
        double p = centre[0], a = centre[1], d = centre[2];
        mood.record(new MoodSignal.DirectShift(
                Math.max(-2.0, Math.min(2.0, p)),
                Math.max(-2.0, Math.min(2.0, a)),
                Math.max(-2.0, Math.min(2.0, d)),
                "appraisal-emotions"), agentId, tenantId);
    }

    private void tickMood(String agentId, String tenantId) {
        if (mood.currentMood(agentId, tenantId).isEmpty()) {
            mood.record(new MoodSignal.InteractionAppraisal(0, 0, 0, "init"),
                        agentId, tenantId);
        }
        var result = mood.tick(agentId, tenantId);
        if (result instanceof MoodTick.Updated updated && moodPersister != null) {
            var m = updated.moodState();
            String key = moodDeltaKey(agentId, tenantId);
            double[] last = lastPersistedMood.get(key);
            if (movedEnough(last, m)) {
                moodPersister.accept(m);
                lastPersistedMood.put(key, new double[]{m.pleasure(), m.arousal(), m.dominance()});
            }
        }
    }

    /** Whether a mood is far enough from the one last recorded to be worth recording. */
    static boolean movedEnough(double @Nullable [] last, io.casehub.neocortex.memory.mood.MoodState m) {
        if (last == null) {return true;}
        double dp = m.pleasure() - last[0];
        double da = m.arousal() - last[1];
        double dd = m.dominance() - last[2];
        return Math.sqrt(dp * dp + da * da + dd * dd) >= MOOD_HISTORY_STEP;
    }

    private void safeRun(Runnable action) {
        try {
            action.run();
        } catch (io.casehub.neocortex.cognition.character.EmergentLintException e) {
            throw e;   // the emergent lint at FAIL refuses the prompt; never swallowed
        } catch (Exception e) {
            LOG.log(System.Logger.Level.WARNING, "Orchestrator operation failed", e);
        }
    }

    private <T> T safeCall(java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (io.casehub.neocortex.cognition.character.EmergentLintException e) {
            throw e;   // the emergent lint at FAIL refuses the prompt; never swallowed
        } catch (Exception e) {
            LOG.log(System.Logger.Level.WARNING, "Orchestrator operation failed", e);
            return null;
        }
    }

}
