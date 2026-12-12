package io.casehub.neocortex.cognition;

import io.casehub.neocortex.cognition.drive.AffiliationDrive;
import io.casehub.neocortex.cognition.drive.AutonomyDrive;
import io.casehub.neocortex.cognition.drive.CompetenceDrive;
import io.casehub.neocortex.cognition.drive.CuriosityDrive;
import io.casehub.neocortex.cognition.drive.DriveAxis;
import io.casehub.neocortex.cognition.drive.DriveComposer;
import io.casehub.neocortex.cognition.drive.DriveConfig;
import io.casehub.neocortex.cognition.drive.DriveIntensity;
import io.casehub.neocortex.cognition.drive.DriveOrchestrator;
import io.casehub.neocortex.cognition.drive.DriveSource;
import io.casehub.neocortex.cognition.goal.CrossAxisGoalEnricher;
import io.casehub.neocortex.cognition.goal.DeductiveGoalFormationStrategy;
import io.casehub.neocortex.cognition.goal.DriveGoalFormationStrategy;
import io.casehub.neocortex.cognition.goal.DriveGoalMapper;
import io.casehub.neocortex.cognition.goal.GoalEscalationConfig;
import io.casehub.neocortex.cognition.goal.GoalEscalationPolicy;
import io.casehub.neocortex.cognition.goal.GoalProposalConfig;
import io.casehub.neocortex.cognition.goal.GoalProposalOrchestrator;
import io.casehub.eidos.api.GoalSignalStore;
import io.casehub.neocortex.cognition.innerlife.CivilityConstraint;
import io.casehub.neocortex.cognition.innerlife.InnerLifeConfig;
import io.casehub.neocortex.cognition.innerlife.InnerLifeOrchestrator;
import io.casehub.neocortex.cognition.mentalmodel.MentalModelConfig;
import io.casehub.neocortex.cognition.mentalmodel.MentalModelMemory;
import io.casehub.neocortex.cognition.mentalmodel.MentalModelOrchestrator;
import io.casehub.neocortex.cognition.mood.MoodOrchestrator;
import io.casehub.neocortex.cognition.narrative.NarrativeConfig;
import io.casehub.neocortex.cognition.narrative.NarrativeMemory;
import io.casehub.neocortex.cognition.narrative.NarrativeOrchestrator;
import io.casehub.neocortex.cognition.strategy.StrategyLearningConfig;
import io.casehub.neocortex.cognition.strategy.StrategyLearningOrchestrator;
import io.casehub.neocortex.cognition.strategy.StrategyMemory;
import io.casehub.neocortex.cognition.usermodel.UserModelConfig;
import io.casehub.neocortex.cognition.usermodel.UserModelOrchestrator;
import io.casehub.neocortex.cognition.usermodel.UserProfileMemory;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.cognitive.index.CognitiveMemoryRetriever;
import io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.cbr.CbrRecordStore;
import io.casehub.neocortex.memory.reflection.ReflectionOrchestrator;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.intelligence.CuriosityChannelComputer;
import io.casehub.neocortex.mindmap.intelligence.InformationGapDetector;
import io.casehub.platform.agent.session.SessionPipeline;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import java.time.Clock;
import java.util.List;
import java.util.Optional;

/**
 * Default composition of the cognitive orchestrators.
 *
 * <p>The configuration records and strategies have default beans in {@link CognitionDefaultBeans},
 * but the orchestrators that use them did not, so {@code CognitionCoreFactory} could only build
 * a complete pipeline when a host application produced every orchestrator itself. These
 * defaults make the module whole on its own: with a CBR store, a memory store and a MindMap
 * store on the classpath the factory builds mood, drives (all four sources), user model, mental
 * model, strategy learning, narrative, goals and inner life with no host wiring.
 *
 * <p>Every producer is a {@code @DefaultBean}; a host that produces its own takes precedence.
 * Each orchestrator is given every optional collaborator that exists (session pipeline, memory
 * retriever, effective defaults), so the personality-derived parameters reach it.
 */
@ApplicationScoped
public class CognitionOrchestratorDefaults {

    /**
     * Deprivation bias used when an agent has no derived value. 0.5 is the midpoint between
     * interest-type and deprivation-type curiosity (Litman 2005).
     */
    static final double DEFAULT_DEPRIVATION_BIAS = 0.5;

    @Inject Instance<SessionPipeline> sessionPipeline;
    @Inject Instance<CognitiveMemoryRetriever> memoryRetriever;
    @Inject Instance<EffectiveCognitiveDefaults> effectiveDefaults;
    @Inject Instance<CognitiveDefaultsRegistry> defaultsRegistry;
    @Inject Instance<MindMapStore> mindMapStore;
    @Inject Instance<CaseMemoryStore> memoryStore;
    @Inject Instance<NarrativeOrchestrator> narrativeOrchestrator;
    @Inject Instance<CuriosityDrive> curiosityDrive;
    @Inject Instance<CivilityConstraint> civilityConstraints;
    @Inject Instance<DriveGoalMapper> driveGoalMappers;
    @Inject Instance<DriveGoalFormationStrategy> formationStrategy;
    @Inject Instance<DeductiveGoalFormationStrategy> deductiveStrategy;
    @Inject Instance<GoalSignalStore> goalSignalStore;
    @Inject Instance<GoalEscalationPolicy> escalationPolicy;
    @Inject Instance<CrossAxisGoalEnricher> crossAxisEnricher;

    // ── Cognitive memories over the CBR store ──

    @Produces @DefaultBean @Singleton
    NarrativeMemory narrativeMemory(CbrRecordStore cbrStore, NarrativeConfig config) {
        return new NarrativeMemory(cbrStore, config);
    }

    @Produces @DefaultBean @Singleton
    UserProfileMemory userProfileMemory(CbrRecordStore cbrStore, UserModelConfig config, Clock clock) {
        var memory = new UserProfileMemory(cbrStore, config);
        memory.setClock(clock);
        return memory;
    }

    @Produces @DefaultBean @Singleton
    MentalModelMemory mentalModelMemory(CbrRecordStore cbrStore, MentalModelConfig config, Clock clock) {
        var memory = new MentalModelMemory(cbrStore, config);
        memory.setClock(clock);
        return memory;
    }

    @Produces @DefaultBean @Singleton
    StrategyMemory strategyMemory(CbrRecordStore cbrStore, StrategyLearningConfig config, Clock clock) {
        var memory = new StrategyMemory(cbrStore, config);
        memory.setClock(clock);
        return memory;
    }

    // ── Orchestrators ──

    @Produces @DefaultBean @Singleton
    NarrativeOrchestrator narrativeOrchestrator(NarrativeMemory memory, Clock clock) {
        return new NarrativeOrchestrator(memory, clock);
    }

    @Produces @DefaultBean @Singleton
    MentalModelOrchestrator mentalModelOrchestrator(MentalModelMemory memory, MentalModelConfig config, Clock clock) {
        return new MentalModelOrchestrator(memory, config, clock, orNull(sessionPipeline), orNull(memoryRetriever));
    }

    @Produces @DefaultBean @Singleton
    UserModelOrchestrator userModelOrchestrator(UserProfileMemory memory, UserModelConfig config, Clock clock) {
        return new UserModelOrchestrator(memory, config, orNull(sessionPipeline), orNull(memoryRetriever), clock);
    }

    @Produces @DefaultBean @Singleton
    StrategyLearningOrchestrator strategyLearningOrchestrator(StrategyMemory memory,
                                                              ReflectionOrchestrator reflectionOrchestrator,
                                                              StrategyLearningConfig config, Clock clock) {
        return new StrategyLearningOrchestrator(memory, reflectionOrchestrator, config, clock,
                                                orNull(sessionPipeline), orNull(memoryRetriever),
                                                orNull(effectiveDefaults));
    }

    // ── Drives ──

    @Produces @DefaultBean @Singleton
    DriveComposer driveComposer() {
        return new DriveComposer();
    }

    @Produces @DefaultBean @Singleton
    CuriosityChannelComputer curiosityChannelComputer() {
        return new CuriosityChannelComputer();
    }

    /**
     * The curiosity drive as a bean, so the one instance that the drive orchestrator evaluates
     * is also the one the curiosity prompt section and the search budget read from. Without a
     * shared instance those two read gaps and channels that are never computed.
     *
     * <p>Curiosity is about gaps in what the agent knows, so it needs a MindMap store. With no
     * store there is nothing to be curious about and the bean is not produced.
     */
    @Produces @DefaultBean @Singleton
    CuriosityDrive curiosityDrive(MindMapStore store, CuriosityChannelComputer channelComputer) {
        return new CuriosityDrive(new InformationGapDetector(store), channelComputer, DEFAULT_DEPRIVATION_BIAS);
    }

    @Produces @DefaultBean @Singleton
    DriveOrchestrator driveOrchestrator(StrategyLearningOrchestrator strategy,
                                        UserModelOrchestrator userModel,
                                        MentalModelOrchestrator mentalModel,
                                        MoodOrchestrator mood,
                                        DriveComposer composer, DriveConfig config, Clock clock) {
        DriveSource curiosity = mindMapStore.isResolvable() && curiosityDrive.isResolvable()
                                ? curiosityDrive.get()
                                : (agentId, tenantId) -> new DriveIntensity(DriveAxis.CURIOSITY, 0.0, "no mind map");
        return new DriveOrchestrator(
                curiosity,
                new CompetenceDrive(strategy),
                new AffiliationDrive(userModel, config.affiliationDecayThreshold(), config.affiliationStaleDuration(), clock),
                new AutonomyDrive(mentalModel, config.autonomyConfidenceFloor()),
                mood, composer, config, clock, orNull(narrativeOrchestrator));
    }

    // ── Goals and inner life ──

    @Produces @DefaultBean @Singleton
    GoalProposalOrchestrator goalProposalOrchestrator(DriveOrchestrator drives, MoodOrchestrator mood,
                                                      GoalProposalConfig config,
                                                      GoalEscalationConfig escalationConfig, Clock clock) {
        return new GoalProposalOrchestrator(
                drives,
                driveGoalMappers.stream().toList(),
                orNull(formationStrategy),
                orNull(deductiveStrategy),
                goalSignalStore.isResolvable() ? Optional.of(goalSignalStore.get()) : Optional.empty(),
                orNull(narrativeOrchestrator),
                orNull(escalationPolicy),
                orNull(crossAxisEnricher),
                config, escalationConfig, clock,
                orNull(defaultsRegistry), mood, orNull(memoryStore));
    }

    @Produces @DefaultBean @Singleton
    InnerLifeOrchestrator innerLifeOrchestrator(ReflectionOrchestrator reflectionOrchestrator,
                                                InnerLifeConfig config, DriveOrchestrator drives, Clock clock) {
        List<CivilityConstraint> constraints = civilityConstraints.stream().toList();
        return new InnerLifeOrchestrator(reflectionOrchestrator, constraints, config, drives, orNull(sessionPipeline),
                                         clock);
    }

    /**
     * Goal-progress appraisal over the agent's goal subgraph. The appraisal context carries the
     * agent's resting mood baseline (personality-derived, not the current mood), so no mood value
     * feeds back into the goal emotions it later pushes into mood through
     * {@link io.casehub.neocortex.cognition.mood.GoalEmotionMoodBridge}.
     */
    @Produces @DefaultBean @Singleton
    io.casehub.neocortex.cognition.goal.CognitiveGoalOrchestrator cognitiveGoalOrchestrator(
            MindMapStore mindMapStore, io.casehub.neocortex.mindmap.GoalAppraisal appraisal,
            CaseMemoryStore memoryStore, io.casehub.neocortex.cognition.goal.CognitiveGoalConfig config,
            Clock clock) {
        return new io.casehub.neocortex.cognition.goal.CognitiveGoalOrchestrator(
                mindMapStore, appraisal, memoryStore, config, this::restingMood, clock);
    }

    /**
     * Dependent so it can be absent: a host's goal-orchestrator producer may itself return null
     * (when its stores are missing), and a bridge over nothing must not be built.
     */
    @Produces @DefaultBean
    io.casehub.neocortex.cognition.mood.GoalEmotionMoodBridge goalEmotionMoodBridge(
            Instance<io.casehub.neocortex.cognition.goal.CognitiveGoalOrchestrator> goals, MoodOrchestrator mood) {
        var orchestrator = goals.isResolvable() ? goals.get() : null;
        return orchestrator == null ? null : new io.casehub.neocortex.cognition.mood.GoalEmotionMoodBridge(orchestrator, mood);
    }

    private io.casehub.neocortex.cognitive.PadProjection restingMood(String agentId, String tenantId) {
        if (effectiveDefaults.isResolvable()) {
            var b = effectiveDefaults.get().forAgentOrDefaults(tenantId, agentId).moodBaseline();
            if (b != null) {
                return new io.casehub.neocortex.cognitive.PadProjection(b.pleasure(), b.arousal(), b.dominance());
            }
        }
        return new io.casehub.neocortex.cognitive.PadProjection(0, 0, 0);
    }

    private static <T> T orNull(Instance<T> instance) {
        return instance.isResolvable() ? instance.get() : null;
    }
}
