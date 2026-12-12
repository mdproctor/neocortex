package io.casehub.neocortex.cognition.flow;

import io.casehub.eidos.api.AgentDescriptor;
import io.casehub.eidos.api.AgentDisposition;
import io.casehub.eidos.api.AmpdFacet;
import io.casehub.neocortex.caps.CapsEngine;
import io.casehub.neocortex.cognition.FlowBeans;
import io.casehub.neocortex.cognition.core.CognitionConfig;
import io.casehub.neocortex.cognition.core.CognitionCore;
import io.casehub.neocortex.cognition.core.CognitivePipelineBuilder;
import io.casehub.neocortex.cognition.regulation.RegulationContext;
import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.cognitive.world.IdSource;
import io.casehub.neocortex.cognitive.world.SimulatedClock;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.MemoryInput;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.memory.cbr.CbrRecordStore;
import io.casehub.neocortex.memory.cbr.inmem.InMemoryCbrRecordStore;
import io.casehub.neocortex.memory.experience.ExperienceEvents;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.platform.api.identity.CurrentPrincipal;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One short scripted host: two agents (ava neutral, ben hostile and labile), in-memory stores on a
 * simulated clock with counted ids, a scripted model, and the pipeline assembled either through
 * {@code CognitionCoreFactory} over the production default beans or through
 * {@link CognitivePipelineBuilder} with the same beans passed by hand. The host does what a host
 * must: ticks, records interactions and experiences, reports social events, runs consolidation and
 * hygiene on the simulated clock.
 */
public final class FlowHost {

    public enum Path {FACTORY, BUILDER}

    public static final String TENANT = "flow";
    public static final String AVA = "ava", BEN = "ben";
    public static final List<String> PLAYERS = List.of(AVA, BEN, "sam", "mara", "cal");
    public static final Instant START = Instant.parse("2026-03-02T09:00:00Z");

    public final Path path;
    public final SimulatedClock clock = new SimulatedClock(START);
    public final FlowModel model = new FlowModel();
    public final InMemoryMindMapStore mindMap = new InMemoryMindMapStore();
    public final InMemoryMemoryStore memory;
    public final InMemoryCbrRecordStore cbr;
    public final FlowBeans beans = new FlowBeans();
    public final CognitionCore core;
    public final Map<String, AgentDescriptor> descriptors = new LinkedHashMap<>();
    /** Values observed during the arc, by name, for the flow checks. */
    public final Map<String, Object> seen = new LinkedHashMap<>();

    public FlowHost(Path path, CognitionConfig config) {
        this.path = path;
        mindMap.setClock(clock);
        mindMap.setIdSource(IdSource.sequence("node"));
        memory = new InMemoryMemoryStore(principal(), clock);
        memory.setIdSource(IdSource.sequence("mem"));
        cbr = new InMemoryCbrRecordStore(clock, IdSource.sequence("case"));
        registerScript(model);

        beans.put(java.time.Clock.class, clock)
             .put(MindMapStore.class, mindMap)
             .put(CaseMemoryStore.class, memory)
             .put(CbrRecordStore.class, cbr)
             .put(io.casehub.platform.agent.session.SessionPipeline.class, model.pipeline())
             .put(IdSource.class, IdSource.sequence("core"))
             .put(io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults.class,
                  io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults.forTesting(clock))
             .put(io.casehub.neocortex.mindmap.GoalAppraisal.class,
                  new io.casehub.neocortex.mindmap.intelligence.HeuristicGoalAppraisal(clock))
             .put(io.casehub.neocortex.caps.SituationClassifier.class, null)
             .withProductionDefaults();
        if (beans.has(CapsEngine.class)) {
            beans.put(io.casehub.neocortex.caps.SituationClassifier.class,
                      new io.casehub.neocortex.caps.engine.RuleBasedSituationClassifier(beans.get(CapsEngine.class).topology()));
        }

        core = path == Path.FACTORY ? beans.viaFactory(config) : viaBuilder(config);
        descriptors.put(AVA, descriptor(AVA, "collaborative", "principled", "measured", "semi-autonomous", "compromising", List.of()));
        descriptors.put(BEN, descriptor(BEN, "independent", "flexible", "bold", "autonomous", "competing", List.of(
                new AmpdFacet("Hostility", 85), new AmpdFacet("Emotional Lability", 85),
                new AmpdFacet("Suspiciousness", 75), new AmpdFacet("Impulsivity", 70))));
    }

    /** The builder path: what a host that uses the builder passes, from the same beans. */
    private CognitionCore viaBuilder(CognitionConfig config) {
        var b = beans;
        var clockBean = b.get(java.time.Clock.class);
        var builder = CognitivePipelineBuilder.create(b.get(io.casehub.neocortex.cognition.mood.MoodOrchestrator.class),
                                                      b.get(io.casehub.neocortex.cognition.drive.DriveOrchestrator.class))
                .config(config)
                .clock(clockBean)
                .idSource(b.get(IdSource.class))
                .userModel(b.get(io.casehub.neocortex.cognition.usermodel.UserModelOrchestrator.class))
                .mentalModel(b.get(io.casehub.neocortex.cognition.mentalmodel.MentalModelOrchestrator.class))
                .strategy(b.get(io.casehub.neocortex.cognition.strategy.StrategyLearningOrchestrator.class))
                .narrative(b.get(io.casehub.neocortex.cognition.narrative.NarrativeOrchestrator.class))
                .goals(b.get(io.casehub.neocortex.cognition.goal.GoalProposalOrchestrator.class))
                .experienceHygiene(memory, null)
                .retentionConfig(b.get(io.casehub.neocortex.cognition.memory.RetentionConfigSupplier.class))
                .innerLife(b.get(io.casehub.neocortex.cognition.innerlife.InnerLifeOrchestrator.class))
                .mindMapStore(mindMap)
                .attentionMediator(b.get(io.casehub.neocortex.cognition.core.CognitiveAttentionMediator.class))
                .temporalFocus(b.get(io.casehub.neocortex.cognition.temporal.TemporalFocusOrchestrator.class))
                .reflectionOrchestrator(b.get(io.casehub.neocortex.cognition.temporal.ReflectionRetrievalOrchestrator.class))
                .consolidationMediator(b.get(io.casehub.neocortex.cognition.core.ConsolidationMediator.class))
                .sessionPipeline(model.pipeline())
                .effectiveDefaults(b.get(io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults.class))
                .appraisal(b.get(io.casehub.neocortex.cognition.appraisal.AppraisalStrategy.class),
                           b.get(io.casehub.neocortex.cognition.appraisal.SalienceStrategy.class))
                .situationClassifier(b.get(io.casehub.neocortex.caps.SituationClassifier.class))
                .gutFeeling(memory)
                .subThoughts(b.get(io.casehub.neocortex.cognition.subthought.SubThoughtTickParticipant.class))
                .situationalPersonality(b.get(io.casehub.neocortex.cognition.situational.PersonalityStateService.class),
                                        b.get(io.casehub.neocortex.cognition.situational.SituationalDetector.class),
                                        b.get(io.casehub.neocortex.cognition.situational.PersonalityStateIntegrator.class),
                                        b.get(io.casehub.neocortex.cognition.situational.SituationalPersonalityConfig.class))
                .dissonance(b.get(io.casehub.neocortex.cognition.dissonance.DissonanceDetectionPhase.class),
                            b.get(io.casehub.neocortex.cognition.dissonance.DissonanceDetectionConfig.class))
                .cognitiveResourcePool(b.get(io.casehub.neocortex.cognition.core.CognitiveResourcePool.class))
                .capsEngine(b.get(CapsEngine.class))
                .searchBudget(b.get(io.casehub.neocortex.cognition.drive.CuriosityDrive.class),
                              b.get(io.casehub.neocortex.cognition.core.CognitiveResourcePool.class))
                .curiosity(b.get(io.casehub.neocortex.cognition.drive.CuriosityDrive.class),
                           b.get(io.casehub.neocortex.mindmap.intelligence.CuriosityChannelComputer.class), 0.5, 0.4)
                .cognitiveGoalOrchestrator(b.get(io.casehub.neocortex.cognition.goal.CognitiveGoalOrchestrator.class))
                .cognitiveGoalConfig(b.get(io.casehub.neocortex.cognition.goal.CognitiveGoalConfig.class))
                .goalEmotionMoodBridge(b.get(io.casehub.neocortex.cognition.mood.GoalEmotionMoodBridge.class))
                .habitConfig(b.get(io.casehub.neocortex.cognition.habit.HabitConfig.class))
                // The builder wires idle-state eviction only when the host passes a scheduler
                // (the factory always does); a host must make this call.
                .cacheEviction(new io.casehub.neocortex.cognition.core.CacheEvictionScheduler(clockBean))
                // Proactive regulation is opt-in on both paths; the builder path opts in.
                .proactiveRegulation(io.casehub.neocortex.cognition.regulation.ProactiveAvoidanceMode.LOCATION_AND_AGENTS,
                                     Duration.ofHours(24))
                .socialInference(new io.casehub.neocortex.social.inference.InMemorySocialInference())
                .interactionDynamics(new io.casehub.neocortex.cognition.interaction.InteractionDynamics(
                        io.casehub.neocortex.cognition.interaction.InteractionDynamicsConfig.defaults(), clockBean))
                .anticipation(new io.casehub.neocortex.cognitive.index.prospect.StandingProspects(
                        mindMap, memory, clockBean, io.casehub.neocortex.cognitive.index.prospect.AnticipationConfig.defaults()), clockBean);
        var core = builder.build();
        core.setMoodPersister(state -> memory.store(io.casehub.neocortex.memory.mood.MoodEvents.toMemoryInput(state)));
        return core;
    }

    // ------------------------------------------------------------------ the host's actions

    /** One host step: advance the clock, tick, record the exchange and the experience it leaves. */
    public void step(String agent, Duration advance, String key, String text, String partner) {
        clock.advance(advance);
        String observation = key == null ? null : key + ": " + text;
        Set<String> subjects = partner != null ? Set.of(partner) : Set.of();
        RegulationContext reg = partner != null ? new RegulationContext(null, List.of(partner), null) : null;
        core.tick(agent, TENANT, descriptors.get(agent), (a, t) -> subjects, observation, partner, reg);
        if (observation != null && partner != null) {
            core.recordInteraction(agent, TENANT, partner, observation, "I hear you.");
            // The core never records experiences; the host does, and that is what consolidation reads.
            memory.store(MemoryInput.of(Subject.of("agent", agent), ExperienceEvents.DOMAIN, TENANT, text)
                                    .withAttributes(Map.of("event-type", "observation", "subject", partner)));
        }
    }

    public void registerSocial() {
        for (var agent : List.of(AVA, BEN)) {
            core.socialBeliefs().register(agent, new io.casehub.neocortex.social.inference.GameSetup(PLAYERS, 1),
                                          io.casehub.neocortex.social.inference.ObserverKnowledge.faithful(agent),
                                          io.casehub.neocortex.social.inference.InferenceParameters.defaults());
        }
    }

    public void datedEvent() {
        var sg = mindMap.createSubgraph(new SubgraphInput("events", SubgraphTypes.ACTIVITY, null), TENANT);
        mindMap.addNode(NodeInput.of("the council vote", sg)
                                 .withValidFrom(START.plus(Duration.ofDays(2)))
                                 .withPleasure(-0.7).withConfidence(Confidence.stated(1.0, START)), TENANT);
    }

    // ------------------------------------------------------------------ helpers

    static AgentDescriptor descriptor(String id, String social, String rules, String risk, String autonomy,
                                      String conflict, List<AmpdFacet> facets) {
        var disposition = AgentDisposition.builder().socialOrient(social).ruleFollowing(rules).riskAppetite(risk)
                                          .autonomy(autonomy).conflictMode(conflict).ampdFacets(facets).build();
        return AgentDescriptor.builder().agentId(id).name(id).description("flow subject").version("1.0")
                              .slot("flow").tenancyId(TENANT).disposition(disposition).build();
    }

    /** The check vectors of cognition-longitudinal's {@code Situations.register} (recorded real-model means). */
    static void registerScript(FlowModel m) {
        //                                          rel   cond  ctrl  nov   urg   int   ext   self  other
        m.situation("friendly", new FlowModel.Dims(0.55, 0.60, 0.45, 0.30, 0.10, 0.85, 0.90, 0.10, 0.85));
        m.situation("aversive", new FlowModel.Dims(0.60, -0.50, 0.40, 0.30, 0.40, 0.70, 0.20, 0.05, 0.90));
        m.situation("betrayal", new FlowModel.Dims(0.85, -0.70, 0.35, 0.35, 0.50, 0.55, 0.25, 0.05, 0.95));
        m.situation("cold", new FlowModel.Dims(0.35, -0.20, 0.75, 0.20, 0.20, 0.80, 0.55, 0.10, 0.90));
        m.situation("apology", new FlowModel.Dims(0.45, 0.60, 0.55, 0.20, 0.10, 0.90, 0.90, 0.20, 0.75));
    }

    private static CurrentPrincipal principal() {
        return new CurrentPrincipal() {
            @Override public String actorId() {return "flow";}
            @Override public Set<String> groups() {return Set.of();}
            @Override public String tenancyId() {return TENANT;}
            @Override public boolean isCrossTenantAdmin() {return true;}
        };
    }
}
