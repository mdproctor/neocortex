package io.casehub.neocortex.cognition.psyche;

import io.casehub.neocortex.cognitive.world.Snapshottable;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The world-level completeness guard, the counterpart of {@code AgentSnapshotTest}'s guard for the
 * pipeline's in-memory state. Every field of the world's stateful classes that can hold state
 * between ticks (a collection, a map, an atomic counter or adder, or any non-final field) must be
 * classified: <b>saved</b> in the class's {@link Snapshottable} snapshot (or in the agent snapshot or
 * the world's core counters), <b>derived</b> (recomputed before it is read, with the reason),
 * <b>wiring</b> (configuration, collaborators, clocks, id sources, locks), or <b>not saved</b> (with
 * the reason). A new field fails here until it is classified, and a class whose state is saved must
 * implement {@code Snapshottable}.
 */
class PsycheSnapshotCompletenessTest {

    static final List<Class<?>> SNAPSHOTTABLE = List.of(
            io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore.class,
            io.casehub.neocortex.memory.inmem.InMemoryMemoryStore.class,
            io.casehub.neocortex.memory.cbr.inmem.InMemoryCbrRecordStore.class,
            io.casehub.neocortex.caps.engine.VolatileCapsEngine.class,
            io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults.class,
            io.casehub.neocortex.cognition.memory.MemoryHygieneOrchestratorImpl.class,
            io.casehub.neocortex.mindmap.intelligence.consolidation.BehavioralSynthesisPhase.class,
            io.casehub.neocortex.mindmap.intelligence.consolidation.RetrievalAccessTracker.class,
            io.casehub.neocortex.mindmap.intelligence.consolidation.SignificanceAccumulator.class,
            io.casehub.neocortex.mindmap.intelligence.consolidation.CognitiveAttentionAccumulator.class,
            io.casehub.neocortex.mindmap.intelligence.consolidation.ConsolidationScheduler.class,
            io.casehub.neocortex.mindmap.runtime.IdleTracker.class);

    /** Stateful world classes that are not snapshottable themselves: their state is saved elsewhere or derived. */
    static final List<Class<?>> OTHER = List.of(
            io.casehub.neocortex.mindmap.intelligence.consolidation.ExperienceConsolidationPhase.class,
            io.casehub.neocortex.mindmap.intelligence.consolidation.RecurringThoughtPhase.class,
            io.casehub.neocortex.social.inference.InMemorySocialInference.class,
            io.casehub.neocortex.cognition.core.CognitionCore.class);

    static final Set<String> SAVED = Set.of(
            "InMemoryMindMapStore.nodes", "InMemoryMindMapStore.subgraphs", "InMemoryMindMapStore.aliasesByTenant",
            "InMemoryMindMapStore.canonicalEdgeTypes", "InMemoryMindMapStore.edgeTypeDefinitions",
            "InMemoryMindMapStore.edges", "InMemoryMindMapStore.ids",
            "InMemoryMemoryStore.store", "InMemoryMemoryStore.supersession", "InMemoryMemoryStore.ids",
            "InMemoryCbrRecordStore.schemas", "InMemoryCbrRecordStore.cases", "InMemoryCbrRecordStore.ids",
            "VolatileCapsEngine.states",
            "EffectiveCognitiveDefaults.slots",
            "MemoryHygieneOrchestratorImpl.gapStates",
            "BehavioralSynthesisPhase.lastSettlingResults", "BehavioralSynthesisPhase.lastInputActivations",
            "RetrievalAccessTracker.state",
            "SignificanceAccumulator.perTenant", "SignificanceAccumulator.triggered",
            "CognitiveAttentionAccumulator.perPrincipal", "CognitiveAttentionAccumulator.padCache",
            "ConsolidationScheduler.tickCount", "ConsolidationScheduler.knownTenants", "ConsolidationScheduler.lastRunTick",
            "IdleTracker.lastWrite",
            // Saved in the agent snapshot (SocialBeliefs.Saved holds each registered agent's mind).
            "InMemorySocialInference.minds",
            // Saved in the world's core counters.
            "CognitionCore.tickCounter", "CognitionCore.idSource");

    static final Map<String, String> DERIVED = Map.ofEntries(
            Map.entry("EffectiveCognitiveDefaults.baseVersions", "version counters; restore re-derives every slot from the saved base views"),
            Map.entry("ExperienceConsolidationPhase.pendingSignals", "filled by a pass and drained by the scheduler after it; empty between passes, which is when a save point is taken"),
            Map.entry("ExperienceConsolidationPhase.mentionCache", "counted from the stored experiences at the start of each pass and emptied at its end, also when the pass fails"),
            Map.entry("RecurringThoughtPhase.cache", "recomputed for every agent at the start of each pass, before the phases after it read it"),
            Map.entry("RecurringThoughtPhase.pendingSignals", "filled by a pass and drained after it"),
            Map.entry("RecurringThoughtPhase.pendingArtifacts", "filled by a pass and drained after it"),
            Map.entry("BehavioralSynthesisPhase.lastNodesAdded", "per-pass outcome counter, zeroed at the start of each pass"),
            Map.entry("BehavioralSynthesisPhase.lastNodesUpdated", "per-pass outcome counter, zeroed at the start of each pass"),
            Map.entry("BehavioralSynthesisPhase.lastEdgesAdded", "per-pass outcome counter, zeroed at the start of each pass"),
            Map.entry("ExperienceConsolidationPhase.lastNodesAdded", "per-pass outcome counter, zeroed at the start of each pass"),
            Map.entry("ExperienceConsolidationPhase.lastNodesUpdated", "per-pass outcome counter, zeroed at the start of each pass"),
            Map.entry("ExperienceConsolidationPhase.lastEdgesAdded", "per-pass outcome counter, zeroed at the start of each pass"));

    static final Map<String, String> NOT_SAVED = Map.ofEntries(
            Map.entry("CognitionCore.moodSuccess", "metrics counter"), Map.entry("CognitionCore.moodSkipped", "metrics counter"),
            Map.entry("CognitionCore.moodFallback", "metrics counter"), Map.entry("CognitionCore.moodError", "metrics counter"),
            Map.entry("CognitionCore.bdiSuccess", "metrics counter"), Map.entry("CognitionCore.bdiFallback", "metrics counter"),
            Map.entry("CognitionCore.bdiSkipped", "metrics counter"),
            Map.entry("SignificanceAccumulator.suspended", "operational switch the host sets, not world state"),
            Map.entry("ConsolidationScheduler.executor", "the background thread; a simulated world drives the phases itself"),
            Map.entry("ConsolidationScheduler.sessionPipeline", "wiring set after construction"),
            Map.entry("ConsolidationScheduler.cognitiveJournal", "wiring set after construction"),
            Map.entry("ConsolidationScheduler.pipelineProgress", "wiring set after construction"),
            Map.entry("BehavioralSynthesisPhase.progressScope", "wiring set by the scheduler for progress reporting"),
            Map.entry("ExperienceConsolidationPhase.progressScope", "wiring set by the scheduler for progress reporting"));

    /** Collections and settable fields that are configuration or collaborators, set when the world is built. */
    static final Map<String, String> CONFIGURATION = Map.ofEntries(
            Map.entry("BehavioralSynthesisPhase.pid5FacetSet", "the facet names the phase reads, from configuration"),
            Map.entry("BehavioralSynthesisPhase.cautionFloor", "CBR outcome feedback floor, from BehavioralSynthesisCdiConfig"),
            Map.entry("BehavioralSynthesisPhase.outcomeEmaRetention", "CBR outcome EMA retention rate, from BehavioralSynthesisCdiConfig"),
            Map.entry("BehavioralSynthesisPhase.outcomeFeedbackEnabled", "CBR outcome feedback toggle, from BehavioralSynthesisCdiConfig"),
            Map.entry("ConsolidationScheduler.phases", "the phases it runs"),
            Map.entry("EffectiveCognitiveDefaults.derivationObserverFactory", "an observability hook"),
            Map.entry("MemoryHygieneOrchestratorImpl.caseTypes", "the case types it maintains, from configuration"),
            Map.entry("MemoryHygieneOrchestratorImpl.cbrReaders", "the readers of CBR records it respects, given at construction"));

    /** Fields that are configuration, collaborators, clocks or locks: not state. */
    static boolean wiring(Field f) {
        var t = f.getType();
        return t == java.time.Clock.class || t == java.util.concurrent.locks.ReentrantLock.class
               || f.getName().equals("tickLocks") || f.getName().equals("lock");
    }

    static boolean holdsState(Field f) {
        if (Modifier.isStatic(f.getModifiers())) {return false;}
        var t = f.getType();
        if (Map.class.isAssignableFrom(t) || Collection.class.isAssignableFrom(t) || t.isArray()) {return true;}
        if (t.getName().startsWith("java.util.concurrent.atomic.")) {return true;}
        if (t == io.casehub.neocortex.cognitive.world.IdSource.class) {return true;}
        return !Modifier.isFinal(f.getModifiers());
    }

    @Test
    void everyStatefulFieldOfTheWorldIsSavedDerivedOrListed() {
        var unaccounted = new TreeSet<String>();
        for (var type : concat(SNAPSHOTTABLE, OTHER)) {
            for (Field f : type.getDeclaredFields()) {
                if (!holdsState(f) || wiring(f)) {continue;}
                if (type == io.casehub.neocortex.cognition.core.CognitionCore.class
                    && !f.getType().getName().startsWith("java.util.concurrent.atomic.")
                    && f.getType() != io.casehub.neocortex.cognitive.world.IdSource.class) {
                    continue; // the core's maps and sets are classified by AgentSnapshotTest; its other fields are wiring
                }
                String name = type.getSimpleName() + "." + f.getName();
                if (!SAVED.contains(name) && !DERIVED.containsKey(name) && !NOT_SAVED.containsKey(name)
                    && !CONFIGURATION.containsKey(name)) {
                    unaccounted.add(name + " : " + f.getType().getSimpleName());
                }
            }
        }
        assertThat(unaccounted).as("world state neither saved, derived nor listed as not saved").isEmpty();
        assertThat(DERIVED.values()).allMatch(r -> !r.isBlank());
        assertThat(NOT_SAVED.values()).allMatch(r -> !r.isBlank());
    }

    @Test
    void aClassWhoseStateIsSavedImplementsSnapshottable() {
        for (var type : SNAPSHOTTABLE) {
            assertThat(Snapshottable.class.isAssignableFrom(type)).as(type.getName()).isTrue();
        }
    }

    @Test
    void theClassificationNamesOnlyFieldsThatExist() {
        var names = new TreeSet<String>();
        for (var type : concat(SNAPSHOTTABLE, OTHER)) {
            for (Field f : type.getDeclaredFields()) {names.add(type.getSimpleName() + "." + f.getName());}
        }
        var listed = new TreeSet<String>(SAVED);
        listed.addAll(DERIVED.keySet());
        listed.addAll(NOT_SAVED.keySet());
        listed.addAll(CONFIGURATION.keySet());
        listed.removeAll(names);
        assertThat(listed).as("classified fields that no longer exist").isEmpty();
    }

    static List<Class<?>> concat(List<Class<?>> a, List<Class<?>> b) {
        var out = new java.util.ArrayList<Class<?>>(a);
        out.addAll(b);
        return out;
    }
}
