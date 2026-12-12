package io.casehub.neocortex.cognition;

import io.casehub.neocortex.cognition.core.CognitionConfig;
import io.casehub.neocortex.cognition.core.CognitionCore;
import io.casehub.neocortex.cognition.core.CognitionCoreFactory;
import jakarta.enterprise.inject.Instance;

import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The beans of a host, for tests that assemble the pipeline the way a host does without a CDI
 * container: a type-keyed registry filled by calling the production default producers of
 * {@link CognitionDefaultBeans} and {@link CognitionOrchestratorDefaults} (package-private, hence
 * this class's package), and an injector that fills every {@code Instance<T>} field of a bean
 * (the factory, the producer classes) from the registry. A type absent from the registry is
 * unresolvable, as in a host that does not produce it.
 */
public final class FlowBeans {

    private final Map<Class<?>, Object> beans = new LinkedHashMap<>();

    /** Registers {@code value} as the bean of {@code type} (and so of nothing else). */
    public <T> FlowBeans put(Class<T> type, T value) {
        if (value != null) {beans.put(type, value);}
        return this;
    }

    @SuppressWarnings("unchecked")
    public <T> T get(Class<T> type) {
        return (T) beans.get(type);
    }

    public boolean has(Class<?> type) {return beans.containsKey(type);}

    /** Fills every {@code Instance<T>} field of {@code target} (and its superclasses) from the registry. */
    public <T> T inject(T target) {
        Class<?> c = target.getClass();
        while (c != null && c != Object.class) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getType() != Instance.class) {continue;}
                Class<?> raw = rawArgument(f.getGenericType());
                f.setAccessible(true);
                try {
                    f.set(target, instance(raw != null ? beans.get(raw) : null));
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
            c = c.getSuperclass();
        }
        return target;
    }

    private static Class<?> rawArgument(Type type) {
        if (type instanceof ParameterizedType p) {
            Type arg = p.getActualTypeArguments()[0];
            if (arg instanceof Class<?> k) {return k;}
            if (arg instanceof ParameterizedType pp && pp.getRawType() instanceof Class<?> k) {return k;}
        }
        return null;
    }

    /** A minimal {@link Instance}: resolvable when a value is present. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static <T> Instance<T> instance(T value) {
        return (Instance<T>) java.lang.reflect.Proxy.newProxyInstance(
                FlowBeans.class.getClassLoader(), new Class<?>[]{Instance.class}, (proxy, method, args) ->
                        switch (method.getName()) {
                            case "isResolvable" -> value != null;
                            case "isUnsatisfied" -> value == null;
                            case "isAmbiguous" -> false;
                            case "get" -> {
                                if (value == null) {throw new jakarta.enterprise.inject.UnsatisfiedResolutionException();}
                                yield value;
                            }
                            case "stream" -> value != null ? Stream.of(value) : Stream.empty();
                            case "iterator" -> (value != null ? List.of(value) : List.of()).iterator();
                            case "select" -> proxy;
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            case "toString" -> "Instance[" + value + "]";
                            default -> throw new UnsupportedOperationException(method.getName());
                        });
    }

    // ------------------------------------------------------------------ production producers

    /**
     * Fills the registry with what the production default producers make from the stores, clock and
     * session pipeline already registered, in dependency order. A bean already registered (a host
     * bean) is kept: host beans take precedence over defaults.
     */
    public FlowBeans withProductionDefaults() {
        var d = inject(new CognitionDefaultBeans());
        var o = new CognitionOrchestratorDefaults();
        var clock = get(java.time.Clock.class);
        putIfAbsent(io.casehub.neocortex.cognition.mood.MoodConfig.class, d.moodConfig());
        putIfAbsent(io.casehub.neocortex.cognition.drive.DriveConfig.class, d.driveConfig());
        putIfAbsent(io.casehub.neocortex.cognition.usermodel.UserModelConfig.class, d.userModelConfig());
        putIfAbsent(io.casehub.neocortex.cognition.mentalmodel.MentalModelConfig.class, d.mentalModelConfig());
        putIfAbsent(io.casehub.neocortex.cognition.strategy.StrategyLearningConfig.class, d.strategyLearningConfig());
        putIfAbsent(io.casehub.neocortex.cognition.narrative.NarrativeConfig.class, d.narrativeConfig());
        putIfAbsent(io.casehub.neocortex.cognition.goal.GoalProposalConfig.class, d.goalProposalConfig());
        putIfAbsent(io.casehub.neocortex.cognition.goal.GoalEscalationConfig.class, d.goalEscalationConfig());
        putIfAbsent(io.casehub.neocortex.cognition.innerlife.InnerLifeConfig.class, d.innerLifeConfig());
        putIfAbsent(io.casehub.neocortex.cognition.goal.CognitiveGoalConfig.class, d.cognitiveGoalConfig());
        putIfAbsent(io.casehub.neocortex.cognition.mood.MoodCongruenceConfig.class, d.moodCongruenceConfig());
        putIfAbsent(io.casehub.neocortex.cognition.habit.HabitConfig.class, (io.casehub.neocortex.cognition.habit.HabitConfig) produce(d, "habitConfig", false));
        putIfAbsent(io.casehub.neocortex.cognition.memory.RetentionConfig.class, d.retentionConfig());
        putIfAbsent(io.casehub.neocortex.cognition.memory.RetentionConfigSupplier.class,
                    new io.casehub.neocortex.cognition.memory.AdaptiveRetentionConfig());
        putIfAbsent(io.casehub.neocortex.cognition.core.CognitiveResourcePool.class,
                    d.cognitiveResourcePool(get(io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults.class), clock));
        putIfAbsent(io.casehub.neocortex.cognition.appraisal.SalienceStrategy.class, d.salienceStrategy(
                instance(get(io.casehub.neocortex.mindmap.MindMapStore.class))));
        putIfAbsent(io.casehub.neocortex.cognition.appraisal.AppraisalStrategy.class, d.appraisalStrategy(clock));
        putIfAbsent(io.casehub.neocortex.cognition.dissonance.DissonanceDetectionConfig.class, d.dissonanceDetectionConfig(true));
        putIfAbsent(io.casehub.neocortex.cognition.situational.SituationalPersonalityConfig.class, d.situationalPersonalityConfig());
        putIfAbsent(io.casehub.neocortex.cognition.situational.SituationalDetector.class,
                    d.situationalDetector(get(io.casehub.neocortex.cognition.situational.SituationalPersonalityConfig.class)));
        putIfAbsent(io.casehub.neocortex.cognition.situational.PersonalityStateIntegrator.class,
                    d.personalityStateIntegrator(d.dynamicsConfig()));
        putIfAbsent(io.casehub.neocortex.cognition.situational.PersonalityStateService.class,
                    d.personalityStateService(get(io.casehub.neocortex.mindmap.MindMapStore.class),
                            "Anxiousness,Emotional Lability,Withdrawal,Impulsivity,Risk Taking,Suspiciousness,Intimacy Avoidance,Callousness,Manipulativeness,Grandiosity,Deceitfulness,Attention Seeking,Hostility"));
        putIfAbsent(io.casehub.neocortex.cognition.temporal.ReflectionRetrievalOrchestrator.class,
                    d.reflectionRetrievalOrchestrator(instance(get(io.casehub.neocortex.memory.CaseMemoryStore.class))));
        putIfAbsent(io.casehub.neocortex.cognition.temporal.TemporalFocusOrchestrator.class,
                    d.temporalFocusOrchestrator(instance(null),
                            instance(get(io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults.class)), clock));
        putIfAbsent(io.casehub.neocortex.cognition.subthought.SubThoughtTickParticipant.class,
                    d.subThoughtTickParticipant(new io.casehub.neocortex.cognition.subthought.RuleBasedSubThoughtExtractor(),
                            instance(null), instance(null), clock));

        putIfAbsent(io.casehub.neocortex.cognition.goal.DeductiveGoalFormationStrategy.class, d.deductiveGoalFormationStrategy());
        // Orchestrators, as CognitionOrchestratorDefaults composes them.
        ReflectionOrchestratorHolder.ensure(this);
        var cbr = get(io.casehub.neocortex.memory.cbr.CbrRecordStore.class);
        inject(o);
        putIfAbsent(io.casehub.neocortex.cognition.mood.MoodOrchestrator.class,
                    new io.casehub.neocortex.cognition.mood.MoodOrchestrator(get(io.casehub.neocortex.cognition.mood.MoodConfig.class), clock));
        var narrativeMemory = o.narrativeMemory(cbr, get(io.casehub.neocortex.cognition.narrative.NarrativeConfig.class));
        putIfAbsent(io.casehub.neocortex.cognition.narrative.NarrativeOrchestrator.class, o.narrativeOrchestrator(narrativeMemory, clock));
        var userMemory = o.userProfileMemory(cbr, get(io.casehub.neocortex.cognition.usermodel.UserModelConfig.class), clock);
        putIfAbsent(io.casehub.neocortex.cognition.usermodel.UserModelOrchestrator.class,
                    o.userModelOrchestrator(userMemory, get(io.casehub.neocortex.cognition.usermodel.UserModelConfig.class), clock));
        var mentalMemory = o.mentalModelMemory(cbr, get(io.casehub.neocortex.cognition.mentalmodel.MentalModelConfig.class), clock);
        putIfAbsent(io.casehub.neocortex.cognition.mentalmodel.MentalModelOrchestrator.class,
                    o.mentalModelOrchestrator(mentalMemory, get(io.casehub.neocortex.cognition.mentalmodel.MentalModelConfig.class), clock));
        var strategyMemory = o.strategyMemory(cbr, get(io.casehub.neocortex.cognition.strategy.StrategyLearningConfig.class), clock);
        putIfAbsent(io.casehub.neocortex.cognition.strategy.StrategyLearningOrchestrator.class,
                    o.strategyLearningOrchestrator(strategyMemory, get(io.casehub.neocortex.memory.reflection.ReflectionOrchestrator.class),
                            get(io.casehub.neocortex.cognition.strategy.StrategyLearningConfig.class), clock));
        putIfAbsent(io.casehub.neocortex.mindmap.intelligence.CuriosityChannelComputer.class, o.curiosityChannelComputer());
        inject(o);
        putIfAbsent(io.casehub.neocortex.cognition.drive.CuriosityDrive.class,
                    o.curiosityDrive(get(io.casehub.neocortex.mindmap.MindMapStore.class),
                            get(io.casehub.neocortex.mindmap.intelligence.CuriosityChannelComputer.class)));
        inject(o);
        putIfAbsent(io.casehub.neocortex.cognition.drive.DriveOrchestrator.class, o.driveOrchestrator(
                get(io.casehub.neocortex.cognition.strategy.StrategyLearningOrchestrator.class),
                get(io.casehub.neocortex.cognition.usermodel.UserModelOrchestrator.class),
                get(io.casehub.neocortex.cognition.mentalmodel.MentalModelOrchestrator.class),
                get(io.casehub.neocortex.cognition.mood.MoodOrchestrator.class),
                o.driveComposer(), get(io.casehub.neocortex.cognition.drive.DriveConfig.class), clock));
        putIfAbsent(io.casehub.neocortex.cognition.goal.GoalProposalOrchestrator.class, o.goalProposalOrchestrator(
                get(io.casehub.neocortex.cognition.drive.DriveOrchestrator.class),
                get(io.casehub.neocortex.cognition.mood.MoodOrchestrator.class),
                get(io.casehub.neocortex.cognition.goal.GoalProposalConfig.class),
                get(io.casehub.neocortex.cognition.goal.GoalEscalationConfig.class), clock));
        putIfAbsent(io.casehub.neocortex.cognition.innerlife.InnerLifeOrchestrator.class, o.innerLifeOrchestrator(
                get(io.casehub.neocortex.memory.reflection.ReflectionOrchestrator.class),
                get(io.casehub.neocortex.cognition.innerlife.InnerLifeConfig.class),
                get(io.casehub.neocortex.cognition.drive.DriveOrchestrator.class), clock));
        inject(o);
        putIfAbsent(io.casehub.neocortex.cognition.goal.CognitiveGoalOrchestrator.class, produce(o, "cognitiveGoalOrchestrator",
                get(io.casehub.neocortex.mindmap.MindMapStore.class),
                get(io.casehub.neocortex.mindmap.GoalAppraisal.class),
                get(io.casehub.neocortex.memory.CaseMemoryStore.class),
                get(io.casehub.neocortex.cognition.goal.CognitiveGoalConfig.class), clock));
        if (has(io.casehub.neocortex.cognition.goal.CognitiveGoalOrchestrator.class)) {
            putIfAbsent(io.casehub.neocortex.cognition.mood.GoalEmotionMoodBridge.class, produce(o, "goalEmotionMoodBridge",
                    instance(get(io.casehub.neocortex.cognition.goal.CognitiveGoalOrchestrator.class)),
                    get(io.casehub.neocortex.cognition.mood.MoodOrchestrator.class)));
        }
        putIfAbsent(io.casehub.neocortex.caps.CapsEngine.class, produce(d, "capsEngine"));
        putIfAbsent(io.casehub.neocortex.social.inference.SocialInference.class, null);
        putIfAbsent(io.casehub.neocortex.cognition.core.ConsolidationMediator.class, consolidationMediator(clock));
        putIfAbsent(io.casehub.neocortex.cognition.core.CognitiveAttentionMediator.class,
                    new io.casehub.neocortex.cognition.core.CognitiveAttentionMediator());
        var dissonance = io.casehub.neocortex.cognition.dissonance.FlowDissonanceAccess.create(
                get(io.casehub.neocortex.mindmap.MindMapStore.class),
                get(io.casehub.neocortex.cognition.dissonance.DissonanceDetectionConfig.class));
        dissonance.setClock(clock);
        putIfAbsent(io.casehub.neocortex.cognition.dissonance.DissonanceDetectionPhase.class, dissonance);
        return this;
    }

    private static io.casehub.neocortex.cognition.core.ConsolidationMediator consolidationMediator(java.time.Clock clock) {
        var m = new io.casehub.neocortex.cognition.core.ConsolidationMediator();
        m.setClock(clock);
        return m;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void putIfAbsent(Class type, Object value) {
        if (value != null && !beans.containsKey(type)) {beans.put(type, value);}
    }

    /** The reflection orchestrator the host supplies; none in neocortex, so the harness gives an empty one. */
    static final class ReflectionOrchestratorHolder {
        static void ensure(FlowBeans b) {
            if (!b.has(io.casehub.neocortex.memory.reflection.ReflectionOrchestrator.class)) {
                b.put(io.casehub.neocortex.memory.reflection.ReflectionOrchestrator.class,
                      (agentId, tenantId, since, max) -> List.of());
            }
        }
    }

    // ------------------------------------------------------------------ the two assembly paths

    /** The pipeline as {@link CognitionCoreFactory#create} builds it from these beans. */
    /** The factory the last {@link #viaFactory} call used. */
    public CognitionCoreFactory factory;

    public CognitionCore viaFactory(CognitionConfig config) {
        factory = inject(new CognitionCoreFactory());
        return factory.create(config);
    }

    /** The registry's beans by type, for the builder path to pass explicitly. */
    public Map<Class<?>, Object> all() {return Map.copyOf(beans);}

    /** Producer methods of the two default-bean classes whose return type satisfies {@code type}. */
    public static List<String> defaultProducersOf(Class<?> type) {
        var out = new ArrayList<String>();
        for (Class<?> c : List.of(CognitionDefaultBeans.class, CognitionOrchestratorDefaults.class)) {
            for (var m : c.getDeclaredMethods()) {
                if (!m.isAnnotationPresent(jakarta.enterprise.inject.Produces.class)) {continue;}
                var typed = m.getAnnotation(jakarta.enterprise.inject.Typed.class);
                boolean satisfies = typed != null
                                    ? java.util.Arrays.stream(typed.value()).anyMatch(type::isAssignableFrom)
                                    : type.isAssignableFrom(m.getReturnType());
                if (satisfies) {out.add(c.getSimpleName() + "." + m.getName());}
            }
        }
        return out;
    }

    /**
     * Calls the producer {@code name} on {@code target} with {@code args} when it exists (with that many
     * parameters, or with none), or returns null: the harness compiles against producers that a
     * version of the code may not have yet.
     */
    public static Object produce(Object target, String name, Object... args) {
        java.lang.reflect.Method exact = null, noArgs = null;
        for (var m : target.getClass().getDeclaredMethods()) {
            if (!m.getName().equals(name)) {continue;}
            if (m.getParameterCount() == args.length) {exact = m;}
            if (m.getParameterCount() == 0) {noArgs = m;}
        }
        var m = exact != null ? exact : noArgs;
        if (m == null) {return null;}
        m.setAccessible(true);
        try {
            return m == exact ? m.invoke(target, args) : m.invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("producer " + name + " failed", e.getCause() != null ? e.getCause() : e);
        }
    }
}
