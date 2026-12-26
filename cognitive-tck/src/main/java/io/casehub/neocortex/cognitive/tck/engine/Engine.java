package io.casehub.neocortex.cognitive.tck.engine;

import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.AgentDisposition;
import io.casehub.eidos.api.AmpdFacet;
import io.casehub.neocortex.caps.engine.RuleBasedSituationClassifier;
import io.casehub.neocortex.caps.engine.VolatileCapsEngine;
import io.casehub.neocortex.cognition.appraisal.LlmAppraisalStrategy;
import io.casehub.neocortex.cognition.core.CacheEvictionScheduler;
import io.casehub.neocortex.cognition.core.CognitionConfig;
import io.casehub.neocortex.cognition.core.CognitionCore;
import io.casehub.neocortex.cognition.core.CognitiveAttentionMediator;
import io.casehub.neocortex.cognition.core.CognitivePipelineBuilder;
import io.casehub.neocortex.cognition.core.ConsolidationMediator;
import io.casehub.neocortex.cognition.core.DefaultCognitiveResourcePool;
import io.casehub.neocortex.cognition.dissonance.DissonanceDetectionConfig;
import io.casehub.neocortex.cognition.dissonance.DissonanceDetectionPhase;
import io.casehub.neocortex.cognition.drive.AffiliationDrive;
import io.casehub.neocortex.cognition.drive.AutonomyDrive;
import io.casehub.neocortex.cognition.drive.CompetenceDrive;
import io.casehub.neocortex.cognition.drive.CuriosityDrive;
import io.casehub.neocortex.cognition.drive.DriveComposer;
import io.casehub.neocortex.cognition.drive.DriveConfig;
import io.casehub.neocortex.cognition.drive.DriveOrchestrator;
import io.casehub.neocortex.cognition.goal.CognitiveGoalConfig;
import io.casehub.neocortex.cognition.goal.CognitiveGoalOrchestrator;
import io.casehub.neocortex.cognition.goal.GoalEscalationConfig;
import io.casehub.neocortex.cognition.goal.GoalProposalConfig;
import io.casehub.neocortex.cognition.goal.GoalProposalOrchestrator;
import io.casehub.neocortex.cognition.goal.LlmDeductiveGoalFormationStrategy;
import io.casehub.neocortex.cognition.habit.HabitConfig;
import io.casehub.neocortex.cognition.innerlife.InnerLifeConfig;
import io.casehub.neocortex.cognition.innerlife.InnerLifeOrchestrator;
import io.casehub.neocortex.cognition.interaction.InteractionDynamics;
import io.casehub.neocortex.cognition.interaction.InteractionDynamicsConfig;
import io.casehub.neocortex.cognition.journal.CognitiveTrace;
import io.casehub.neocortex.cognition.memory.AdaptiveRetentionConfig;
import io.casehub.neocortex.cognition.memory.ExperienceRetention;
import io.casehub.neocortex.cognition.mentalmodel.MentalModelConfig;
import io.casehub.neocortex.cognition.mentalmodel.MentalModelMemory;
import io.casehub.neocortex.cognition.mentalmodel.MentalModelOrchestrator;
import io.casehub.neocortex.cognition.mood.GoalEmotionMoodBridge;
import io.casehub.neocortex.cognition.mood.MoodConfig;
import io.casehub.neocortex.cognition.mood.MoodOrchestrator;
import io.casehub.neocortex.cognition.narrative.NarrativeConfig;
import io.casehub.neocortex.cognition.narrative.NarrativeMemory;
import io.casehub.neocortex.cognition.narrative.NarrativeOrchestrator;
import io.casehub.neocortex.cognition.prompt.CognitionPromptRenderer;
import io.casehub.neocortex.cognition.prompt.CognitionRenderContext;
import io.casehub.neocortex.cognition.regulation.RegulationContext;
import io.casehub.neocortex.cognition.salience.ConcernBasedSalienceStrategy;
import io.casehub.neocortex.cognition.salience.EntityAwareSalienceStrategy;
import io.casehub.neocortex.cognition.situational.DynamicsConfig;
import io.casehub.neocortex.cognition.situational.PersonalityStateIntegrator;
import io.casehub.neocortex.cognition.situational.PersonalityStateService;
import io.casehub.neocortex.cognition.situational.SituationalDetector;
import io.casehub.neocortex.cognition.situational.SituationalPersonalityConfigLoader;
import io.casehub.neocortex.cognition.strategy.StrategyLearningConfig;
import io.casehub.neocortex.cognition.strategy.StrategyLearningOrchestrator;
import io.casehub.neocortex.cognition.strategy.StrategyMemory;
import io.casehub.neocortex.cognition.subthought.RuleBasedSubThoughtExtractor;
import io.casehub.neocortex.cognition.subthought.SubThoughtTickParticipant;
import io.casehub.neocortex.cognition.temporal.DefaultReflectionRetrievalOrchestrator;
import io.casehub.neocortex.cognition.temporal.DefaultTemporalFocusOrchestrator;
import io.casehub.neocortex.cognition.usermodel.UserModelConfig;
import io.casehub.neocortex.cognition.usermodel.UserModelOrchestrator;
import io.casehub.neocortex.cognition.usermodel.UserProfileMemory;
import io.casehub.neocortex.cognitive.PadProjection;
import io.casehub.neocortex.cognitive.eidos.EidosCognitiveProfileBridge;
import io.casehub.neocortex.cognitive.index.CognitiveDefaults;
import io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults;
import io.casehub.neocortex.cognitive.index.PersonalityFacet;
import io.casehub.neocortex.cognitive.index.prospect.AnticipationConfig;
import io.casehub.neocortex.cognitive.index.prospect.StandingProspects;
import io.casehub.neocortex.cognitive.world.IdSource;
import io.casehub.neocortex.cognitive.world.SimulatedClock;
import io.casehub.neocortex.knowledge.ExpandedTerm;
import io.casehub.neocortex.memory.MemoryInput;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.memory.cbr.inmem.InMemoryCbrRecordStore;
import io.casehub.neocortex.memory.experience.ExperienceEvents;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.memory.mood.MoodEvents;
import io.casehub.neocortex.memory.reflection.ReflectionOrchestrator;
import io.casehub.neocortex.memory.seeding.synthetic.CognitiveGraphColdStartSeeder;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.neocortex.mindmap.intelligence.CuriosityChannelComputer;
import io.casehub.neocortex.mindmap.intelligence.HeuristicGoalAppraisal;
import io.casehub.neocortex.mindmap.intelligence.InformationGapDetector;
import io.casehub.neocortex.social.inference.InMemorySocialInference;
import io.casehub.platform.api.identity.CurrentPrincipal;

import java.lang.reflect.Modifier;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The cognitive engine for one character of the kit: the whole pipeline ({@link CognitionConfig#all()}) assembled
 * through the engine's public builder, {@link CognitivePipelineBuilder}, over in-memory stores on a simulated
 * clock with counted ids, so the same script gives the same prompt on every run. The model seams are
 * {@link ScriptedSeams}; no model is called.
 *
 * <p>The assembly is the one the engine's own factory ({@code CognitionCoreFactory}) makes from its default beans
 * when a host supplies stores, a clock, a session pipeline, an id source, the character's profile and the shipped
 * cold-start seeder, and nothing else: no host goal mapper, no memory retriever, no situational or social beans of
 * its own. Each collaborator below is constructed as the default producers construct it
 * ({@code CognitionDefaultBeans}, {@code CognitionOrchestratorDefaults}, read 2026-12-20). When those change, this
 * has to follow; {@code CognitiveTckBridgeTest} in {@code cognition-longitudinal} fails when the prompt built here
 * stops being the one that module's factory-path harness builds for the same script.
 *
 * <p>The methods are what a host does, and nothing else is done to the engine: {@link #tick}, {@link #exchange},
 * {@link #tickBeside}, {@link #comesOn}, {@link #prompt}. No script of the kit puts anything into the stores by hand;
 * {@code EngineHoldsTest} does, to show what the engine does with a thing no script reaches yet.
 */
public final class Engine {

    /** The tenant, and the start of the clock. Those of the host the first emergent runs were made on. */
    public static final String TENANT = "flow";
    public static final Instant START = Instant.parse("2026-03-02T09:00:00Z");

    private final String agent;
    private final AgentDescriptor descriptor;
    private final SimulatedClock clock = new SimulatedClock(START);
    private final InMemoryMindMapStore mindMap = new InMemoryMindMapStore();
    private final InMemoryMemoryStore memory;
    private final ScriptedSeams seams = new ScriptedSeams();
    private final CognitionCore core;

    /**
     * @param agent       the character's id
     * @param disposition the character's make-up as the engine is given it
     */
    public Engine(String agent, AgentDisposition disposition) {
        this.agent = agent;
        this.descriptor = AgentDescriptor.builder().agentId(agent).name(agent).description("flow subject").version("1.0")
                                         .slot("flow").tenancyId(TENANT).disposition(disposition).build();
        mindMap.setClock(clock);
        mindMap.setIdSource(IdSource.sequence("node"));
        memory = new InMemoryMemoryStore(principal(), clock);
        memory.setIdSource(IdSource.sequence("mem"));
        var cbr = new InMemoryCbrRecordStore(clock, IdSource.sequence("case"));
        var pipeline = seams.pipeline();
        var journal = new CognitiveTrace();
        var defaults = EffectiveCognitiveDefaults.forTesting(clock, new CognitiveDefaults(
                agent, TENANT, null, EidosCognitiveProfileBridge.toDescriptorView(descriptor), null, null, null, null, null));

        // Configuration and strategies, as CognitionDefaultBeans produces them.
        var moodConfig = MoodConfig.defaults();
        var driveConfig = DriveConfig.defaults();
        var userModelConfig = UserModelConfig.defaults();
        var mentalModelConfig = MentalModelConfig.defaults();
        var strategyConfig = StrategyLearningConfig.defaults();
        var cognitiveGoalConfig = CognitiveGoalConfig.defaults();
        var resourcePool = new DefaultCognitiveResourcePool(defaults, clock);
        var salience = new EntityAwareSalienceStrategy(new ConcernBasedSalienceStrategy());
        var appraisal = new LlmAppraisalStrategy(pipeline, true);
        appraisal.setClock(clock);
        var dissonanceDefaults = DissonanceDetectionConfig.defaults();
        var dissonanceConfig = new DissonanceDetectionConfig(true, dissonanceDefaults.decayRate(), dissonanceDefaults.resolutionThreshold(),
                                                             dissonanceDefaults.renderingThreshold(), dissonanceDefaults.maxRendered(),
                                                             dissonanceDefaults.arousalWeight(), dissonanceDefaults.arousalCap(),
                                                             dissonanceDefaults.pleasureWeight(), dissonanceDefaults.pleasureCap(),
                                                             dissonanceDefaults.dominanceWeight(), dissonanceDefaults.dominanceCap(),
                                                             dissonanceDefaults.copingTriggerThreshold());
        var situationalConfig = new SituationalPersonalityConfigLoader().loadFromClasspath("situational-personality.yaml");
        var facets = Arrays.stream(("Anxiousness,Emotional Lability,Withdrawal,Impulsivity,Risk Taking,Suspiciousness,Intimacy Avoidance,"
                                    + "Callousness,Manipulativeness,Grandiosity,Deceitfulness,Attention Seeking,Hostility").split(","))
                           .collect(Collectors.toUnmodifiableSet());
        var subThoughts = new SubThoughtTickParticipant(new RuleBasedSubThoughtExtractor(), null, null);
        subThoughts.setClock(clock);
        ReflectionOrchestrator noReflections = (agentId, tenantId, since, max) -> List.of();

        // Orchestrators, as CognitionOrchestratorDefaults composes them.
        var mood = new MoodOrchestrator(moodConfig, clock);
        var narrative = new NarrativeOrchestrator(new NarrativeMemory(cbr, NarrativeConfig.defaults()), clock);
        var userMemory = new UserProfileMemory(cbr, userModelConfig);
        userMemory.setClock(clock);
        var userModel = new UserModelOrchestrator(userMemory, userModelConfig, pipeline, null, clock);
        var mentalMemory = new MentalModelMemory(cbr, mentalModelConfig);
        mentalMemory.setClock(clock);
        var mentalModel = new MentalModelOrchestrator(mentalMemory, mentalModelConfig, clock, pipeline, null);
        var strategyMemory = new StrategyMemory(cbr, strategyConfig);
        strategyMemory.setClock(clock);
        var strategy = new StrategyLearningOrchestrator(strategyMemory, noReflections, strategyConfig, clock, pipeline, null, defaults);
        var channels = new CuriosityChannelComputer();
        // 0.5: the deprivation bias of an agent with no derived value (CognitionOrchestratorDefaults).
        var curiosity = new CuriosityDrive(new InformationGapDetector(mindMap), channels, 0.5);
        var drives = new DriveOrchestrator(
                curiosity, new CompetenceDrive(strategy),
                new AffiliationDrive(userModel, driveConfig.affiliationDecayThreshold(), driveConfig.affiliationStaleDuration(), clock),
                new AutonomyDrive(mentalModel, driveConfig.autonomyConfidenceFloor()),
                mood, new DriveComposer(), driveConfig, clock, narrative);
        var goals = new GoalProposalOrchestrator(
                drives, List.of(), null, new LlmDeductiveGoalFormationStrategy(pipeline), Optional.empty(), narrative, null, null,
                GoalProposalConfig.defaults(), GoalEscalationConfig.defaults(), clock, null, mood, memory, mindMap);
        var innerLife = new InnerLifeOrchestrator(noReflections, List.of(), InnerLifeConfig.defaults(), drives, pipeline, clock);
        var cognitiveGoals = new CognitiveGoalOrchestrator(mindMap, new HeuristicGoalAppraisal(clock), memory, cognitiveGoalConfig, (agentId, tenantId) -> {
            var b = defaults.forAgentOrDefaults(tenantId, agentId).moodBaseline();
            return b != null ? new PadProjection(b.pleasure(), b.arousal(), b.dominance()) : new PadProjection(0, 0, 0);
        }, clock);
        var caps = new VolatileCapsEngine();
        var consolidation = new ConsolidationMediator();
        consolidation.setClock(clock);
        var dissonance = new DissonanceDetectionPhase(mindMap, dissonanceConfig);
        dissonance.setClock(clock);

        // The builder calls CognitionCoreFactory.create makes, in its order.
        var builder = CognitivePipelineBuilder.create(mood, drives)
                .characterSource(io.casehub.neocortex.cognition.character.CharacterConfig.source())
                .emergentLint(io.casehub.neocortex.cognition.character.CharacterConfig.lintPolicy())
                .clock(clock)
                .retentionConfig(new AdaptiveRetentionConfig())
                .userModel(userModel)
                .mentalModel(mentalModel)
                .strategy(strategy)
                .narrative(narrative)
                .goals(goals)
                .memoryHygiene(null)
                .experienceHygiene(memory, ExperienceRetention.defaults().withReaders(List.of()))
                .innerLife(innerLife)
                .config(CognitionConfig.all())
                .mindMapStore(mindMap)
                .needTierMappingProvider(null)
                .attentionMediator(new CognitiveAttentionMediator())
                .engagementPersister(null)
                .temporalFocus(new DefaultTemporalFocusOrchestrator(query -> List.of(), defaults, clock))
                .reflectionOrchestrator(new DefaultReflectionRetrievalOrchestrator(memory))
                .consolidationMediator(consolidation)
                .sessionPipeline(pipeline)
                .idSource(IdSource.sequence("core"))
                .effectiveDefaults(defaults)
                .appraisal(appraisal, salience)
                .gutFeeling(memory)
                .subThoughts(subThoughts)
                // The drive-goal bridge, which the factory wires when the host has a term normaliser; terms pass through.
                .driveGoalBridge(mindMap, (term, domain) -> ExpandedTerm.passthrough(term))
                .situationClassifier(new RuleBasedSituationClassifier(caps.topology()))
                .cognitiveGoalOrchestrator(cognitiveGoals)
                .cognitiveGoalConfig(cognitiveGoalConfig)
                .goalEmotionMoodBridge(new GoalEmotionMoodBridge(cognitiveGoals, mood))
                .entityRendering(null)
                .cognitiveJournal(journal)
                .situationalPersonality(new PersonalityStateService(mindMap, facets), new SituationalDetector(situationalConfig),
                                        new PersonalityStateIntegrator(DynamicsConfig.defaults()), situationalConfig)
                .dissonance(dissonance, dissonanceConfig)
                .cognitiveResourcePool(resourcePool)
                .capsEngine(caps)
                .searchBudget(curiosity, resourcePool)
                .curiosity(curiosity, channels, 0.4)
                .cacheEviction(new CacheEvictionScheduler(clock))
                .anticipation(new StandingProspects(mindMap, memory, clock, AnticipationConfig.defaults()), clock)
                .socialInference(new InMemorySocialInference())
                .interactionDynamics(new InteractionDynamics(InteractionDynamicsConfig.defaults(), clock))
                // The shipped seeder: what the engine gives a character from its make-up before its first tick.
                .coldStartSeeder(new CognitiveGraphColdStartSeeder(defaults, mindMap, memory, caps, null))
                .coldStartEnabled(true);
        core = builder.build();
        core.setMoodPersister(state -> memory.store(MoodEvents.toMemoryInput(state)));
        core.setHabitConfig(HabitConfig.defaults());
    }

    /** A make-up in which every facet the derivation reads is at the midpoint: no trait leans either way. */
    public static AgentDisposition neutral(String socialOrient, String ruleFollowing, String riskAppetite, String autonomy, String conflictMode) {
        var facets = new ArrayList<AmpdFacet>();
        for (var f : PersonalityFacet.class.getDeclaredFields()) {
            if (f.getType() == String.class && Modifier.isStatic(f.getModifiers())) {
                try {
                    facets.add(new AmpdFacet((String) f.get(null), 50));
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
        return AgentDisposition.builder().socialOrient(socialOrient).ruleFollowing(ruleFollowing).riskAppetite(riskAppetite)
                               .autonomy(autonomy).conflictMode(conflictMode).ampdFacets(facets).build();
    }

    // ------------------------------------------------------------------ what a host does

    /** Time passes and the engine ticks with nobody present and nothing observed. */
    public void tick(Duration after) {
        clock.advance(after);
        core.tick(agent, TENANT, descriptor, (a, t) -> Set.of(), null, null, null);
    }

    /**
     * Time passes, the engine ticks with {@code partner} present and {@code observation} made, and the exchange and
     * the experience it leaves are recorded: {@code said} is what the character said, {@code experience} what the
     * character keeps of it.
     */
    public void tickWith(Duration after, String partner, String observation, String experience, String said) {
        clock.advance(after);
        core.tick(agent, TENANT, descriptor, (a, t) -> Set.of(partner), observation, partner, new RegulationContext(null, List.of(partner), null));
        exchange(partner, observation, experience, said);
    }

    /** Time passes and the engine ticks with {@code partner} present, nothing observed and nothing said. */
    public void tickBeside(Duration after, String partner) {
        clock.advance(after);
        core.tick(agent, TENANT, descriptor, (a, t) -> Set.of(partner), null, partner, null);
    }

    /** An exchange with {@code partner}, and the experience it leaves, recorded with no tick. The core records no experience; a host does. */
    public void exchange(String partner, String observation, String experience, String said) {
        core.recordInteraction(agent, TENANT, partner, observation, said);
        memory.store(MemoryInput.of(Subject.of("agent", agent), ExperienceEvents.DOMAIN, TENANT, experience)
                                .withAttributes(Map.of("event-type", "observation", "subject", partner)));
    }

    /** The character comes on {@code things}: each a node the character owns with an open question, linked to the ones before it. */
    public void comesOn(List<String> things) {
        String subgraph = mindMap.createSubgraph(new SubgraphInput("finds", SubgraphTypes.CONCEPT, null), TENANT);
        var earlier = new ArrayList<String>();
        for (String thing : things) {
            String id = mindMap.addNode(NodeInput.of(thing, subgraph).withProperties(Map.of("agent-id", agent, "open-questions", "what")), TENANT);
            for (String e : earlier) {mindMap.addEdge(EdgeInput.of(id, e, "related-to"), TENANT);}
            earlier.add(id);
        }
    }

    /** The engine's prompt for the character now, facing {@code partner}: every section's text, a blank line between sections. */
    public String prompt(String partner) {
        var context = new CognitionRenderContext(agent, TENANT, partner, core.activatedDriveCategories(agent, TENANT));
        var out = new ArrayList<String>();
        for (CognitionPromptRenderer section : core.promptSections(agent, TENANT)) {
            String text = section.render(context);
            if (text != null && !text.isBlank()) {out.add(text);}
        }
        return String.join("\n\n", out);
    }

    /** How many calls each of the engine's model seams made to the scripted stand-in. */
    public Map<String, Integer> seamCalls() {return seams.calls();}

    /** Every part the engine reports it has, live or not, by the engine's own names. */
    public Set<String> capabilities() {
        var names = new java.util.TreeSet<String>();
        core.capabilityManifest().forEach(c -> names.add(c.name()));
        return names;
    }

    /** The character's graph, for a test of this package that puts a thing into the engine by hand: no script of the kit does. */
    InMemoryMindMapStore mindMap() {return mindMap;}

    /** The engine's time now, for the same tests. */
    Instant now() {return clock.instant();}

    private static CurrentPrincipal principal() {
        return new CurrentPrincipal() {
            @Override public String actorId() {return "flow";}

            @Override public Set<String> groups() {return Set.of();}

            @Override public String tenancyId() {return TENANT;}

            @Override public boolean isCrossTenantAdmin() {return true;}
        };
    }
}
