package io.casehub.neocortex.cognition;

import io.casehub.neocortex.cognition.belief.BeliefRevisionConfig;
import io.casehub.neocortex.cognition.core.CognitiveImpact;
import io.casehub.neocortex.cognition.core.CognitiveResourcePool;
import io.casehub.neocortex.cognition.core.DefaultCognitiveResourcePool;
import io.casehub.neocortex.cognition.core.InteractionMapper;
import io.casehub.neocortex.cognition.core.SubjectResolver;
import io.casehub.neocortex.cognition.dissonance.DissonanceDetectionConfig;
import io.casehub.neocortex.cognition.drive.DriveConfig;
import io.casehub.neocortex.cognition.emergence.NormDetectionConfig;
import io.casehub.neocortex.cognition.emergence.NormFilter;
import io.casehub.neocortex.cognition.goal.CognitiveGoalConfig;
import io.casehub.neocortex.cognition.goal.GoalEscalationConfig;
import io.casehub.neocortex.cognition.goal.GoalProposalConfig;
import io.casehub.neocortex.cognition.innerlife.InnerLifeConfig;
import io.casehub.neocortex.cognition.memory.ConfidenceScorer;
import io.casehub.neocortex.cognition.memory.ConsolidationSummariser;
import io.casehub.neocortex.cognition.memory.IntegrityChecker;
import io.casehub.neocortex.cognition.memory.RetentionConfig;
import io.casehub.neocortex.cognition.memory.SemanticIntegrityChecker;
import io.casehub.neocortex.cognition.mentalmodel.MentalModelConfig;
import io.casehub.neocortex.cognition.mentalmodel.MentalModelLookup;
import io.casehub.neocortex.cognition.mood.MoodConfig;
import io.casehub.neocortex.cognition.mood.MoodCongruenceConfig;
import io.casehub.neocortex.cognition.narrative.NarrativeConfig;
import io.casehub.neocortex.cognition.personality.DirectIsolatedTransactions;
import io.casehub.neocortex.cognition.personality.DispositionEvolutionConfig;
import io.casehub.neocortex.cognition.personality.IsolatedTransactions;
import io.casehub.neocortex.cognition.strategy.StrategyLearningConfig;
import io.casehub.neocortex.cognition.usermodel.UserModelConfig;
import io.casehub.neocortex.cognitive.SearchBudgetConfig;
import io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults;
import io.casehub.neocortex.memory.cbr.CbrRecordStore;
import io.casehub.platform.agent.session.SessionPipeline;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import java.util.List;
import java.util.Set;

@ApplicationScoped
public class CognitionDefaultBeans {

    @Inject
    Instance<SessionPipeline> sessionPipelineInstance;

    @Produces
    @DefaultBean
    @Singleton
    java.time.Clock clock() {
        return java.time.Clock.systemUTC();
    }

    @Produces
    @DefaultBean
    @Singleton
    CognitiveResourcePool cognitiveResourcePool(EffectiveCognitiveDefaults effectiveDefaults, java.time.Clock clock) {
        return new DefaultCognitiveResourcePool(effectiveDefaults, clock);
    }


    /**
     * Belief revision runs unless switched off. It still needs a session pipeline, so an
     * installation without a model does nothing; the property exists to turn it off where the
     * model calls are not wanted.
     */
    @Produces @DefaultBean @Singleton
    BeliefRevisionConfig beliefRevisionConfig(
            @org.eclipse.microprofile.config.inject.ConfigProperty(
                    name = "casehub.cognition.belief-revision.enabled", defaultValue = "true") boolean enabled) {
        return new BeliefRevisionConfig(enabled, 0.15, 0.3, 0.6);
    }

    /**
     * Dissonance detection runs unless switched off, for the same reason as belief revision.
     * Before, it defaulted to off with no setting to turn it on, so the dissonance flag in
     * {@link CognitionConfig} enabled a participant that never had a tension to report.
     */
    @Produces
    @DefaultBean
    @Singleton
    DissonanceDetectionConfig dissonanceDetectionConfig(
            @org.eclipse.microprofile.config.inject.ConfigProperty(
                    name = "casehub.cognition.dissonance.enabled", defaultValue = "true") boolean enabled) {
        var d = DissonanceDetectionConfig.defaults();
        return new DissonanceDetectionConfig(enabled, d.decayRate(), d.resolutionThreshold(), d.renderingThreshold(),
                                             d.maxRendered(), d.arousalWeight(), d.arousalCap(), d.pleasureWeight(),
                                             d.pleasureCap(), d.dominanceWeight(), d.dominanceCap(),
                                             d.copingTriggerThreshold());
    }


    @Produces @DefaultBean @Singleton
    DriveConfig driveConfig() {
        return DriveConfig.defaults();
    }

    @Produces @DefaultBean @Singleton
    MoodConfig moodConfig() {
        return MoodConfig.defaults();
    }

    @Produces
    @DefaultBean
    @Singleton
    DispositionEvolutionConfig dispositionEvolutionConfig() {
        return DispositionEvolutionConfig.defaults();
    }

    @Produces
    @DefaultBean
    @Singleton
    IsolatedTransactions isolatedTransactions() {
        return new DirectIsolatedTransactions();
    }

    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognition.personality.DispositionSignalWriter dispositionSignalWriter(
            io.casehub.eidos.api.DispositionSignalStore signalStore,
            IsolatedTransactions tx) {
        return new io.casehub.neocortex.cognition.personality.DispositionSignalWriter(signalStore, tx);
    }

    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognition.situational.PersonalityStateService personalityStateService(
            io.casehub.neocortex.mindmap.MindMapStore mindMapStore,
            @org.eclipse.microprofile.config.inject.ConfigProperty(
                    name = "casehub.cognition.pid5-facets",
                    defaultValue = "Anxiousness,Emotional Lability,Withdrawal,Impulsivity,Risk Taking,Suspiciousness,Intimacy Avoidance,Callousness,Manipulativeness,Grandiosity,Deceitfulness,Attention Seeking,Hostility")
            String pid5Facets) {
        var facets = java.util.Arrays.stream(pid5Facets.split(","))
                                     .map(String::trim)
                                     .filter(s -> !s.isEmpty())
                                     .collect(java.util.stream.Collectors.toUnmodifiableSet());
        return new io.casehub.neocortex.cognition.situational.PersonalityStateService(mindMapStore, facets);
    }


    @Produces @DefaultBean @Singleton
    InnerLifeConfig innerLifeConfig() {
        return InnerLifeConfig.defaults();
    }

    @Produces @DefaultBean @Singleton
    MentalModelConfig mentalModelConfig() {
        return MentalModelConfig.defaults();
    }

    @Produces @DefaultBean @Singleton
    UserModelConfig userModelConfig() {
        return UserModelConfig.defaults();
    }

    @Produces @DefaultBean @Singleton
    StrategyLearningConfig strategyLearningConfig() {
        return StrategyLearningConfig.defaults();
    }

    @Produces @DefaultBean @Singleton
    NarrativeConfig narrativeConfig() {
        return NarrativeConfig.defaults();
    }

    @Produces @DefaultBean @Singleton
    GoalProposalConfig goalProposalConfig() {
        return GoalProposalConfig.defaults();
    }

    @Produces @DefaultBean @Singleton
    GoalEscalationConfig goalEscalationConfig() {
        return GoalEscalationConfig.defaults();
    }

    @Produces @DefaultBean @Singleton
    NormDetectionConfig normDetectionConfig() {
        return NormDetectionConfig.defaults();
    }

    @Produces @DefaultBean @Singleton
    MoodCongruenceConfig moodCongruenceConfig() {
        return MoodCongruenceConfig.defaults();
    }

    @Produces @DefaultBean @Singleton
    CognitiveGoalConfig cognitiveGoalConfig() {
        return CognitiveGoalConfig.defaults();
    }

    @Produces @DefaultBean @Singleton
    SubjectResolver subjectResolver() {
        return (agentId, tenantId) -> Set.of();
    }

    @Produces @DefaultBean @Singleton
    InteractionMapper interactionMapper() {
        return (agentId, targetId, interactionType) ->
                CognitiveImpact.fromText(interactionType);
    }

    @Produces @DefaultBean @Singleton
    NormFilter normFilter() {
        return (norms, agentId, tenantId) -> norms;
    }

    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognition.appraisal.SalienceStrategy salienceStrategy(
            Instance<io.casehub.neocortex.mindmap.MindMapStore> mindMapStore) {
        io.casehub.neocortex.cognition.appraisal.SalienceStrategy base;
        if (mindMapStore.isResolvable()) {
            base = new io.casehub.neocortex.cognition.salience.ConcernBasedSalienceStrategy();
        } else {
            base = new io.casehub.neocortex.cognition.appraisal.NoOpSalienceStrategy();
        }
        return new io.casehub.neocortex.cognition.salience.EntityAwareSalienceStrategy(base);
    }

    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognition.appraisal.AppraisalStrategy appraisalStrategy(java.time.Clock clock) {
        if (sessionPipelineInstance == null || !sessionPipelineInstance.isResolvable()) {
            throw new IllegalStateException(
                    "SessionPipeline is required for cognitive appraisal — " +
                    "you cannot run a cognitive neocortex without an LLM");
        }
        // Declared relationship-aware: the appraisal carries relationship history, so wariness does not discount
        // a good exchange's trust gain a second time (rationale §10.4). Switched after the follow-up wording run
        // (one small model): with the measured wording a repair act from a partner who betrayed the character was
        // appraised at conduciveness 0.34 against 0.62 with no relationship block (n = 5 each), and over 3
        // repairs × 5 runs the trust gain per exchange was 0.0278, below formation (0.029) and above 0.75 × the
        // scripted wariness path (0.0226), the criterion stated before the runs. The margin to formation is
        // narrow (about one standard error). `new LlmAppraisalStrategy(pipeline, false)` restores wariness.
        var strategy = new io.casehub.neocortex.cognition.appraisal.LlmAppraisalStrategy(sessionPipelineInstance.get(), true);
        strategy.setClock(clock);
        return strategy;
    }

    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognition.goal.DeductiveGoalFormationStrategy deductiveGoalFormationStrategy() {
        if (sessionPipelineInstance != null && sessionPipelineInstance.isResolvable()) {
            return new io.casehub.neocortex.cognition.goal.LlmDeductiveGoalFormationStrategy(sessionPipelineInstance.get());
        }
        return new io.casehub.neocortex.cognition.goal.NoOpDeductiveGoalFormationStrategy();
    }

    @jakarta.enterprise.inject.Produces
    @io.quarkus.arc.DefaultBean
    @jakarta.inject.Singleton
    io.casehub.neocortex.cognition.subthought.SubThoughtTickParticipant subThoughtTickParticipant(
            io.casehub.neocortex.cognition.subthought.RuleBasedSubThoughtExtractor extractor,
            jakarta.enterprise.inject.Instance<io.casehub.neocortex.cognition.mentalmodel.MentalModelOrchestrator> mentalModel,
            jakarta.enterprise.inject.Instance<io.casehub.neocortex.cognition.core.SubjectResolver> resolver,
            java.time.Clock clock) {
        var participant = new io.casehub.neocortex.cognition.subthought.SubThoughtTickParticipant(
                extractor,
                mentalModel.isResolvable() ? mentalModel.get() : null,
                resolver.isResolvable() ? resolver.get() : null
        );
        participant.setClock(clock);
        return participant;
    }

    @jakarta.enterprise.inject.Produces
    @io.quarkus.arc.DefaultBean
    @jakarta.inject.Singleton
    io.casehub.neocortex.cognition.goal.CrossAxisGoalEnricher crossAxisGoalEnricher() {
        return (agentId, heuristicProposal, narrative, sourceTheme) -> heuristicProposal;
    }

    @jakarta.enterprise.inject.Produces
    @io.quarkus.arc.DefaultBean
    @jakarta.inject.Singleton
    io.casehub.neocortex.cognition.innerlife.CivilityConstraint civilityConstraint() {
        return context -> new io.casehub.neocortex.cognition.innerlife.CivilityCheck.Permitted();
    }

    @jakarta.enterprise.inject.Produces
    @io.quarkus.arc.DefaultBean
    @jakarta.inject.Singleton
    io.casehub.neocortex.cognition.goal.GoalEscalationPolicy goalEscalationPolicy() {
        return (proposal, context) -> new io.casehub.neocortex.cognition.goal.EscalationResult(
                proposal.suggestedPriority(), "", "no-escalation");
    }

    @jakarta.enterprise.inject.Produces
    @io.quarkus.arc.DefaultBean
    @jakarta.inject.Singleton
    io.casehub.neocortex.cognition.emergence.SocialNormDetector socialNormDetector(
            Instance<io.casehub.neocortex.memory.cbr.CbrRecordStore> cbrStore,
            io.casehub.neocortex.cognition.emergence.NormDetectionConfig config) {
        if (!cbrStore.isResolvable()) return null;
        return new io.casehub.neocortex.cognition.emergence.SocialNormDetector(
                cbrStore.get(), config);
    }

    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognitive.index.RetrievalModulationConfig retrievalModulationConfig(
            RetrievalModulationProperties props) {
        return new io.casehub.neocortex.cognitive.index.RetrievalModulationConfig(
                props.recencyEnabled(), props.recencyHalfLifeDays(),
                props.confidenceEnabled(), props.moodCongruenceEnabled(),
                props.moodCongruenceWeight(), props.goalRelevanceEnabled(),
                props.domainEnabled(), props.entityOverlapEnabled());
    }

    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognitive.index.CognitiveMemoryRetriever cognitiveMemoryRetriever(
            Instance<io.casehub.neocortex.memory.CaseMemoryStore> memoryStore,
            io.casehub.neocortex.cognitive.index.RetrievalModulationConfig config,
            Instance<io.casehub.neocortex.mindmap.MindMapStore> mindMapStore,
            Instance<io.casehub.neocortex.cognition.journal.CognitiveJournal> cognitiveJournal,
            java.time.Clock clock) {
        if (!memoryStore.isResolvable()) {return null;}
        var staticFactors = new java.util.ArrayList<io.casehub.neocortex.cognitive.ModulationFactor<io.casehub.neocortex.memory.Memory>>();
        if (config.recencyEnabled()) {
            staticFactors.add(io.casehub.neocortex.cognitive.index.ModulationFactors.recencyDecay(
                    java.time.Duration.ofDays(config.recencyHalfLifeDays()), clock));
        }
        if (config.confidenceEnabled()) {
            staticFactors.add(io.casehub.neocortex.cognitive.index.ModulationFactors.confidenceWeight());
        }
        var contextualFactories = new java.util.ArrayList<io.casehub.neocortex.cognitive.index.ContextualModulationFactory<io.casehub.neocortex.memory.Memory>>();
        if (config.moodCongruenceEnabled()) {
            double weight = config.moodCongruenceWeight();
            contextualFactories.add(ctx -> {
                if (ctx.currentMood() == null) return null;
                return io.casehub.neocortex.cognitive.index.ModulationFactors.moodCongruence(ctx.currentMood(), weight);
            });
        }
        if (config.goalRelevanceEnabled() && mindMapStore.isResolvable()) {
            var ms = mindMapStore.get();
            contextualFactories.add(ctx -> new io.casehub.neocortex.cognitive.index.GoalRelevanceModulationFactor(ms, ctx.tenantId()));
        }
        if (config.domainEnabled()) {
            contextualFactories.add(ctx -> {
                if (ctx.personalityWeights() == null) return null;
                return io.casehub.neocortex.cognitive.index.ModulationFactors.domainWeight(ctx.personalityWeights());
            });
        }
        if (config.entityOverlapEnabled()) {
            contextualFactories.add(ctx -> {
                if (ctx.contextEntityNodeIds().isEmpty()) return null;
                return new io.casehub.neocortex.cognitive.index.EntityOverlapModulationFactor(ctx.contextEntityNodeIds());
            });
        }
        var recallObservers = new java.util.ArrayList<io.casehub.neocortex.cognitive.observability.MemoryRecallObserver>();
        if (cognitiveJournal.isResolvable()) {
            recallObservers.add(new io.casehub.neocortex.cognition.core.MemoryRecallJournalBridge(cognitiveJournal.get()));
        }
        return new io.casehub.neocortex.cognitive.index.CognitiveMemoryRetriever(
                memoryStore.get(), staticFactors, contextualFactories, recallObservers);
    }

    // No MentalModelLookup producer here: MentalModelMemory (CognitionOrchestratorDefaults) is the
    // lookup. A second no-op @DefaultBean made every Instance<MentalModelLookup>.get() ambiguous.

    @Produces @DefaultBean @Singleton
    SearchBudgetConfig searchBudgetConfig() {
        return SearchBudgetConfig.defaults();
    }

    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognition.habit.HabitConfig habitConfig(
            @org.eclipse.microprofile.config.inject.ConfigProperty(
                    name = "casehub.cognition.habit.enabled", defaultValue = "false") boolean enabled) {
        // Off unless the host opts in: habit automaticity changes the behavioural prompt for every
        // agent with repeated actions, so it stays a deliberate choice (design choice).
        var d = io.casehub.neocortex.cognition.habit.HabitConfig.defaults();
        return enabled ? new io.casehub.neocortex.cognition.habit.HabitConfig(true, d.habitThreshold(),
                d.arousalOnset(), d.arousalWidth(), d.automaticBand(), d.pullBand(), d.maxOnsetReduction()) : d;
    }

    /**
     * Default CAPS engine: volatile, in-process, captured by CognitiveWorld through its snapshot.
     * Without an engine the CAPS settlement and regulation learning participants are dead. A host
     * with a persistent engine (caps-sqlite) displaces this. An agent's CAPS state is initialised
     * lazily from its disposition on first tick (CognitionCore).
     */
    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.caps.CapsEngine capsEngine() {
        return new io.casehub.neocortex.caps.engine.VolatileCapsEngine();
    }


    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognitive.RecurringThoughtConfig recurringThoughtConfig() {
        return io.casehub.neocortex.cognitive.RecurringThoughtConfig.defaults();
    }


    @Produces
    @DefaultBean
    @Singleton
    RetentionConfig retentionConfig() {
        return RetentionConfig.DEFAULT;
    }


    @Produces
    @DefaultBean
    @Singleton
    ConsolidationSummariser consolidationSummariser() {
        if (sessionPipelineInstance != null && sessionPipelineInstance.isResolvable()) {
            return new io.casehub.neocortex.cognition.memory.LlmConsolidationSummariser(sessionPipelineInstance.get());
        }
        return new io.casehub.neocortex.cognition.memory.NoOpConsolidationSummariser();
    }

    @Produces
    @DefaultBean
    @Singleton
    SemanticIntegrityChecker semanticIntegrityChecker() {
        return new io.casehub.neocortex.cognition.memory.NoOpSemanticIntegrityChecker();
    }

    @Produces
    @DefaultBean
    @Singleton
    ConfidenceScorer confidenceScorer() {
        return new io.casehub.neocortex.cognition.memory.CompositeConfidenceScorer(List.of(
                new io.casehub.neocortex.cognition.memory.WeightedScorer(
                        new io.casehub.neocortex.cognition.memory.ArousalScorer(), 1.0),
                new io.casehub.neocortex.cognition.memory.WeightedScorer(
                        new io.casehub.neocortex.cognition.memory.SurpriseScorer(), 0.5)));
    }

    @Produces
    @DefaultBean
    @Singleton
    IntegrityChecker integrityChecker(
            Instance<CbrRecordStore> cbrStore,
            SemanticIntegrityChecker semanticChecker) {
        if (!cbrStore.isResolvable()) {return (agentId, tenantId, domain) -> List.of();}
        return new io.casehub.neocortex.cognition.memory.DefaultIntegrityChecker(
                cbrStore.get(), semanticChecker, List.of());
    }

    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognition.situational.DynamicsConfig dynamicsConfig() {
        return io.casehub.neocortex.cognition.situational.DynamicsConfig.defaults();
    }

    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognition.situational.PersonalityStateIntegrator personalityStateIntegrator(
            io.casehub.neocortex.cognition.situational.DynamicsConfig dynamicsConfig) {
        return new io.casehub.neocortex.cognition.situational.PersonalityStateIntegrator(dynamicsConfig);
    }

    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognition.situational.SituationalPersonalityConfig situationalPersonalityConfig() {
        return new io.casehub.neocortex.cognition.situational.SituationalPersonalityConfigLoader()
                       .loadFromClasspath("situational-personality.yaml");
    }

    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognition.situational.SituationalDetector situationalDetector(
            io.casehub.neocortex.cognition.situational.SituationalPersonalityConfig config) {
        return new io.casehub.neocortex.cognition.situational.SituationalDetector(config);
    }

    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognition.situational.SituationalSnapshotAccessor situationalSnapshotAccessor() {
        return (agentId, tenantId) -> java.util.Optional.empty();
    }

    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognition.situational.ShadowFrameConfig shadowFrameConfig() {
        return io.casehub.neocortex.cognition.situational.ShadowFrameConfig.defaults();
    }

    /**
     * Temporal focus over the temporal index when one is available; otherwise nothing to rank.
     */
    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognition.temporal.TemporalFocusOrchestrator temporalFocusOrchestrator(
            Instance<io.casehub.neocortex.cognitive.index.TemporalIndex> temporalIndex,
            Instance<io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults> effectiveDefaults,
            java.time.Clock clock) {
        java.util.function.Function<io.casehub.neocortex.cognitive.index.TemporalQuery,
                java.util.List<io.casehub.neocortex.cognitive.index.TemporalEntry>> index =
                query -> temporalIndex.isResolvable() ? temporalIndex.get().query(query) : java.util.List.of();
        return new io.casehub.neocortex.cognition.temporal.DefaultTemporalFocusOrchestrator(
                index,
                effectiveDefaults.isResolvable() ? effectiveDefaults.get() : null,
                clock);
    }

    /**
     * Retrieves the agent's stored reflections when a memory store is available.
     */
    @Produces
    @DefaultBean
    @Singleton
    io.casehub.neocortex.cognition.temporal.ReflectionRetrievalOrchestrator reflectionRetrievalOrchestrator(
            Instance<io.casehub.neocortex.memory.CaseMemoryStore> memoryStore) {
        if (memoryStore.isResolvable()) {
            return new io.casehub.neocortex.cognition.temporal.DefaultReflectionRetrievalOrchestrator(memoryStore.get());
        }
        return new io.casehub.neocortex.cognition.temporal.ReflectionRetrievalOrchestrator() {
            @Override
            public void tick(String agentId, String tenantId) {}

            @Override
            public java.util.List<io.casehub.neocortex.memory.ReflectionEntry> lastReflections() {
                return java.util.List.of();
            }
        };
    }


}
