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
import io.casehub.neocortex.cognition.temporal.ReflectionRetrievalOrchestrator;
import io.casehub.neocortex.cognition.temporal.TemporalFocusOrchestrator;
import io.casehub.neocortex.cognition.usermodel.UserModelOrchestrator;
import io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.engagement.EngagementEvent;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.platform.agent.session.SessionPipeline;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.util.function.Consumer;

/**
 * Produces fully-wired CognitionCore instances with zero application boilerplate.
 *
 * Applications inject this factory and call {@link #create(CognitionConfig)} —
 * the factory auto-discovers all available cognitive SPIs via CDI and wires
 * appraisal, gut feeling, and sub-thought pipelines automatically.
 *
 * Replaces the imperative configure*() pattern where every application had
 * to manually call configureAppraisal(), configureGutFeeling(), etc.
 */
@ApplicationScoped
public class CognitionCoreFactory {

    @Inject Instance<MoodOrchestrator> mood;
    @Inject Instance<DriveOrchestrator> drives;
    @Inject Instance<UserModelOrchestrator> userModel;
    @Inject Instance<MentalModelOrchestrator> mentalModel;
    @Inject Instance<StrategyLearningOrchestrator> strategy;
    @Inject Instance<NarrativeOrchestrator> narrative;
    @Inject Instance<GoalProposalOrchestrator> goals;
    @Inject Instance<MemoryHygieneOrchestrator> memoryHygiene;
    @Inject Instance<InnerLifeOrchestrator> innerLife;
    @Inject Instance<MindMapStore> mindMapStore;
    @Inject Instance<NeedTierMappingProvider> needTierMapping;
    @Inject Instance<CognitiveAttentionMediator> attentionMediator;
    @Inject Instance<TemporalFocusOrchestrator> temporalFocus;
    @Inject Instance<ReflectionRetrievalOrchestrator> reflectionOrchestrator;
    @Inject Instance<ConsolidationMediator> consolidationMediator;
    @Inject Instance<EffectiveCognitiveDefaults> effectiveDefaults;

    @Inject Instance<AppraisalStrategy> appraisalStrategy;
    @Inject Instance<SalienceStrategy> salienceStrategy;
    @Inject Instance<CaseMemoryStore> memoryStore;
    @Inject Instance<io.casehub.neocortex.cognition.subthought.SubThoughtTickParticipant> subThoughtParticipant;
    @Inject Instance<io.casehub.neocortex.knowledge.TermNormalizer> termNormalizer;
    @Inject Instance<SessionPipeline> sessionPipeline;
    @Inject Instance<io.casehub.neocortex.caps.SituationClassifier> situationClassifier;
    @Inject Instance<io.casehub.neocortex.caps.CapsEngine> capsEngine;
    @Inject Instance<io.casehub.neocortex.cognitive.observability.PipelineSnapshotStore> pipelineSnapshotStore;
    @Inject Instance<Consumer<EngagementEvent>> engagementPersister;
    @Inject
            Instance<io.casehub.neocortex.cognitive.index.CognitiveProfile> cognitiveProfile;
    @Inject
    Instance<io.casehub.neocortex.cognitive.index.DomainActivation> domainActivation;
    @Inject
    Instance<io.casehub.neocortex.cognition.goal.CognitiveGoalOrchestrator> cognitiveGoalOrchestrator;
    @Inject
    Instance<io.casehub.neocortex.cognition.goal.CognitiveGoalConfig>       cognitiveGoalConfig;

    @Inject
    Instance<io.casehub.neocortex.cognition.mood.GoalEmotionMoodBridge>     goalEmotionMoodBridge;
    @Inject
    Instance<io.casehub.neocortex.cognitive.index.CognitiveMemoryRetriever> cognitiveMemoryRetriever;
    @Inject
    Instance<io.casehub.neocortex.entity.token.cdi.EntityIdentityCache>     entityIdentityCache;
    @Inject
    Instance<io.casehub.neocortex.cognition.journal.CognitiveJournal>       cognitiveJournal;
    @Inject
    Instance<io.casehub.neocortex.cognition.personality.DispositionSignalRecorder> dispositionSignalRecorder;
    @Inject
    Instance<io.casehub.neocortex.cognition.situational.PersonalityStateService>   situationalStateService;
    @Inject
    Instance<io.casehub.neocortex.cognition.situational.SituationalDetector>       situationalDetector;
    @Inject
    Instance<io.casehub.neocortex.cognition.situational.PersonalityStateIntegrator> situationalIntegrator;
    @Inject
    Instance<io.casehub.neocortex.cognition.situational.SituationalPersonalityConfig> situationalPersonalityConfig;
    @Inject
    Instance<io.casehub.neocortex.cognition.dissonance.DissonanceDetectionPhase>      dissonancePhase;
    @Inject
    Instance<io.casehub.neocortex.cognition.dissonance.DissonanceDetectionConfig>     dissonanceConfig;
    @Inject
    Instance<io.casehub.neocortex.cognition.drive.CuriosityDrive>                    curiosityDrive;
    @Inject
    Instance<io.casehub.neocortex.mindmap.intelligence.CuriosityChannelComputer>     curiosityChannelComputer;
    @Inject
    Instance<CognitiveResourcePool>                                                   cognitiveResourcePool;
    @Inject
    Instance<java.time.Clock>                                                         clock;
    @Inject
    Instance<io.casehub.neocortex.mindmap.intelligence.consolidation.SubThoughtConsolidationPhase> subThoughtConsolidation;
    @Inject
    Instance<io.casehub.neocortex.mindmap.intelligence.consolidation.GoalRecognitionPhase>        goalRecognition;
    @Inject
    Instance<io.casehub.neocortex.mindmap.intelligence.consolidation.RecurringThoughtPhase>       recurringThought;
    @Inject
    Instance<io.casehub.neocortex.mindmap.intelligence.consolidation.EdgeInferencePhase>          edgeInference;
    @Inject
    Instance<io.casehub.neocortex.cognition.habit.HabitConfig>                                    habitConfig;
    @Inject
    Instance<io.casehub.neocortex.social.inference.SocialInference>                               socialInference;
    @Inject
    Instance<io.casehub.neocortex.cognitive.world.IdSource>                                       idSource;
    @Inject
    Instance<io.casehub.neocortex.cognition.memory.RetentionConfigSupplier>                       retentionConfigSupplier;
    @Inject
    Instance<io.casehub.neocortex.cognition.memory.RetentionConfig>                               retentionConfig;
    @Inject
    Instance<io.casehub.neocortex.cognition.mood.MoodCongruenceConfig>                            moodCongruenceConfig;
    @Inject
    Instance<ColdStartSeeder>                                                                     coldStartSeeder;
    @Inject
    @org.eclipse.microprofile.config.inject.ConfigProperty(
            name = "casehub.cognition.cold-start.enabled",
            defaultValue = "true")
    boolean coldStartEnabledConfig;

    /** Proactive regulation is opt-in: its mode and time constant are design choices with no evidence-based default. */
    @Inject
    @org.eclipse.microprofile.config.inject.ConfigProperty(
            name = "casehub.cognition.proactive-regulation.enabled", defaultValue = "false")
    boolean proactiveRegulationEnabled;
    @Inject
    @org.eclipse.microprofile.config.inject.ConfigProperty(
            name = "casehub.cognition.proactive-regulation.mode", defaultValue = "LOCATION_AND_AGENTS")
    String proactiveRegulationMode;
    /** Design choice: how long a bad episode at a place keeps proposing avoidance (weight exp(-elapsed / constant)). */
    @Inject
    @org.eclipse.microprofile.config.inject.ConfigProperty(
            name = "casehub.cognition.proactive-regulation.decay-time-constant", defaultValue = "PT24H")
    String proactiveRegulationDecay;


    /**
     * The readers of experience memories among the consolidation phases this application runs (the
     * ones resolvable as beans), for memory hygiene to respect. The pipeline builder adds the readers
     * it wires itself.
     */
    private io.casehub.neocortex.cognition.memory.ExperienceRetention experienceRetention() {
        var readers = new java.util.ArrayList<io.casehub.neocortex.cognition.memory.ExperienceReader>();
        var store = mindMapStore != null && mindMapStore.isResolvable() ? mindMapStore.get() : null;
        if (store != null && subThoughtConsolidation != null && subThoughtConsolidation.isResolvable()) {
            readers.add(io.casehub.neocortex.cognition.memory.ExperienceReaders.subThoughtConsolidation(store));
        }
        if (store != null && goalRecognition != null && goalRecognition.isResolvable()) {
            readers.add(io.casehub.neocortex.cognition.memory.ExperienceReaders.goalRecognition(store));
        }
        if (recurringThought != null && recurringThought.isResolvable()) {
            // RecurringThoughtPhase reads the agent's newest 200; the scorer counts recurrences within
            // the agent's derived recurrence window.
            readers.add(io.casehub.neocortex.cognition.memory.ExperienceReaders.newest("recurring-thought", 200));
            var defaults = effectiveDefaults.isResolvable() ? effectiveDefaults.get() : null;
            readers.add(io.casehub.neocortex.cognition.memory.ExperienceReaders.window("recurring-thought", (agentId, tenantId) -> {
                var config = defaults != null ? defaults.forAgentOrDefaults(tenantId, agentId).recurringThoughtConfig() : null;
                return config != null ? config.recurrenceWindow()
                                      : io.casehub.neocortex.cognitive.RecurringThoughtConfig.defaults().recurrenceWindow();
            }));
        }
        if (edgeInference != null && edgeInference.isResolvable()) {
            // Reads the tenant's newest 500; kept per agent here, which keeps at least as many.
            readers.add(io.casehub.neocortex.cognition.memory.ExperienceReaders.newest("edge-inference", 500));
        }
        return io.casehub.neocortex.cognition.memory.ExperienceRetention.defaults().withReaders(readers);
    }


    /** Prefix of the per-subsystem switches {@link #withConfiguredOverrides} reads. */
    public static final String SUBSYSTEM_PROPERTY_PREFIX = "casehub.cognition.subsystem.";

    /**
     * {@code base} with each subsystem switched as {@code casehub.cognition.subsystem.<name>.enabled}
     * says, where set (e.g. {@code casehub.cognition.subsystem.appraisal.enabled=false}). Lets a
     * host that starts from {@link CognitionConfig#all()} switch subsystems off in configuration.
     */
    public static CognitionConfig withConfiguredOverrides(CognitionConfig base) {
        var cfg = org.eclipse.microprofile.config.ConfigProvider.getConfig();
        return base.withOverrides(name -> cfg.getOptionalValue(SUBSYSTEM_PROPERTY_PREFIX + name + ".enabled", Boolean.class));
    }

    public CognitionCore create(CognitionConfig config) {
        // One clock for everything the factory and the core construct: the host's Clock bean
        // when it produces one, otherwise the system clock (CognitionDefaultBeans' default).
        java.time.Clock pipelineClock = clock != null && clock.isResolvable() ? clock.get()
                                                                              : java.time.Clock.systemUTC();
        var builder = CognitivePipelineBuilder.create(resolve(mood), resolve(drives))
                                              // EMERGENT unless casehub.cognition.character-source=BRIEFED
                                              .characterSource(io.casehub.neocortex.cognition.character.CharacterConfig.source())
                                              .emergentLint(io.casehub.neocortex.cognition.character.CharacterConfig.lintPolicy())
                                              .clock(pipelineClock)
                                              .retentionConfig(retentionSupplier())
                                              .userModel(resolve(userModel))
                                              .mentalModel(resolve(mentalModel))
                                              .strategy(resolve(strategy))
                                              .narrative(resolve(narrative))
                                              .goals(resolve(goals))
                                              .memoryHygiene(resolve(memoryHygiene))
                                              .experienceHygiene(resolve(memoryStore), experienceRetention())
                                              .innerLife(resolve(innerLife))
                                              .config(config)
                                              .mindMapStore(resolve(mindMapStore))
                                              .needTierMappingProvider(resolve(needTierMapping))
                                              .attentionMediator(resolve(attentionMediator))
                                              .engagementPersister(resolve(engagementPersister))
                                              .temporalFocus(resolve(temporalFocus))
                                              .reflectionOrchestrator(resolve(reflectionOrchestrator))
                                              .consolidationMediator(resolve(consolidationMediator))
                                              .sessionPipeline(resolve(sessionPipeline));

        if (idSource != null && idSource.isResolvable()) {
            // Without one the core mints random UUIDs; with a counted source a run replays exactly.
            builder.idSource(idSource.get());
        }
        if (effectiveDefaults.isResolvable()) {
            var defaults = effectiveDefaults.get();
            if (cognitiveJournal.isResolvable()) {
                var journal = cognitiveJournal.get();
                defaults.setDerivationObserverFactory(
                        tenantId -> {
                            var bridge = new DerivationJournalBridge(journal, tenantId);
                            bridge.setClock(pipelineClock);
                            return bridge;
                        });
            }
            builder.effectiveDefaults(defaults);
        }
        if (appraisalStrategy.isResolvable() && salienceStrategy.isResolvable()) {
            builder.appraisal(appraisalStrategy.get(), salienceStrategy.get());
        }
        if (memoryStore.isResolvable() && mood.isResolvable()) {
            builder.gutFeeling(memoryStore.get());
        }
        if (subThoughtParticipant.isResolvable()) {
            builder.subThoughts(subThoughtParticipant.get());
        }
        if (mindMapStore.isResolvable() && termNormalizer.isResolvable()) {
            builder.driveGoalBridge(mindMapStore.get(), termNormalizer.get());
        }
        if (situationClassifier.isResolvable()) {
            builder.situationClassifier(situationClassifier.get());
        }
        if (cognitiveProfile.isResolvable()) {
            builder.cognitiveProfile(cognitiveProfile.get());
        }
        if (domainActivation.isResolvable()) {
            builder.domainActivation(domainActivation.get());
        }
        if (cognitiveGoalOrchestrator.isResolvable()) {
            builder.cognitiveGoalOrchestrator(cognitiveGoalOrchestrator.get());
        }
        if (cognitiveGoalConfig.isResolvable()) {
            builder.cognitiveGoalConfig(cognitiveGoalConfig.get());
        }
        if (goalEmotionMoodBridge.isResolvable()) {
            builder.goalEmotionMoodBridge(goalEmotionMoodBridge.get());
        }
        if (cognitiveMemoryRetriever.isResolvable()) {
            builder.cognitiveMemoryRetriever(cognitiveMemoryRetriever.get());
        }
        if (entityIdentityCache.isResolvable()) {
            var cache = entityIdentityCache.get();
            builder.entityRendering((entityId, tenantId) -> cache.getIdentity(entityId, tenantId));
        } else {
            builder.entityRendering(null);
        }
        if (cognitiveJournal.isResolvable()) {
            builder.cognitiveJournal(cognitiveJournal.get());
        }
        if (dispositionSignalRecorder.isResolvable()) {
            builder.dispositionSignalRecorder(dispositionSignalRecorder.get());
        }
        if (situationalStateService.isResolvable() && situationalDetector.isResolvable()
                && situationalIntegrator.isResolvable() && situationalPersonalityConfig.isResolvable()) {
            builder.situationalPersonality(
                    situationalStateService.get(), situationalDetector.get(),
                    situationalIntegrator.get(), situationalPersonalityConfig.get());
        }
        if (dissonancePhase.isResolvable() && dissonanceConfig.isResolvable()) {
            builder.dissonance(dissonancePhase.get(), dissonanceConfig.get());
        }
        builder.cognitiveResourcePool(resolve(cognitiveResourcePool));
        if (capsEngine != null && capsEngine.isResolvable()) {
            builder.capsEngine(capsEngine.get());
        }
        builder.searchBudget(resolve(curiosityDrive), resolve(cognitiveResourcePool));
        if (curiosityDrive.isResolvable() && curiosityChannelComputer.isResolvable()) {
            // The curiosity section reads the drive's own deprivation bias (one source of truth);
            // baseline intensity 0.4 as before (design choice).
            builder.curiosity(curiosityDrive.get(), curiosityChannelComputer.get(), 0.4);
        }

        // Per-agent caches are evicted when idle; without a scheduler they grow for the life of
        // the process.
        builder.cacheEviction(new CacheEvictionScheduler(pipelineClock));
        if (config.anticipationEnabled() && mindMapStore != null && mindMapStore.isResolvable()) {
            var anticipationClock = pipelineClock;
            builder.anticipation(new io.casehub.neocortex.cognitive.index.prospect.StandingProspects(
                    mindMapStore.get(), resolve(memoryStore), anticipationClock,
                    io.casehub.neocortex.cognitive.index.prospect.AnticipationConfig.defaults()), anticipationClock);
        }
        if (config.socialInferenceEnabled()) {
            // The host's SocialInference bean when it produces one, otherwise exact in-memory inference.
            builder.socialInference(socialInference != null && socialInference.isResolvable()
                                    ? socialInference.get()
                                    : new io.casehub.neocortex.social.inference.InMemorySocialInference());
        }
        if (config.interactionDynamicsEnabled()) {
            builder.interactionDynamics(new io.casehub.neocortex.cognition.interaction.InteractionDynamics(
                    io.casehub.neocortex.cognition.interaction.InteractionDynamicsConfig.defaults(),
                    pipelineClock));
        }

        if (proactiveRegulationEnabled) {
            builder.proactiveRegulation(
                    io.casehub.neocortex.cognition.regulation.ProactiveAvoidanceMode.valueOf(
                            proactiveRegulationMode != null ? proactiveRegulationMode.strip() : "LOCATION_AND_AGENTS"),
                    java.time.Duration.parse(proactiveRegulationDecay != null ? proactiveRegulationDecay.strip() : "PT24H"));
        }
        if (coldStartSeeder != null && coldStartSeeder.isResolvable()) {
            builder.coldStartSeeder(coldStartSeeder.get());
        }
        builder.coldStartEnabled(coldStartEnabledConfig);

        var core = builder.build();
        if (core.memoryHygiene() != null) {
            builtHygiene.add(core.memoryHygiene());
        }

        // Mood history is what cross-domain affect correlation and the gut-feeling fallback
        // read; nothing recorded it unless a host installed a persister.
        if (memoryStore != null && memoryStore.isResolvable()) {
            var store = memoryStore.get();
            core.setMoodPersister(state -> {
                try {
                    store.store(io.casehub.neocortex.memory.mood.MoodEvents.toMemoryInput(state));
                } catch (SecurityException e) {
                    throw e;
                } catch (RuntimeException e) {
                    System.getLogger(CognitionCoreFactory.class.getName())
                          .log(System.Logger.Level.DEBUG, "Mood state not persisted", e);
                }
            });
        }
        if (pipelineSnapshotStore != null && pipelineSnapshotStore.isResolvable()) {
            core.configurePipelineSnapshotStore(pipelineSnapshotStore.get());
        }
        if (habitConfig != null && habitConfig.isResolvable()) {
            core.setHabitConfig(habitConfig.get());
        }
        return core;
    }

    /**
     * The retention threshold hygiene reads: the host's (or {@code AdaptiveRetentionConfig}'s)
     * {@code RetentionConfigSupplier} bean, else the {@code RetentionConfig} bean, else the default.
     */
    /** Hygiene orchestrators of the pipelines this factory built, by identity (a host bean is shared). */
    private final java.util.Set<io.casehub.neocortex.cognition.memory.MemoryHygieneOrchestrator> builtHygiene =
            java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()));

    /**
     * The knowledge-gap summary for a tenant across every pipeline this factory built: what
     * {@code HygieneAdaptationPhase} reads to tune the shared retention threshold.
     */
    public io.casehub.neocortex.memory.KnowledgeGapSummary tenantGapSummary(String tenantId) {
        int low = 0, groups = 0, scored = 0;
        synchronized (builtHygiene) {
            for (var h : builtHygiene) {
                var s = h.tenantGapSummary(tenantId);
                low += s.lowRetentionCount();
                groups += s.consolidationGroups();
                scored += s.totalScored();
            }
        }
        return scored == 0 ? io.casehub.neocortex.memory.KnowledgeGapSummary.empty()
                           : new io.casehub.neocortex.memory.KnowledgeGapSummary(low, groups, scored);
    }

    private io.casehub.neocortex.cognition.memory.RetentionConfigSupplier retentionSupplier() {
        if (retentionConfigSupplier != null && retentionConfigSupplier.isResolvable()) {
            return retentionConfigSupplier.get();
        }
        var fixed = retentionConfig != null && retentionConfig.isResolvable()
                    ? retentionConfig.get() : io.casehub.neocortex.cognition.memory.RetentionConfig.DEFAULT;
        return () -> fixed;
    }

    private static <T> T resolve(Instance<T> instance) {
        return instance.isResolvable() ? instance.get() : null;
    }
}
