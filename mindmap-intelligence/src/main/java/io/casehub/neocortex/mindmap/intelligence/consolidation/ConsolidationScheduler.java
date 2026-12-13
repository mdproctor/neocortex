package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.cbr.FeatureStatistics;
import io.casehub.neocortex.mindmap.AttentionSignal;
import io.casehub.neocortex.mindmap.ConsolidationArtifact;
import io.casehub.neocortex.mindmap.MutationContext;
import io.casehub.neocortex.mindmap.SignalCategory;
import io.casehub.neocortex.mindmap.intelligence.CuriositySignal;
import io.casehub.neocortex.mindmap.intelligence.CuriositySignalGenerator;
import io.casehub.neocortex.mindmap.runtime.IdleTracker;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

@ApplicationScoped
public class ConsolidationScheduler
        implements io.casehub.neocortex.cognitive.world.Snapshottable<ConsolidationScheduler.Saved> {

    /**
     * The scheduler's pass count, whether it knows the tenant, and the pass the tenant last ran in
     * (which decides when a starved tenant runs next). The phases' own state is saved by the phases
     * (cursors and pending sets live on sentinel nodes in the MindMap store).
     */
    public record Saved(String tenantId, int tickCount, boolean known, Integer lastRunTick) {}

    @Override
    public Class<Saved> snapshotType() {return Saved.class;}

    @Override
    public synchronized Saved snapshot(String tenantId) {
        return new Saved(tenantId, tickCount, knownTenants.contains(tenantId), lastRunTick.get(tenantId));
    }

    @Override
    public synchronized void restore(Saved saved) {
        tickCount = saved.tickCount();
        if (saved.known()) {knownTenants.add(saved.tenantId());} else {knownTenants.remove(saved.tenantId());}
        if (saved.lastRunTick() != null) {lastRunTick.put(saved.tenantId(), saved.lastRunTick());}
        else {lastRunTick.remove(saved.tenantId());}
    }


    private static final Logger LOG = Logger.getLogger(
        ConsolidationScheduler.class.getName());

    private final List<ConsolidationPhase> phases;
    private final IdleTracker idleTracker;
    private final CaseMemoryStore memoryStore;
    private final CuriositySignalGenerator curiosityGenerator;
    private final Consumer<ConsolidationCompleted> completionSink;
    private final SignificanceAccumulator significanceAccumulator;
    private final CognitiveAttentionAccumulator attentionAccumulator;
    private final ReentrantLock lock = new ReentrantLock();
    private final long intervalMinutes;
    private final int maxStarvationIntervals;
    private int tickCount;
    private final java.util.Set<String> knownTenants = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final java.util.concurrent.ConcurrentHashMap<String, Integer> lastRunTick = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile ScheduledExecutorService executor;
    private volatile java.time.Clock clock = java.time.Clock.systemUTC();
    private volatile io.casehub.platform.agent.session.SessionPipeline sessionPipeline;
    private volatile io.casehub.neocortex.cognition.journal.CognitiveJournal cognitiveJournal = io.casehub.neocortex.cognition.journal.CognitiveJournal.NOOP;
    private volatile io.casehub.neocortex.cognition.progress.PipelineProgress pipelineProgress = io.casehub.neocortex.cognition.progress.PipelineProgress.NOOP;


    @Inject
    ConsolidationScheduler(Instance<ConsolidationPhase> phases,
                           IdleTracker idleTracker,
                           CaseMemoryStore memoryStore,
                           Instance<CuriositySignalGenerator> curiosityGenerator,
                           Instance<SignificanceAccumulator> significanceAccumulator,
                           Instance<CognitiveAttentionAccumulator> attentionAccumulator,
                           Event<ConsolidationCompleted> completionEvent,
                           Instance<io.casehub.neocortex.cognition.journal.CognitiveJournal> cognitiveJournal,
                           Instance<io.casehub.platform.agent.session.SessionPipeline> sessionPipelineInstance,
                           Instance<io.casehub.neocortex.cognition.progress.PipelineProgress> pipelineProgressInstance,
                           @ConfigProperty(name = "casehub.mindmap.consolidation.interval-minutes",
                                           defaultValue = "5") long intervalMinutes,
                           @ConfigProperty(name = "casehub.mindmap.consolidation.max-starvation-intervals",
                                           defaultValue = "6") int maxStarvationIntervals) {
        this(phases.stream()
                   .sorted(Comparator.comparingInt(p -> {
                       for (Class<?> c = p.getClass(); c != null; c = c.getSuperclass()) {
                           var ann = c.getAnnotation(jakarta.annotation.Priority.class);
                           if (ann != null) {return ann.value();}
                       }
                       return Integer.MAX_VALUE;
                   }))
                   .toList(),
             idleTracker, memoryStore,
             curiosityGenerator.isResolvable() ? curiosityGenerator.get() : null,
             completionEvent::fire,
             intervalMinutes,
             significanceAccumulator.isResolvable() ? significanceAccumulator.get() : null,
             attentionAccumulator.isResolvable() ? attentionAccumulator.get() : null,
             maxStarvationIntervals);
        if (cognitiveJournal.isResolvable()) {
            this.cognitiveJournal = cognitiveJournal.get();
        }
        if (sessionPipelineInstance.isResolvable()) {
            this.sessionPipeline = sessionPipelineInstance.get();
        }
        if (pipelineProgressInstance.isResolvable()) {
            this.pipelineProgress = pipelineProgressInstance.get();
        }
    }

    ConsolidationScheduler(List<ConsolidationPhase> phases,
                           IdleTracker idleTracker,
                           CaseMemoryStore memoryStore,
                           CuriositySignalGenerator curiosityGenerator,
                           Consumer<ConsolidationCompleted> completionSink,
                           long intervalMinutes,
                           SignificanceAccumulator significanceAccumulator,
                           CognitiveAttentionAccumulator attentionAccumulator) {
        this(phases, idleTracker, memoryStore, curiosityGenerator, completionSink,
             intervalMinutes, significanceAccumulator, attentionAccumulator, 6);
    }

    ConsolidationScheduler(List<ConsolidationPhase> phases,
                           IdleTracker idleTracker,
                           CaseMemoryStore memoryStore,
                           CuriositySignalGenerator curiosityGenerator,
                           Consumer<ConsolidationCompleted> completionSink,
                           long intervalMinutes,
                           SignificanceAccumulator significanceAccumulator,
                           CognitiveAttentionAccumulator attentionAccumulator,
                           int maxStarvationIntervals) {
        this.phases = phases;
        this.idleTracker = idleTracker;
        this.memoryStore = memoryStore;
        this.curiosityGenerator = curiosityGenerator;
        this.completionSink = completionSink;
        this.intervalMinutes = intervalMinutes;
        this.significanceAccumulator = significanceAccumulator;
        this.attentionAccumulator = attentionAccumulator;
        this.maxStarvationIntervals = maxStarvationIntervals;
    }

    ConsolidationScheduler(List<ConsolidationPhase> phases,
                           IdleTracker idleTracker,
                           CaseMemoryStore memoryStore,
                           CuriositySignalGenerator curiosityGenerator) {
        this(phases, idleTracker, memoryStore, curiosityGenerator, e -> {}, 5, null, null, 6);
    }

    @PostConstruct
    void start() {
        seedTenantsFromStore();
        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "consolidation-scheduler");
            t.setDaemon(true);
            return t;
        });
        executor.scheduleAtFixedRate(this::tick, intervalMinutes, intervalMinutes, TimeUnit.MINUTES);
        LOG.info("Consolidation scheduler started: interval=" + intervalMinutes + "m");
    }

    @PreDestroy
    void stop() {
        if (executor != null) {
            executor.shutdown();
            try {
                if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
                    LOG.warning("Consolidation scheduler did not terminate within 30s");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    void tick() {
        try {
            if (!lock.tryLock()) {return;}
            try {
                if (knownTenants.isEmpty()) {return;}
                tickCount++;
                boolean idle = idleTracker.isIdle(Duration.ofMinutes(1));
                List<String> tenantsToRun;
                if (idle) {
                    tenantsToRun = List.copyOf(knownTenants);
                } else {
                    tenantsToRun = knownTenants.stream()
                            .filter(t -> tickCount - lastRunTick.getOrDefault(t, 0) >= maxStarvationIntervals)
                            .toList();
                    if (tenantsToRun.isEmpty()) {return;}
                }
                beginTickAllPhases(Set.copyOf(tenantsToRun));
                for (String tenantId : tenantsToRun) {
                    runPhases(tenantId);
                    lastRunTick.put(tenantId, tickCount);
                }
            } finally {
                lock.unlock();
            }
        } catch (Exception e) {
            LOG.log(Level.SEVERE, "Consolidation tick failed — scheduler will retry next interval", e);
        }
    }

    public void consolidateNow(String tenantId) {
        knownTenants.add(tenantId);
        if (executor != null) {
            executor.submit(() -> runConsolidation(tenantId));
        } else {
            runConsolidation(tenantId);
        }
    }

    public void registerTenant(String tenantId) {
        knownTenants.add(tenantId);
    }

    void onExperienceRecorded(@Observes io.casehub.neocortex.memory.experience.ExperienceRecorded event) {
        String tenantId = event.event().tenantId();
        if (tenantId != null) {
            knownTenants.add(tenantId);
        }
    }

    Set<String> knownTenants() {
        return Set.copyOf(knownTenants);
    }


    public void seedTenantsFromStore() {
        try {
            var tenants = memoryStore.discoverTenants(null, null);
            knownTenants.addAll(tenants);
            if (!tenants.isEmpty()) {
                LOG.info("Seeded " + tenants.size() + " tenant(s) from memory store");
            }
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Failed to seed tenants from memory store", e);
        }
    }


    private void runConsolidation(String tenantId) {
        if (!lock.tryLock()) {
            LOG.info("Consolidation already running — skipping on-demand request for " + tenantId);
            return;
        }
        try {
            tickCount++;
            beginTickAllPhases(Set.of(tenantId));
            runPhases(tenantId);
            lastRunTick.put(tenantId, tickCount);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Puts consolidation on {@code clock}: recorded phase times and journal timestamps come from
     * it, and it is passed to every phase ({@link ConsolidationPhase#setClock}), the curiosity
     * generator and the attention accumulator, so one call moves the whole consolidation
     * pipeline onto one clock. The idle check still asks {@link IdleTracker}, which reads the
     * system clock (module mindmap).
     */
    public void setClock(java.time.Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
        for (ConsolidationPhase phase : phases) {
            phase.setClock(clock);
        }
        if (curiosityGenerator != null) {curiosityGenerator.setClock(clock);}
        if (attentionAccumulator != null) {attentionAccumulator.setClock(clock);}
        if (idleTracker != null) {idleTracker.setClock(clock);}
    }

    public void setSessionPipeline(io.casehub.platform.agent.session.SessionPipeline pipeline) {
        this.sessionPipeline = pipeline;
    }

    public void setCognitiveJournal(io.casehub.neocortex.cognition.journal.CognitiveJournal journal) {
        this.cognitiveJournal = journal;
    }

    public void setPipelineProgress(io.casehub.neocortex.cognition.progress.PipelineProgress progress) {
        this.pipelineProgress = progress != null ? progress : io.casehub.neocortex.cognition.progress.PipelineProgress.NOOP;
    }


    public boolean hasSessionPipeline() {
        return this.sessionPipeline != null;
    }
public ConsolidationManifest manifest() {
        var phaseCapabilities = phases.stream()
                .map(p -> {
                    var cap = p.capability();
                    return new ConsolidationManifest.PhaseCapability(
                            p.name(), cap.requiredNodeKinds(), cap.producedTraits());
                })
                .toList();
        var hashInput = phases.stream()
                .map(p -> p.name() + ":" + p.capability().producedTraits())
                .collect(java.util.stream.Collectors.joining("|"));
        var hash = Integer.toHexString(hashInput.hashCode());
        return new ConsolidationManifest(phaseCapabilities, hash);
    }
public List<MissingCapability> validateCapabilities(String tenantId,
                                                        io.casehub.neocortex.mindmap.MindMapStore mindMapStore) {
        var allNodes = mindMapStore.search(
                io.casehub.neocortex.mindmap.MindMapQuery.of(tenantId, 5000));
        var presentTraits = allNodes.stream()
                .flatMap(n -> n.traits().stream())
                .collect(java.util.stream.Collectors.toSet());
        var missing = new java.util.ArrayList<MissingCapability>();
        for (var phase : phases) {
            for (var trait : phase.capability().producedTraits()) {
                if (!presentTraits.contains(trait)) {
                    missing.add(new MissingCapability(phase.name(), trait));
                }
            }
        }
        return List.copyOf(missing);
    }


    private void runPhases(String tenantId) {
        List<String>                priority     = subgraphPriority(tenantId);
        List<PhaseResult>           phaseResults = new ArrayList<>();
        List<AttentionSignal>       allSignals   = new ArrayList<>();
        List<ConsolidationArtifact> allArtifacts = new ArrayList<>();
        LOG.info("Consolidation tick: " + phases.size() + " phases for tenant " + tenantId);
        long tickStartNanos = System.nanoTime();
        var  clock          = this.clock;
        var  pipeline       = this.sessionPipeline;
        var  journal        = this.cognitiveJournal;
        var  progressRoot   = this.pipelineProgress;
        try (var consolidationScope = progressRoot.beginStage("consolidation",
                                                              "Consolidation tick " + tickCount, phases.size())) {
            int phaseIndex = 0;
            int succeeded  = 0;
            int failed     = 0;
            for (ConsolidationPhase phase : phases) {
                try (var phaseScope = consolidationScope.beginSubStage(phase.name(), phase.name(), 0)) {
                    phase.setProgressScope(phaseScope);
                    phase.setSessionPipeline(pipeline);
                    phase.setCognitiveJournal(journal);
                    Instant phaseStart      = clock.instant();
                    long    phaseStartNanos = System.nanoTime();
                    MutationContext.set("consolidation:" + phase.name());
                    MutationContext.setAgent("_system");
                    try {
                        LOG.info("Phase START: " + phase.name() + " [tenant=" + tenantId + "]");
                        phase.run(tenantId, priority);
                        var phaseSignals   = phase.signals();
                        var phaseArtifacts = phase.artifacts();
                        allSignals.addAll(phaseSignals);
                        allArtifacts.addAll(phaseArtifacts);
                        long elapsed = (System.nanoTime() - phaseStartNanos) / 1_000_000L;
                        phaseResults.add(new PhaseResult(phase.name(), phaseStart, clock.instant(), true, null));
                        try {
                            journal.record(new io.casehub.neocortex.cognition.journal.CognitiveEntry.Consolidated(
                                    tenantId, "_system",
                                    io.casehub.neocortex.cognition.journal.EventRef.consolidation(
                                            io.casehub.neocortex.cognition.journal.EventRef.tick(tickCount)),
                                    clock.instant(), phase.inputNodeCount(), phase.outputNodeCount(),
                                    elapsed, phase.name()));
                        } catch (Exception je) {
                            LOG.log(Level.WARNING, "Journal record failed for phase " + phase.name(), je);
                        }
                        LOG.info("Phase END: " + phase.name() + " [" + elapsed + "ms, tenant=" + tenantId + "]");
                        succeeded++;
                    } catch (Exception e) {
                        phaseResults.add(new PhaseResult(phase.name(), phaseStart, clock.instant(), false, e.getMessage()));
                        LOG.log(Level.WARNING, "Phase " + phase.name()
                                               + " failed for tenant " + tenantId, e);
                        failed++;
                    } finally {
                        MutationContext.clear();
                    }
                }
                phaseIndex++;
                consolidationScope.item(phaseIndex, succeeded, failed, phase.name());
            }
        }
        long tickElapsed = (System.nanoTime() - tickStartNanos) / 1_000_000L;
        LOG.info("Consolidation tick complete: " + tickElapsed + "ms total [tenant=" + tenantId + "]");
        if (attentionAccumulator != null && !allSignals.isEmpty()) {
            refreshUrgencyP75(allSignals);
            attentionAccumulator.addSignals(allSignals);
        }
        completionSink.accept(new ConsolidationCompleted(tenantId, phaseResults, allArtifacts));
    }

    private void refreshUrgencyP75(List<AttentionSignal> signals) {
        var byKey      = new java.util.HashMap<String, List<Double>>();
        var keyTenants = new java.util.HashMap<String, String>();
        for (var signal : signals) {
            if (signal.category() == SignalCategory.URGENCY_SPIKE && signal.principalId() != null) {
                String key = signal.principalId() + "::" + signal.tenantId();
                byKey.computeIfAbsent(key, k -> new ArrayList<>())
                     .add(signal.significance());
                keyTenants.put(key, signal.tenantId());
            }
        }
        for (var entry : byKey.entrySet()) {
            double[] values      = entry.getValue().stream().mapToDouble(Double::doubleValue).toArray();
            double   p75         = FeatureStatistics.compute(values).p75();
            String   key         = entry.getKey();
            String   principalId = key.substring(0, key.indexOf("::"));
            String   tenantId    = keyTenants.get(key);
            attentionAccumulator.updateUrgencyP75(principalId, tenantId, p75);
        }
    }


    private void beginTickAllPhases(Set<String> tenantsToRun) {
        if (significanceAccumulator != null) {
            significanceAccumulator.swapAndReset(tenantsToRun);
        }
        for (ConsolidationPhase phase : phases) {
            phase.beginTick();
        }
    }

    private List<String> subgraphPriority(String tenantId) {
        if (curiosityGenerator == null) return List.of();
        return curiosityGenerator.computeSignals(tenantId, Set.of()).stream()
            .map(CuriositySignal::targetSubgraphType)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
    }
}
