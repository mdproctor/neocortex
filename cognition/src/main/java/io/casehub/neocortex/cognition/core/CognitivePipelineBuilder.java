/*
 * Copyright 2026-Present The Case Hub Authors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.casehub.neocortex.cognition.core;

import io.casehub.neocortex.cognition.appraisal.AppraisalStrategy;
import io.casehub.neocortex.cognition.appraisal.SalienceStrategy;
import io.casehub.neocortex.cognition.drive.DriveOrchestrator;
import io.casehub.neocortex.cognition.drive.NeedTierMappingProvider;
import io.casehub.neocortex.cognition.goal.GoalProposalOrchestrator;
import io.casehub.neocortex.cognition.innerlife.InnerLifeOrchestrator;
import io.casehub.neocortex.cognition.memory.MemoryHygieneOrchestrator;
import io.casehub.neocortex.cognition.mentalmodel.MentalModelOrchestrator;
import io.casehub.neocortex.cognition.mood.MoodOrchestrator;
import io.casehub.neocortex.cognition.narrative.NarrativeOrchestrator;
import io.casehub.neocortex.cognition.strategy.StrategyLearningOrchestrator;
import io.casehub.neocortex.cognition.subthought.SubThoughtTickParticipant;
import io.casehub.neocortex.cognition.temporal.ReflectionRetrievalOrchestrator;
import io.casehub.neocortex.cognition.temporal.TemporalFocusOrchestrator;
import io.casehub.neocortex.cognition.usermodel.UserModelOrchestrator;
import io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults;
import io.casehub.neocortex.knowledge.TermNormalizer;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.engagement.EngagementEvent;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.platform.agent.session.SessionPipeline;
import org.jspecify.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Assembles the cognition pipeline: the <b>emergent</b> stream of character. An emergent character
 * gets everything from its memories, emotions and personality facets and is never told who it is; by
 * default ({@link io.casehub.neocortex.cognition.character.CharacterSource#EMERGENT}) no author
 * briefing, voice, archetype or soft constraint reaches a prompt, and a run-time lint
 * ({@link io.casehub.neocortex.cognition.character.EmergentLintGate}) checks what hosts add.
 * {@link #characterSource} with {@code BRIEFED} is the one-place opt-in that restores the briefing.
 * The briefed stream proper is {@code cognitive-runtime} ({@code CognitiveAvatar}).
 */
public final class CognitivePipelineBuilder {

    private io.casehub.neocortex.cognition.character.@Nullable CharacterSource characterSource;
    private io.casehub.neocortex.cognition.character.@Nullable LintPolicy emergentLint;

    /**
     * Which kind of character the pipeline runs: EMERGENT (the default) or BRIEFED, which restores the
     * descriptor briefing, voice and soft constraints in the prompts exactly as before.
     */
    public CognitivePipelineBuilder characterSource(io.casehub.neocortex.cognition.character.CharacterSource source) {
        this.characterSource = source;
        return this;
    }

    /**
     * The run-time lint policy in EMERGENT mode: OFF, WARN (each distinct finding logged once) or FAIL
     * (rendering throws). Without it the {@code casehub.cognition.emergent-lint} system property, else WARN.
     */
    public CognitivePipelineBuilder emergentLint(io.casehub.neocortex.cognition.character.LintPolicy policy) {
        this.emergentLint = policy;
        return this;
    }

    private final MoodOrchestrator mood;
    private final DriveOrchestrator drives;

    private @Nullable UserModelOrchestrator userModel;
    private @Nullable MentalModelOrchestrator mentalModel;
    private @Nullable StrategyLearningOrchestrator strategy;
    private @Nullable NarrativeOrchestrator narrative;
    private @Nullable GoalProposalOrchestrator goals;
    private @Nullable MemoryHygieneOrchestrator memoryHygiene;
    private @Nullable InnerLifeOrchestrator innerLife;
    private CognitionConfig config = CognitionConfig.all();
    private @Nullable MindMapStore mindMapStore;
    private @Nullable NeedTierMappingProvider needTierMappingProvider;
    private @Nullable CognitiveAttentionMediator attentionMediator;
    private @Nullable Consumer<EngagementEvent> engagementPersister;
    private @Nullable TemporalFocusOrchestrator temporalFocus;
    private @Nullable ReflectionRetrievalOrchestrator reflectionOrchestrator;
    private @Nullable ConsolidationMediator consolidationMediator;
    private @Nullable SessionPipeline sessionPipeline;

    private @Nullable EffectiveCognitiveDefaults effectiveDefaults;
    private @Nullable AppraisalStrategy appraisalStrategy;
    private @Nullable SalienceStrategy salienceStrategy;
    private io.casehub.neocortex.caps.@Nullable SituationClassifier situationClassifier;
    private @Nullable CaseMemoryStore gutFeelingMemoryStore;
    private @Nullable SubThoughtTickParticipant subThoughtParticipant;
    private @Nullable MindMapStore driveGoalBridgeMindMapStore;
    private @Nullable TermNormalizer driveGoalBridgeTermNormalizer;
    private           io.casehub.neocortex.cognitive.index.@Nullable CognitiveProfile cognitiveProfile;
    private           io.casehub.neocortex.cognitive.index.@Nullable DomainActivation domainActivation;
    private           io.casehub.neocortex.cognition.goal.@org.jspecify.annotations.Nullable CognitiveGoalOrchestrator cognitiveGoalOrchestrator;
    private           io.casehub.neocortex.cognition.goal.CognitiveGoalConfig                                          cognitiveGoalConfig;

    private           io.casehub.neocortex.cognition.mood.@org.jspecify.annotations.Nullable GoalEmotionMoodBridge     goalEmotionMoodBridge;
    private           io.casehub.neocortex.cognitive.index.@org.jspecify.annotations.Nullable CognitiveMemoryRetriever cognitiveMemoryRetriever;
    private           java.util.function.@Nullable BiFunction<String, String, io.casehub.neocortex.entity.token.EntityIdentity> entityIdentityLookup;
    private           boolean                                                                                                   entityRenderingConfigured;
    private           io.casehub.neocortex.cognition.journal.@org.jspecify.annotations.Nullable CognitiveJournal                    cognitiveJournal;
    private           CacheEvictionScheduler                                                                                        cacheEvictionScheduler;

    private           io.casehub.neocortex.cognition.personality.@org.jspecify.annotations.Nullable DispositionSignalRecorder       dispositionSignalRecorder;
    private           io.casehub.neocortex.cognition.situational.@org.jspecify.annotations.Nullable PersonalityStateService         situationalStateService;
    private           io.casehub.neocortex.cognition.situational.@org.jspecify.annotations.Nullable SituationalDetector             situationalDetector;
    private           io.casehub.neocortex.cognition.situational.@org.jspecify.annotations.Nullable PersonalityStateIntegrator      situationalIntegrator;
    private           io.casehub.neocortex.cognition.situational.@org.jspecify.annotations.Nullable SituationalPersonalityConfig    situationalPersonalityConfig;
    private           io.casehub.neocortex.cognition.dissonance.@org.jspecify.annotations.Nullable DissonanceDetectionPhase         dissonancePhase;
    private           io.casehub.neocortex.cognition.dissonance.@org.jspecify.annotations.Nullable DissonanceDetectionConfig        dissonanceConfig;
    private           io.casehub.neocortex.cognition.drive.@org.jspecify.annotations.Nullable CuriosityDrive                        curiosityDrive;
    private           io.casehub.neocortex.mindmap.intelligence.@org.jspecify.annotations.Nullable CuriosityChannelComputer         curiosityChannelComputer;
    private @Nullable CognitiveResourcePool                                                                                         cognitiveResourcePool;
    private           io.casehub.neocortex.cognition.habit.@Nullable HabitConfig                                                    habitConfig;

    private           double                                                                                                        curiosityDeprivationBias;
    private           double                                                                                                        curiosityBaselineIntensity;


    private io.casehub.neocortex.caps.@Nullable CapsEngine capsEngine;
    private io.casehub.neocortex.cognition.interaction.@Nullable InteractionDynamics interactionDynamics;
    private @Nullable ColdStartSeeder coldStartSeeder;
    private boolean coldStartEnabled = true;

    /**
     * Interaction dynamics (history per partner, sensitisation, irritation, patience, tangents,
     * own repetition, boredom). Acts only while the {@code interactionDynamics} flag is on.
     */
    public CognitivePipelineBuilder interactionDynamics(
            io.casehub.neocortex.cognition.interaction.@Nullable InteractionDynamics interactionDynamics) {
        this.interactionDynamics = interactionDynamics;
        return this;
    }

    public CognitivePipelineBuilder coldStartSeeder(@Nullable ColdStartSeeder seeder) {
        this.coldStartSeeder = seeder;
        return this;
    }

    public CognitivePipelineBuilder coldStartEnabled(boolean enabled) {
        this.coldStartEnabled = enabled;
        return this;
    }

    private CognitivePipelineBuilder(MoodOrchestrator mood, DriveOrchestrator drives) {
        this.mood = mood;
        this.drives = drives;
    }

    public static CognitivePipelineBuilder create(MoodOrchestrator mood, DriveOrchestrator drives) {
        return new CognitivePipelineBuilder(mood, drives);
    }

    public CognitivePipelineBuilder userModel(@Nullable UserModelOrchestrator userModel) {
        this.userModel = userModel;
        return this;
    }

    public CognitivePipelineBuilder mentalModel(@Nullable MentalModelOrchestrator mentalModel) {
        this.mentalModel = mentalModel;
        return this;
    }

    public CognitivePipelineBuilder strategy(@Nullable StrategyLearningOrchestrator strategy) {
        this.strategy = strategy;
        return this;
    }

    public CognitivePipelineBuilder narrative(@Nullable NarrativeOrchestrator narrative) {
        this.narrative = narrative;
        return this;
    }

    public CognitivePipelineBuilder goals(@Nullable GoalProposalOrchestrator goals) {
        this.goals = goals;
        return this;
    }

    public CognitivePipelineBuilder memoryHygiene(@Nullable MemoryHygieneOrchestrator memoryHygiene) {
        this.memoryHygiene = memoryHygiene;
        return this;
    }

    private @Nullable CaseMemoryStore experienceHygieneStore;
    private io.casehub.neocortex.cognition.memory.ExperienceRetention experienceRetention =
            io.casehub.neocortex.cognition.memory.ExperienceRetention.defaults();

    /**
     * Memory hygiene of the agents' experience memories in {@code store}: with the
     * {@code memoryHygiene} flag on and no orchestrator given to {@link #memoryHygiene}, the core
     * gets a {@code MemoryHygieneOrchestratorImpl} that retires, on every tick and on the pipeline
     * clock, the experiences no reader can still read. The readers are those in {@code retention}
     * (the host's: consolidation phases it runs, any reader with a window of its own) plus the ones
     * this builder wires: experience consolidation's progress in the MindMap store (without a
     * MindMap store nothing counts as consolidated and nothing is retired), the newest ten
     * experiences the model-facing orchestrators read, and cross-domain affect correlation's seven
     * days when it is wired.
     */
    public CognitivePipelineBuilder experienceHygiene(@Nullable CaseMemoryStore store,
                                                      io.casehub.neocortex.cognition.memory.@Nullable ExperienceRetention retention) {
        this.experienceHygieneStore = store;
        this.experienceRetention = retention != null ? retention
                                                     : io.casehub.neocortex.cognition.memory.ExperienceRetention.defaults();
        return this;
    }

    /** The readers of experience memories this builder wires, as hygiene must respect them. */
    private io.casehub.neocortex.cognition.memory.ExperienceRetention pipelineRetention() {
        var readers = new java.util.ArrayList<io.casehub.neocortex.cognition.memory.ExperienceReader>();
        if (mindMapStore != null) {
            readers.add(io.casehub.neocortex.cognition.memory.ExperienceReaders.graduation(mindMapStore));
        } else {
            readers.add(new io.casehub.neocortex.cognition.memory.ExperienceReader() {
                @Override public String name() {return "experience-consolidation (no MindMap store: nothing is consolidated)";}
                @Override public boolean stillNeeds(io.casehub.neocortex.memory.Memory m, String tenantId) {return true;}
            });
        }
        // GoalProposalOrchestrator reads the newest 10; the user, mental-model, strategy and narrative
        // syntheses read the newest 5.
        if (goals != null) {readers.add(io.casehub.neocortex.cognition.memory.ExperienceReaders.newest("goal-proposal", 10));}
        if (userModel != null || mentalModel != null || strategy != null || narrative != null) {
            readers.add(io.casehub.neocortex.cognition.memory.ExperienceReaders.newest("model-synthesis context", 5));
        }
        if (domainActivation != null && config.domainActivationEnabled()) {
            readers.add(io.casehub.neocortex.cognition.memory.ExperienceReaders.window(
                    "domain-activation", DomainActivationParticipant.DEFAULT_WINDOW));
        }
        return experienceRetention.withReaders(readers);
    }

    public CognitivePipelineBuilder innerLife(@Nullable InnerLifeOrchestrator innerLife) {
        this.innerLife = innerLife;
        return this;
    }

    public CognitivePipelineBuilder config(CognitionConfig config) {
        this.config = config;
        return this;
    }

    public CognitivePipelineBuilder mindMapStore(@Nullable MindMapStore mindMapStore) {
        this.mindMapStore = mindMapStore;
        return this;
    }

    public CognitivePipelineBuilder needTierMappingProvider(@Nullable NeedTierMappingProvider needTierMappingProvider) {
        this.needTierMappingProvider = needTierMappingProvider;
        return this;
    }

    public CognitivePipelineBuilder attentionMediator(@Nullable CognitiveAttentionMediator attentionMediator) {
        this.attentionMediator = attentionMediator;
        return this;
    }

    public CognitivePipelineBuilder engagementPersister(@Nullable Consumer<EngagementEvent> engagementPersister) {
        this.engagementPersister = engagementPersister;
        return this;
    }

    public CognitivePipelineBuilder temporalFocus(@Nullable TemporalFocusOrchestrator temporalFocus) {
        this.temporalFocus = temporalFocus;
        return this;
    }

    public CognitivePipelineBuilder reflectionOrchestrator(@Nullable ReflectionRetrievalOrchestrator reflectionOrchestrator) {
        this.reflectionOrchestrator = reflectionOrchestrator;
        return this;
    }

    public CognitivePipelineBuilder consolidationMediator(@Nullable ConsolidationMediator consolidationMediator) {
        this.consolidationMediator = consolidationMediator;
        return this;
    }

    public CognitivePipelineBuilder sessionPipeline(@Nullable SessionPipeline sessionPipeline) {
        this.sessionPipeline = sessionPipeline;
        return this;
    }

    public CognitivePipelineBuilder effectiveDefaults(@Nullable EffectiveCognitiveDefaults effectiveDefaults) {
        this.effectiveDefaults = effectiveDefaults;
        return this;
    }

    public CognitivePipelineBuilder appraisal(@Nullable AppraisalStrategy appraisalStrategy, @Nullable SalienceStrategy salienceStrategy) {
        this.appraisalStrategy = appraisalStrategy;
        this.salienceStrategy = salienceStrategy;
        return this;
    }

    public CognitivePipelineBuilder situationClassifier(io.casehub.neocortex.caps.@Nullable SituationClassifier situationClassifier) {
        this.situationClassifier = situationClassifier;
        return this;
    }

    public CognitivePipelineBuilder gutFeeling(@Nullable CaseMemoryStore memoryStore) {
        this.gutFeelingMemoryStore = memoryStore;
        return this;
    }

    public CognitivePipelineBuilder subThoughts(@Nullable SubThoughtTickParticipant participant) {
        this.subThoughtParticipant = participant;
        return this;
    }

    public CognitivePipelineBuilder driveGoalBridge(@Nullable MindMapStore mindMapStore, @Nullable TermNormalizer termNormalizer) {
        this.driveGoalBridgeMindMapStore = mindMapStore;
        this.driveGoalBridgeTermNormalizer = termNormalizer;
        return this;
    }

    public CognitivePipelineBuilder cognitiveProfile(io.casehub.neocortex.cognitive.index.@Nullable CognitiveProfile cognitiveProfile) {
        this.cognitiveProfile = cognitiveProfile;
        return this;
    }

    public CognitivePipelineBuilder domainActivation(io.casehub.neocortex.cognitive.index.@Nullable DomainActivation domainActivation) {
        this.domainActivation = domainActivation;
        return this;
    }

    public CognitivePipelineBuilder cognitiveGoalOrchestrator(io.casehub.neocortex.cognition.goal.@org.jspecify.annotations.Nullable CognitiveGoalOrchestrator cognitiveGoalOrchestrator) {
        this.cognitiveGoalOrchestrator = cognitiveGoalOrchestrator;
        return this;
    }

    public CognitivePipelineBuilder cognitiveGoalConfig(io.casehub.neocortex.cognition.goal.@org.jspecify.annotations.Nullable CognitiveGoalConfig cognitiveGoalConfig) {
        this.cognitiveGoalConfig = cognitiveGoalConfig;
        return this;
    }


    public CognitivePipelineBuilder goalEmotionMoodBridge(io.casehub.neocortex.cognition.mood.@org.jspecify.annotations.Nullable GoalEmotionMoodBridge goalEmotionMoodBridge) {
        this.goalEmotionMoodBridge = goalEmotionMoodBridge;
        return this;
    }

    public CognitivePipelineBuilder cognitiveMemoryRetriever(io.casehub.neocortex.cognitive.index.@org.jspecify.annotations.Nullable CognitiveMemoryRetriever cognitiveMemoryRetriever) {
        this.cognitiveMemoryRetriever = cognitiveMemoryRetriever;
        return this;
    }

    public CognitivePipelineBuilder cognitiveJournal(io.casehub.neocortex.cognition.journal.@org.jspecify.annotations.Nullable CognitiveJournal journal) {
        this.cognitiveJournal = journal;
        return this;
    }

    public CognitivePipelineBuilder entityRendering(java.util.function.@Nullable BiFunction<String, String, io.casehub.neocortex.entity.token.EntityIdentity> identityLookup) {
        this.entityIdentityLookup      = identityLookup;
        this.entityRenderingConfigured = true;
        return this;
    }

    public CognitivePipelineBuilder cacheEviction(CacheEvictionScheduler scheduler) {
        this.cacheEvictionScheduler = scheduler;
        return this;
    }


    public CognitivePipelineBuilder dispositionSignalRecorder(io.casehub.neocortex.cognition.personality.@org.jspecify.annotations.Nullable DispositionSignalRecorder dispositionSignalRecorder) {
        this.dispositionSignalRecorder = dispositionSignalRecorder;
        return this;
    }

    public CognitivePipelineBuilder situationalPersonality(
            io.casehub.neocortex.cognition.situational.PersonalityStateService stateService,
            io.casehub.neocortex.cognition.situational.SituationalDetector detector,
            io.casehub.neocortex.cognition.situational.PersonalityStateIntegrator integrator,
            io.casehub.neocortex.cognition.situational.SituationalPersonalityConfig config) {
        this.situationalStateService      = stateService;
        this.situationalDetector          = detector;
        this.situationalIntegrator        = integrator;
        this.situationalPersonalityConfig = config;
        return this;
    }

    public CognitivePipelineBuilder dissonance(
            io.casehub.neocortex.cognition.dissonance.DissonanceDetectionPhase phase,
            io.casehub.neocortex.cognition.dissonance.DissonanceDetectionConfig config) {
        this.dissonancePhase  = phase;
        this.dissonanceConfig = config;
        return this;
    }


    /**
     * Sets the shared cognitive resource pool used by both search budget and emotion regulation.
     */
    public CognitivePipelineBuilder cognitiveResourcePool(@Nullable CognitiveResourcePool cognitiveResourcePool) {
        this.cognitiveResourcePool = cognitiveResourcePool;
        return this;
    }

    public CognitivePipelineBuilder habitConfig(io.casehub.neocortex.cognition.habit.@Nullable HabitConfig habitConfig) {
        this.habitConfig = habitConfig;
        return this;
    }


    public CognitivePipelineBuilder searchBudget(
            io.casehub.neocortex.cognition.drive.@org.jspecify.annotations.Nullable CuriosityDrive curiosityDrive,
            @Nullable CognitiveResourcePool cognitiveResourcePool) {
        this.curiosityDrive        = curiosityDrive;
        this.cognitiveResourcePool = cognitiveResourcePool;
        return this;
    }

    /**
     * The curiosity section over the drive's own channel: the deprivation bias is the one the
     * drive uses (per agent), so the drive, the section and the search budget read one value.
     */
    public CognitivePipelineBuilder curiosity(
            io.casehub.neocortex.cognition.drive.CuriosityDrive curiosityDrive,
            io.casehub.neocortex.mindmap.intelligence.CuriosityChannelComputer channelComputer,
            double baselineIntensity) {
        return curiosity(curiosityDrive, channelComputer, Double.NaN, baselineIntensity);
    }

    public CognitivePipelineBuilder curiosity(
            io.casehub.neocortex.cognition.drive.CuriosityDrive curiosityDrive,
            io.casehub.neocortex.mindmap.intelligence.CuriosityChannelComputer channelComputer,
            double deprivationBias,
            double baselineIntensity) {
        this.curiosityDrive             = curiosityDrive;
        this.curiosityChannelComputer   = channelComputer;
        this.curiosityDeprivationBias   = deprivationBias;
        this.curiosityBaselineIntensity = baselineIntensity;
        return this;
    }


    /**
     * The CAPS engine. Regulation and coping use it to pick strategies from the agent's learned
     * network and to learn which strategies work in which social context; without it both fall
     * back to the predictor and the model alone.
     */
    public CognitivePipelineBuilder capsEngine(io.casehub.neocortex.caps.@Nullable CapsEngine capsEngine) {
        this.capsEngine = capsEngine;
        return this;
    }

    private io.casehub.neocortex.social.inference.@Nullable SocialInference socialInference;

    private io.casehub.neocortex.cognition.memory.@Nullable RetentionConfigSupplier retentionConfigSupplier;

    /**
     * The retention threshold the built-in experience hygiene reads on every pass (for instance
     * {@code AdaptiveRetentionConfig}, which {@code HygieneAdaptationPhase} adjusts). Without it
     * {@code RetentionConfig.DEFAULT}.
     */
    public CognitivePipelineBuilder retentionConfig(
            io.casehub.neocortex.cognition.memory.@Nullable RetentionConfigSupplier supplier) {
        this.retentionConfigSupplier = supplier;
        return this;
    }

    private io.casehub.neocortex.cognition.regulation.@Nullable ProactiveAvoidanceMode proactiveMode;
    private java.time.@Nullable Duration proactiveDecay;

    /**
     * Proactive regulation (situation selection): on a tick whose regulation context names a
     * location, past regulation episodes there that went badly propose avoidance goals, weighted
     * by {@code exp(-elapsed / decayTimeConstant)}. Needs goals, effective defaults and a MindMap
     * store. Opt-in: the mode and the time constant are design choices with no evidence-based
     * default.
     */
    public CognitivePipelineBuilder proactiveRegulation(
            io.casehub.neocortex.cognition.regulation.ProactiveAvoidanceMode mode,
            java.time.Duration decayTimeConstant) {
        this.proactiveMode = mode;
        this.proactiveDecay = decayTimeConstant;
        return this;
    }

    /**
     * Evidence-based belief about who the people around the agent are. Acts only while the
     * {@code socialInference} subsystem flag is on, for agents registered with
     * {@code core.socialBeliefs()}.
     */
    public CognitivePipelineBuilder socialInference(
            io.casehub.neocortex.social.inference.@Nullable SocialInference socialInference) {
        this.socialInference = socialInference;
        return this;
    }

    private io.casehub.neocortex.cognitive.index.prospect.@Nullable StandingProspects standingProspects;
    private java.time.@Nullable Clock anticipationClock;

    /**
     * What the agent is looking ahead to: held fears and hopes about dated events, growing as
     * they near. Acts only while the {@code anticipation} subsystem flag is on. The clock should
     * be the one the prospects were built with.
     */
    public CognitivePipelineBuilder anticipation(
            io.casehub.neocortex.cognitive.index.prospect.@Nullable StandingProspects standingProspects,
            java.time.Clock clock) {
        this.standingProspects = standingProspects;
        this.anticipationClock = clock;
        return this;
    }

    private java.time.@Nullable Clock clock;

    /**
     * The clock everything the core constructs tells time by. Without it the system clock is
     * used. Parts built by the caller and passed in (mood, drives, interaction dynamics,
     * anticipation) should be given the same clock.
     */
    private io.casehub.neocortex.cognitive.world.@Nullable IdSource idSource;

    /**
     * Where the ids the core mints come from. Without it random UUIDs; with a
     * {@link io.casehub.neocortex.cognitive.world.SequenceIdSource} (and sequence id sources on the
     * stores) a run is exactly replayable.
     */
    public CognitivePipelineBuilder idSource(io.casehub.neocortex.cognitive.world.IdSource idSource) {
        this.idSource = idSource;
        return this;
    }

    public CognitivePipelineBuilder clock(java.time.Clock clock) {
        this.clock = clock;
        return this;
    }

    public CognitionCore build() {
        var hygiene = memoryHygiene;
        if (hygiene == null && experienceHygieneStore != null && config.memoryHygieneEnabled()) {
            hygiene = new io.casehub.neocortex.cognition.memory.MemoryHygieneOrchestratorImpl(
                    experienceHygieneStore, pipelineRetention(),
                    retentionConfigSupplier != null ? retentionConfigSupplier
                                                    : () -> io.casehub.neocortex.cognition.memory.RetentionConfig.DEFAULT,
                    e -> {},
                    clock != null ? clock : java.time.Clock.systemUTC());
        }
        var core = new CognitionCore(
                mood, drives, userModel, mentalModel, strategy, narrative,
                goals, hygiene, innerLife, config,
                mindMapStore, needTierMappingProvider, attentionMediator,
                engagementPersister, temporalFocus, reflectionOrchestrator,
                consolidationMediator, sessionPipeline);
        if (characterSource != null) {
            core.setCharacterSource(characterSource);
        }
        if (emergentLint != null) {
            core.setEmergentLint(emergentLint);
        }
        if (habitConfig != null) {
            core.setHabitConfig(habitConfig);
        }
        if (coldStartSeeder != null && coldStartEnabled) {
            core.configureColdStart(coldStartSeeder);
        }
        if (idSource != null) {
            core.setIdSource(idSource);
        }
        // What a world save point of this pipeline covers (CognitiveWorld.of(core, tenant)).
        if (mindMapStore != null) {core.registerWorldComponent("mindmap", mindMapStore);}
        var memoryStore = experienceHygieneStore != null ? experienceHygieneStore : gutFeelingMemoryStore;
        if (memoryStore != null) {core.registerWorldComponent("memory", memoryStore);}
        if (capsEngine != null) {core.registerWorldComponent("caps", capsEngine);}
        if (effectiveDefaults != null) {core.registerWorldComponent("defaults", effectiveDefaults);}
        if (hygiene != null) {core.registerWorldComponent("hygiene", hygiene);}
        if (clock != null) {
            core.setClock(clock);
        }

        if (effectiveDefaults != null) {
            core.setEffectiveDefaults(effectiveDefaults);
        }
        if (appraisalStrategy != null && salienceStrategy != null) {
            core.configureAppraisal(appraisalStrategy, salienceStrategy,
                                    effectiveDefaults, situationClassifier);
        }
        core.setCognitiveResourcePool(cognitiveResourcePool);
        core.setRegulationCapsEngine(capsEngine);
        core.configureRegulation();
        core.configureRegulationGoals();
        if (cognitiveMemoryRetriever != null) {
            core.configureCognitiveMemoryRetriever(cognitiveMemoryRetriever);
        }
        if (gutFeelingMemoryStore != null) {
            core.configureGutFeeling(gutFeelingMemoryStore, mood);
        }
        if (subThoughtParticipant != null) {
            core.configureSubThoughts(subThoughtParticipant);
        }
        if (driveGoalBridgeMindMapStore != null && driveGoalBridgeTermNormalizer != null) {
            core.configureDriveGoalBridge(driveGoalBridgeMindMapStore, driveGoalBridgeTermNormalizer);
        }
        if (cognitiveProfile != null) {
            core.configureCognitiveProfile(cognitiveProfile);
        }
        if (domainActivation != null) {
            core.configureDomainActivation(domainActivation);
        }
        if (cognitiveGoalOrchestrator != null) {
            core.configureCognitiveGoalOrchestrator(cognitiveGoalOrchestrator);
        }
        if (cognitiveGoalConfig != null) {
            core.setCognitiveGoalConfig(cognitiveGoalConfig);
        }
        if (goalEmotionMoodBridge != null) {
            core.configureGoalEmotionMoodBridge(goalEmotionMoodBridge);
        }
        if (entityRenderingConfigured) {
            core.configureEntityRendering(entityIdentityLookup);
        }
        if (cognitiveJournal != null) {
            core.configureCognitiveJournal(cognitiveJournal);
        }
        if (dispositionSignalRecorder != null) {
            core.setDispositionSignalRecorder(dispositionSignalRecorder);
        }
        if (cacheEvictionScheduler != null) {
            core.configureCacheEviction(cacheEvictionScheduler);
        }
        if (situationalStateService != null && situationalDetector != null
                && situationalIntegrator != null && situationalPersonalityConfig != null
                && effectiveDefaults != null) {
            core.configureSituationalPersonality(
                    situationalStateService, situationalDetector,
                    situationalIntegrator, situationalPersonalityConfig, effectiveDefaults);
        }
        if (dissonancePhase != null && dissonanceConfig != null) {
            core.configureDissonance(dissonancePhase, dissonanceConfig);
        }
        if (effectiveDefaults != null && mindMapStore != null) {
            core.configureSearchBudget(drives, mood, effectiveDefaults, mindMapStore,
                    curiosityDrive, cognitiveResourcePool);
        }
        if (curiosityDrive != null && curiosityChannelComputer != null && mindMapStore != null) {
            if (Double.isNaN(curiosityDeprivationBias)) {
                core.configureCuriosity(curiosityDrive, curiosityChannelComputer, mindMapStore, curiosityBaselineIntensity);
            } else {
                core.configureCuriosity(curiosityDrive, curiosityChannelComputer, mindMapStore,
                        curiosityDeprivationBias, curiosityBaselineIntensity);
            }
        }
        if (standingProspects != null) {
            core.configureAnticipation(standingProspects,
                                       anticipationClock != null ? anticipationClock : core.clock());
        }
        if (socialInference != null) {
            core.configureSocialInference(socialInference);
        }
        if (proactiveMode != null && proactiveDecay != null && goals != null && effectiveDefaults != null
            && mindMapStore != null) {
            // One "tick" of the participant's decay is the whole time constant: weight = exp(-elapsed / constant).
            core.configureProactiveRegulation(goals, mindMapStore, effectiveDefaults, "cognitive", proactiveMode,
                                              1, Math.max(1, proactiveDecay.toSeconds()));
        }
        if (interactionDynamics != null) {
            core.configureInteractionDynamics(interactionDynamics);
        }
        core.configureTheoryOfMind();

        logCapabilityManifest(core);
        return core;
    }

    private static void logCapabilityManifest(CognitionCore core) {
        var log = System.getLogger(CognitivePipelineBuilder.class.getName());
        log.log(System.Logger.Level.INFO, () -> "Cognitive capabilities:" + core.capabilityManifest().stream()
                .map(status -> "\n  " + status)
                .collect(java.util.stream.Collectors.joining()));
        var unwired = core.enabledButUnwired();
        if (!unwired.isEmpty()) {
            log.log(System.Logger.Level.WARNING,
                    "Cognitive capabilities enabled but not wired (they will do nothing): {0}", unwired);
        }
    }
}
