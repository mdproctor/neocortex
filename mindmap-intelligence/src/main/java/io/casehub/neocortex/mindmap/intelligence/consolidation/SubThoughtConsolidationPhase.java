package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.memory.MemoryScanRequest;
import io.casehub.neocortex.memory.experience.ExperienceAttributeKeys;
import io.casehub.neocortex.memory.experience.ExperienceEvents;
import io.casehub.neocortex.memory.experience.SubThoughtAttributeKeys;
import io.casehub.neocortex.mindmap.AttentionSignal;
import io.casehub.neocortex.mindmap.ConsolidationTraits;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.NodeRef;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.SignalCategory;
import io.casehub.neocortex.mindmap.SubThoughtRef;
import io.casehub.neocortex.mindmap.TranscriptRef;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.intelligence.SubgraphUtils;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;

@ApplicationScoped
@Priority(60)
public class SubThoughtConsolidationPhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(SubThoughtConsolidationPhase.class.getName());
    private static final int DEFAULT_THRESHOLD = 3;
    private static final int DEFAULT_CONCERN_THRESHOLD = 3;
    private static final int MAX_PER_PASS = 50;
    private static final String SENTINEL_NAME = "_sub-thought-consolidation-cursor";
    private static final String CURSOR_PROPERTY = "graduation-cursor";
    private static final String ACCUM_PREFIX = "accum.";
    private static final String PERSISTED_SOURCE = "persisted";
    private static final Set<String> NEGATIVE_TYPES = Set.of("concern", "evaluative");
    private static final Set<String> POSITIVE_TYPES = Set.of("affect-observation");

    private final CaseMemoryStore memoryStore;
    private final MindMapStore mindMapStore;
    private final int graduationThreshold;
    private final int concernThreshold;
    private final List<AttentionSignal> pendingSignals = new ArrayList<>();
    private volatile io.casehub.neocortex.cognition.progress.ProgressScope progressScope;
    private final List<String> unresolvedIntentions = new ArrayList<>();
    private final Map<String, List<String>> unresolvedIntentionsByAgent = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Boolean> lastAffectPolarity = new HashMap<>();
    private int lastNodesAdded, lastEdgesAdded;

    @Inject
    public SubThoughtConsolidationPhase(Instance<CaseMemoryStore> memoryStore,
                                        Instance<MindMapStore> mindMapStore) {
        this.memoryStore = memoryStore.isResolvable() ? memoryStore.get() : null;
        this.mindMapStore = mindMapStore.isResolvable() ? mindMapStore.get() : null;
        this.graduationThreshold = DEFAULT_THRESHOLD;
        this.concernThreshold = DEFAULT_CONCERN_THRESHOLD;
    }

    SubThoughtConsolidationPhase(CaseMemoryStore memoryStore,
                                 MindMapStore mindMapStore,
                                 int graduationThreshold) {
        this.memoryStore = memoryStore;
        this.mindMapStore = mindMapStore;
        this.graduationThreshold = graduationThreshold;
        this.concernThreshold = DEFAULT_CONCERN_THRESHOLD;
    }

    private volatile java.time.Clock clock = java.time.Clock.systemUTC();

    /** Clock used for every time-dependent decision; replace it to replay deterministically. */
    @Override
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void setProgressScope(io.casehub.neocortex.cognition.progress.ProgressScope scope) {
        this.progressScope = scope;
    }

    @Override
    public String name() { return "sub-thought-graduation"; }

    @Override
    public void beginTick() {
        pendingSignals.clear();
        unresolvedIntentions.clear();
        unresolvedIntentionsByAgent.clear();
        lastNodesAdded = lastEdgesAdded = 0;
    }

    @Override
    public PhaseOutcome runWithOutcome(String tenantId, List<String> subgraphPriority) {
        run(tenantId, subgraphPriority);
        return new PhaseOutcome(lastNodesAdded, 0, lastEdgesAdded, 0, 0);
    }

    @Override
    public List<AttentionSignal> signals() {
        var result = List.copyOf(pendingSignals);
        pendingSignals.clear();
        return result;
    }

    public List<String> unresolvedIntentions() { return List.copyOf(unresolvedIntentions); }

    /** Entities one agent holds an unresolved intention about. Never read another agent's. */
    public List<String> unresolvedIntentionsOf(String agentId) {
        return List.copyOf(unresolvedIntentionsByAgent.getOrDefault(agentId, List.of()));
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        if (memoryStore == null || mindMapStore == null) return;

        var scope = progressScope != null ? progressScope
                : io.casehub.neocortex.cognition.progress.ProgressScope.NOOP;

        String cursor = loadCursor(tenantId);

        List<Memory> memories;
        try (var scan = scope.beginSubStage("scan", "Scanning experience memories", 0)) {
            memories = memoryStore.scan(
                new MemoryScanRequest(tenantId, ExperienceEvents.DOMAIN.name(),
                    null, null, MAX_PER_PASS, cursor));
            scan.item(1, memories.size(), 0, "found " + memories.size() + " memories");
        }

        if (memories.isEmpty()) return;

        Map<String, String> transcriptRefs = new HashMap<>();
        for (Memory m : memories) {
            String ref = m.attributes().get(ExperienceAttributeKeys.TRANSCRIPT_REF);
            if (ref != null && !ref.isBlank()) {
                transcriptRefs.put(m.memoryId(), ref);
            }
        }

        Map<EntityTypePair, List<SubThoughtSource>> accumulation = loadAccumulation(tenantId);
        String lastProcessedId = cursor;

        for (Memory memory : memories) {
            String countStr = memory.attributes().get(SubThoughtAttributeKeys.COUNT);
            if (countStr == null) { lastProcessedId = memory.memoryId(); continue; }
            if ("biographical-import".equals(memory.attributes().get("provenance"))) {
                lastProcessedId = memory.memoryId();
                continue;
            }

            int count;
            try { count = Integer.parseInt(countStr); } catch (NumberFormatException e) {
                lastProcessedId = memory.memoryId();
                continue;
            }
            for (int i = 0; i < count; i++) {
                if ("true".equals(memory.attributes().get(SubThoughtAttributeKeys.graduated(i)))) continue;

                String entity = memory.attributes().get(SubThoughtAttributeKeys.entity(i));
                String type = memory.attributes().get(SubThoughtAttributeKeys.type(i));
                if (entity == null || type == null) continue;

                String owner = ExperienceOwner.of(memory);
                if (owner == null) continue;
                var key = new EntityTypePair(owner, entity, type);
                accumulation.computeIfAbsent(key, k -> new ArrayList<>())
                    .add(new SubThoughtSource(memory.memoryId(), i));
            }
            lastProcessedId = memory.memoryId();
        }

        detectConcernEscalation(accumulation, tenantId);
        detectUnresolvedIntentions(accumulation);
        for (String agent : accumulation.keySet().stream().map(EntityTypePair::agent).distinct().sorted().toList()) {
            var entityTypes = buildEntityTypeIndex(accumulation, agent);
            detectContradictions(entityTypes, tenantId, agent);
            detectAffectPolarityShifts(entityTypes, tenantId, agent);
        }

        try (var grad = scope.beginSubStage("graduate", "Graduating sub-thoughts", accumulation.size())) {
            var graduated = new ArrayList<EntityTypePair>();
            var graduatedNodeIds = new HashMap<EntityTypePair, String>();
            int processed = 0;
            for (var entry : accumulation.entrySet()) {
                processed++;
                if (entry.getValue().size() >= graduationThreshold) {
                    String nodeId = graduateSubThought(entry.getKey(), entry.getValue(), tenantId, transcriptRefs);
                    graduated.add(entry.getKey());
                    if (nodeId != null) graduatedNodeIds.put(entry.getKey(), nodeId);
                }
            }
            graduated.forEach(accumulation::remove);

            linkCausalChains(graduatedNodeIds, tenantId);
            grad.item(processed, graduatedNodeIds.size(), 0,
                    "graduated " + graduatedNodeIds.size() + " sub-thoughts");
        }

        saveCursor(tenantId, lastProcessedId);
        saveAccumulation(tenantId, accumulation);
    }

    private void detectConcernEscalation(Map<EntityTypePair, List<SubThoughtSource>> accumulation,
                                          String tenantId) {
        for (var entry : accumulation.entrySet()) {
            if (!"concern".equals(entry.getKey().type())) continue;
            if (entry.getValue().size() >= concernThreshold) {
                pendingSignals.add(new AttentionSignal(
                    entry.getKey().agent(), tenantId, SignalCategory.URGENCY_SPIKE,
                    null, entry.getKey().entity(),
                    Math.min(1.0, entry.getValue().size() * 0.2),
                    "Concern about " + entry.getKey().entity() + " escalating (" + entry.getValue().size() + " instances)"));
            }
        }
    }

    private Map<String, Set<String>> buildEntityTypeIndex(Map<EntityTypePair, List<SubThoughtSource>> accumulation,
                                                           String agent) {
        var index = new HashMap<String, Set<String>>();
        for (var key : accumulation.keySet()) {
            if (!agent.equals(key.agent())) continue;
            index.computeIfAbsent(key.entity(), k -> new HashSet<>()).add(key.type());
        }
        return index;
    }

    private void detectContradictions(Map<String, Set<String>> entityTypes, String tenantId, String agent) {
        for (var entry : entityTypes.entrySet()) {
            boolean hasPositive = entry.getValue().stream().anyMatch(POSITIVE_TYPES::contains);
            boolean hasNegative = entry.getValue().stream().anyMatch(NEGATIVE_TYPES::contains);
            if (hasPositive && hasNegative) {
                pendingSignals.add(new AttentionSignal(
                    agent, tenantId, SignalCategory.MERGE_CANDIDATE,
                    null, entry.getKey(), 0.6,
                    "Contradictory sub-thoughts about " + entry.getKey() + " — positive and negative signals coexist"));
            }
        }
    }

    private void detectUnresolvedIntentions(Map<EntityTypePair, List<SubThoughtSource>> accumulation) {
        for (var entry : accumulation.entrySet()) {
            if ("intention".equals(entry.getKey().type()) && entry.getValue().size() >= 2) {
                unresolvedIntentions.add(entry.getKey().entity());
                unresolvedIntentionsByAgent.computeIfAbsent(entry.getKey().agent(), k -> new ArrayList<>())
                                           .add(entry.getKey().entity());
            }
        }
    }

    private void detectAffectPolarityShifts(Map<String, Set<String>> entityTypes, String tenantId, String agent) {
        for (var entry : entityTypes.entrySet()) {
            boolean hasPositive = entry.getValue().stream().anyMatch(POSITIVE_TYPES::contains);
            boolean hasNegative = entry.getValue().stream().anyMatch(NEGATIVE_TYPES::contains);
            if (!hasPositive && !hasNegative) continue;

            boolean currentPolarity = hasPositive && !hasNegative;
            String polarityKey = tenantId + ":" + agent + ":" + entry.getKey();
            Boolean previousPolarity = lastAffectPolarity.get(polarityKey);

            if (previousPolarity != null && previousPolarity != currentPolarity) {
                String direction = currentPolarity ? "negative → positive" : "positive → negative";
                pendingSignals.add(new AttentionSignal(
                    agent, tenantId, SignalCategory.AFFECT_CHANGE,
                    null, entry.getKey(), 0.7,
                    "Affect polarity shift for " + entry.getKey() + ": " + direction));
            }
            lastAffectPolarity.put(polarityKey, currentPolarity);
        }
    }

    private String graduateSubThought(EntityTypePair pair, List<SubThoughtSource> sources,
                                      String tenantId, Map<String, String> transcriptRefs) {
        // The agent's own cognitive subgraph, the one ExperienceConsolidationPhase graduates into.
        String subgraphId = SubgraphUtils.ensureNamedSubgraph(
                mindMapStore, "cognitive-" + pair.agent(), SubgraphTypes.COGNITIVE, tenantId);

        // Sources restored from the persisted accumulation carry only a count, not a memory id.
        Set<NodeRef> refs = new HashSet<>();
        for (var source : sources) {
            if (PERSISTED_SOURCE.equals(source.memoryId())) {continue;}
            refs.add(SubThoughtRef.of(source.memoryId(), source.subThoughtIndex()));
        }

        for (var source : sources) {
            if (PERSISTED_SOURCE.equals(source.memoryId())) {continue;}
            String tRef = transcriptRefs.get(source.memoryId());
            if (tRef != null) {
                refs.add(TranscriptRef.of(tRef));
                break;
            }
        }

        String nodeId = mindMapStore.addNode(
                NodeInput.of(entityDisplayName(pair.entity(), tenantId) + " — " + pair.type(), subgraphId)
                         .withConfidence(Confidence.inferred(0.7, clock.instant()))
                         .withProvenance("sub-thought-graduation")
                         .withTraits(Set.of(ConsolidationTraits.GRADUATED_SUB_THOUGHT))
                         .withRefs(refs)
                         .withPrincipalId(io.casehub.platform.api.identity.PrincipalId.agent(pair.agent()))
                         .withProperties(Map.of(
                                 "cognitiveKind", pair.type(),
                                 io.casehub.neocortex.cognitive.AgentVisibility.AGENT_ID, pair.agent(),
                                 "source-count", String.valueOf(sources.size()))),
                tenantId);
        lastNodesAdded++;

        for (var source : sources) {
            try {
                memoryStore.enrichAttributes(source.memoryId(),
                                             Map.of(SubThoughtAttributeKeys.graduated(source.subThoughtIndex()), "true"),
                                             tenantId);
            } catch (Exception e) {
                LOG.warning("Could not mark sub-thought graduated: " + source.memoryId()
                            + "#" + source.subThoughtIndex());
            }
        }
        return nodeId;
    }

    /** Entities are node ids when they come from a surface-form trie; show the node name. */
    private String entityDisplayName(String entity, String tenantId) {
        try {
            MindMapNode node = mindMapStore.getNode(entity, tenantId);
            if (node != null && node.name() != null && !node.name().isBlank()) return node.name();
        } catch (Exception ignored) {
            // not a node id
        }
        return entity;
    }

    private void linkCausalChains(Map<EntityTypePair, String> graduatedNodeIds, String tenantId) {
        // Only one agent's own causal inferences are chained; never an edge between two agents' nodes.
        for (String agent : graduatedNodeIds.keySet().stream().map(EntityTypePair::agent).distinct().sorted().toList()) {
            var causalEntries = graduatedNodeIds.entrySet().stream()
                .filter(e -> agent.equals(e.getKey().agent()))
                .filter(e -> "causal-inference".equals(e.getKey().type()))
                .toList();
            for (int i = 0; i < causalEntries.size() - 1; i++) {
                mindMapStore.addEdge(
                    EdgeInput.of(causalEntries.get(i).getValue(), causalEntries.get(i + 1).getValue(), "causal-link")
                        .withProvenance("sub-thought-graduation"),
                    tenantId);
                lastEdgesAdded++;
            }
        }
    }

    /**
     * The last experience memory id sub-thought consolidation has read in {@code tenantId}; every experience after it
     * is still to be read. Null before the first pass.
     */
    public static @org.jspecify.annotations.Nullable String cursor(MindMapStore store, String tenantId) {
        return store.search(MindMapQuery.of(tenantId, 100).withType(SubgraphTypes.TYPE_SYSTEM)).stream()
                    .filter(n -> SENTINEL_NAME.equals(n.name()))
                    .findFirst()
                    .flatMap(n -> n.property(CURSOR_PROPERTY))
                    .orElse(null);
    }

    private String loadCursor(String tenantId) {
        return findSentinelNode(tenantId)
            .flatMap(n -> n.property(CURSOR_PROPERTY))
            .orElse(null);
    }

    private void saveCursor(String tenantId, String memoryId) {
        if (memoryId == null) return;
        Optional<MindMapNode> sentinel = findSentinelNode(tenantId);
        if (sentinel.isPresent()) {
            mindMapStore.updateNode(sentinel.get().id(),
                NodeUpdate.empty().withPropertiesToSet(Map.of(CURSOR_PROPERTY, memoryId)),
                tenantId);
        } else {
            String sgId = SubgraphUtils.ensureSubgraph(
                mindMapStore, "Type System", SubgraphTypes.TYPE_SYSTEM, tenantId);
            mindMapStore.addNode(
                NodeInput.of(SENTINEL_NAME, sgId)
                    .withProperties(Map.of(CURSOR_PROPERTY, memoryId))
                    .withProvenance("sub-thought-graduation"),
                tenantId);
        }
    }

    private Map<EntityTypePair, List<SubThoughtSource>> loadAccumulation(String tenantId) {
        var result = new HashMap<EntityTypePair, List<SubThoughtSource>>();
        findSentinelNode(tenantId).ifPresent(sentinel ->
            sentinel.properties().forEach((key, value) -> {
                if (!key.startsWith(ACCUM_PREFIX)) return;
                // "<agent>|<entity>:<type>". A count saved before counts were kept per agent has no
                // agent part and is dropped: nobody can say whose sub-thoughts it counted.
                String rest = key.substring(ACCUM_PREFIX.length());
                int bar = rest.indexOf(AGENT_SEPARATOR);
                if (bar <= 0) return;
                String agent = rest.substring(0, bar);
                String pairKey = rest.substring(bar + 1);
                int sep = pairKey.indexOf(':');
                if (sep <= 0) return;
                var pair = new EntityTypePair(agent, pairKey.substring(0, sep), pairKey.substring(sep + 1));
                int count;
                try { count = Integer.parseInt(value); } catch (NumberFormatException e) { return; }
                var sources = new ArrayList<SubThoughtSource>();
                for (int i = 0; i < count; i++) {
                    sources.add(new SubThoughtSource(PERSISTED_SOURCE, i));
                }
                result.put(pair, sources);
            }));
        return result;
    }

    private void saveAccumulation(String tenantId,
                                   Map<EntityTypePair, List<SubThoughtSource>> accumulation) {
        var sentinel = findSentinelNode(tenantId);
        if (sentinel.isEmpty()) return;

        var currentKeys = new HashSet<String>();
        var props = new HashMap<String, String>();
        for (var entry : accumulation.entrySet()) {
            String key = ACCUM_PREFIX + entry.getKey().agent() + AGENT_SEPARATOR
                         + entry.getKey().entity() + ":" + entry.getKey().type();
            props.put(key, String.valueOf(entry.getValue().size()));
            currentKeys.add(key);
        }

        var existingAccumKeys = new HashSet<String>();
        sentinel.get().properties().keySet().stream()
            .filter(k -> k.startsWith(ACCUM_PREFIX))
            .forEach(existingAccumKeys::add);

        var staleKeys = new HashSet<>(existingAccumKeys);
        staleKeys.removeAll(currentKeys);

        var update = NodeUpdate.empty();
        if (!props.isEmpty()) update = update.withPropertiesToSet(props);
        if (!staleKeys.isEmpty()) update = update.withPropertiesToRemove(staleKeys);
        if (!props.isEmpty() || !staleKeys.isEmpty()) {
            mindMapStore.updateNode(sentinel.get().id(), update, tenantId);
        }
    }

    private Optional<MindMapNode> findSentinelNode(String tenantId) {
        return mindMapStore.search(
                MindMapQuery.of(tenantId, 100).withType(SubgraphTypes.TYPE_SYSTEM))
            .stream()
            .filter(n -> SENTINEL_NAME.equals(n.name()))
            .findFirst();
    }

    /** Engineering choice: separates the agent id from the entity in a persisted accumulation key. */
    private static final char AGENT_SEPARATOR = '|';

    /** One agent's sub-thoughts of one type about one entity. */
    record EntityTypePair(String agent, String entity, String type) {}
    record SubThoughtSource(String memoryId, int subThoughtIndex) {}
}
