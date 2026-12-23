package io.casehub.neocortex.mindmap.intelligence.consolidation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.cognitive.index.EffectiveCognitiveDefaults;
import io.casehub.neocortex.cognitive.index.GraphStructureDefaults;
import io.casehub.neocortex.inference.DenseEmbedder;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.memory.MemoryScanRequest;
import io.casehub.neocortex.mindmap.ConsolidationTraits;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapConfidenceDefaults;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.MindMapSubgraph;
import io.casehub.neocortex.mindmap.intelligence.ParsedRelationship;
import io.casehub.platform.agent.AgentEvent;
import io.casehub.platform.agent.AgentSession;
import io.casehub.platform.agent.session.ParallelLlmExecutor;
import io.casehub.platform.agent.session.SessionPipeline;
import io.quarkus.arc.properties.IfBuildProperty;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

@ApplicationScoped
@IfBuildProperty(name = "casehub.mindmap.consolidation.edge-inference.enabled",
                 stringValue = "true", enableIfMissing = false)
@Priority(130)
public class EdgeInferencePhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(EdgeInferencePhase.class.getName());
    private static final ObjectMapper JSON = new ObjectMapper();

    static final String SYSTEM_PROMPT = """
        You are a knowledge graph edge inference agent. Given pairs of entities \
        and the context where they co-occur, determine if a relationship exists.

        For each pair with a relationship, produce an edge. Skip pairs with no relationship.

        Relationship vocabulary: child-of, sibling-of, parent-of, married-to, \
        treated-by, taught-by, championed, collaborated-with, pursues, enables, \
        blocks, requires, contributes-to, lives-at, located-in, at, inspired-by, \
        created-by, depicted-in, embodies, exemplifies, contradicts, influenced-by, \
        participated, preceded-by, concurrent-with, caused-by, resulted-in, motivated-by

        Respond with JSON only: \
        {"relationships": [{"source": "...", "target": "...", "type": "...", "confidence": "INFERRED"}]}""";

    final MindMapStore mindMapStore;
    final CaseMemoryStore memoryStore;
    final DenseEmbedder denseEmbedder;
    final int degreeThreshold;
    final int maxCandidates;
    final boolean embeddingEnabled;
    final double embeddingSimilarityThreshold;
    private volatile SessionPipeline sessionPipeline;
    private volatile EffectiveCognitiveDefaults effectiveDefaults;
    private volatile io.casehub.neocortex.cognition.progress.ProgressScope progressScope;

    @Inject
    public EdgeInferencePhase(MindMapStore mindMapStore,
                              Instance<CaseMemoryStore> memoryStoreInstance,
                              Instance<DenseEmbedder> denseEmbedderInstance,
                              Instance<EdgeInferenceConfig> configInstance,
                              Instance<EffectiveCognitiveDefaults> effectiveDefaultsInstance) {
        this(mindMapStore, memoryStoreInstance, denseEmbedderInstance, configInstance);
        this.effectiveDefaults = effectiveDefaultsInstance.isResolvable() ? effectiveDefaultsInstance.get() : null;
    }

    public EdgeInferencePhase(MindMapStore mindMapStore,
                              Instance<CaseMemoryStore> memoryStoreInstance,
                              Instance<DenseEmbedder> denseEmbedderInstance,
                              Instance<EdgeInferenceConfig> configInstance) {
        this.mindMapStore = mindMapStore;
        this.memoryStore = memoryStoreInstance.isResolvable() ? memoryStoreInstance.get() : null;
        this.denseEmbedder = denseEmbedderInstance.isResolvable() ? denseEmbedderInstance.get() : null;
        EdgeInferenceConfig c = configInstance.isResolvable() ? configInstance.get() : null;
        this.degreeThreshold = c != null ? c.degreeThreshold() : 1;
        this.maxCandidates = c != null ? c.maxCandidates() : 30;
        this.embeddingEnabled = c != null && c.embeddingCandidatesEnabled();
        this.embeddingSimilarityThreshold = c != null ? c.embeddingSimilarityThreshold() : 0.7;
    }

    EdgeInferencePhase(MindMapStore mindMapStore, CaseMemoryStore memoryStore,
                       int degreeThreshold, int maxCandidates) {
        this(mindMapStore, memoryStore, degreeThreshold, maxCandidates, null, false, 0.7);
    }

    EdgeInferencePhase(MindMapStore mindMapStore, CaseMemoryStore memoryStore,
                       int degreeThreshold, int maxCandidates,
                       DenseEmbedder denseEmbedder, boolean embeddingEnabled,
                       double embeddingSimilarityThreshold) {
        this.mindMapStore = mindMapStore;
        this.memoryStore = memoryStore;
        this.denseEmbedder = denseEmbedder;
        this.degreeThreshold = degreeThreshold;
        this.maxCandidates = maxCandidates;
        this.embeddingEnabled = embeddingEnabled;
        this.embeddingSimilarityThreshold = embeddingSimilarityThreshold;
    }

    private volatile java.time.Clock clock = java.time.Clock.systemUTC();

    /** Clock used for every time-dependent decision; replace it to replay deterministically. */
    @Override
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    @Override
    public String name() { return "edge-inference"; }

    void setEffectiveDefaults(EffectiveCognitiveDefaults effectiveDefaults) {
        this.effectiveDefaults = effectiveDefaults;
    }

    /**
     * Mean {@link GraphStructureDefaults#connectiveBias()} over the tenant's profiled agents; 0.5
     * (balanced) when there are none. The graph and its inferred edges are shared by every agent
     * in the tenant, so this phase cannot follow one agent's style; the mean is the tenant's style.
     */
    double connectiveBias(String tenantId) {
        EffectiveCognitiveDefaults defaults = effectiveDefaults;
        if (defaults == null) {return 0.5;}
        try {
            double sum = 0.0;
            int n = 0;
            for (String agentId : defaults.agentIds(tenantId)) {
                GraphStructureDefaults g = defaults.forAgentOrDefaults(tenantId, agentId).graphStructure();
                if (g != null) {
                    sum += g.connectiveBias();
                    n++;
                }
            }
            return n == 0 ? 0.5 : sum / n;
        } catch (RuntimeException e) {
            return 0.5;
        }
    }

    /**
     * Inference style (holistic attention to relations versus analytic attention to categories,
     * Nisbett, Peng, Choi &amp; Norenzayan 2001) as candidate selection: a connective tenant looks
     * for links around nodes with one more edge, and a categorical one only above the configured
     * threshold minus one. The +-1 step is a design heuristic; at the balanced 0.5 nothing changes.
     */
    int effectiveDegreeThreshold(double connectiveBias) {
        return Math.max(0, degreeThreshold + (int) Math.round(2.0 * (connectiveBias - 0.5)));
    }

    /**
     * Co-occurrences required before a pair is proposed: categorical (bias below 0.4, the
     * derivation's CATEGORICAL cut) asks for two, otherwise one. Design heuristic.
     */
    static int minCoOccurrence(double connectiveBias) {
        return connectiveBias < 0.4 ? 2 : 1;
    }

    /** Embedding similarity needed for a semantic candidate: lowered by up to 0.1 for connective tenants. Heuristic. */
    double effectiveEmbeddingThreshold(double connectiveBias) {
        return Math.max(0.0, Math.min(1.0, embeddingSimilarityThreshold - 0.2 * (connectiveBias - 0.5)));
    }

    @Override
    public void setProgressScope(io.casehub.neocortex.cognition.progress.ProgressScope scope) {
        this.progressScope = scope;
    }

    @Override
    public void setSessionPipeline(SessionPipeline pipeline) {
        this.sessionPipeline = pipeline;
    }

    SessionPipeline sessionPipeline() { return sessionPipeline; }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        if (sessionPipeline == null || memoryStore == null) {
            LOG.fine("Edge inference skipped: no SessionPipeline or CaseMemoryStore");
            return;
        }
        runPerAgent(tenantId);
    }

    /**
     * Runs the inference agent by agent. For each agent that owns a node: the nodes are those the agent
     * may see (its own and public ones), the co-occurrences are read from the agent's own experiences,
     * the model is called once with that agent's candidates only, and a candidate or an inferred edge
     * always has at least one end the agent owns. An edge between two public nodes would be public
     * content, which only the host writes, and nodes with no owner are nobody's.
     * Provenance: engineering choice — access control, not a claim about minds.
     */
    void runPerAgent(String tenantId) {
        for (String agentId : mindMapStore.ownerIds(io.casehub.neocortex.mindmap.MindMapQuery.of(tenantId, 2000))) {
            runFor(new Scope(io.casehub.neocortex.mindmap.AgentScopedMindMapStore.forAgent(mindMapStore, agentId),
                             agentId), tenantId);
        }
    }

    /** Whose inference this is: the graph as that agent sees it. The tenant-wide scope has no agent. */
    private record Scope(MindMapStore graph, @org.jspecify.annotations.Nullable String agentId) {
        /** A pair is a candidate only when the agent owns one of its ends (always, with no agent). */
        boolean mayLink(MindMapNode a, MindMapNode b) {
            return agentId == null
                   || io.casehub.neocortex.mindmap.NodeOwnership.ownedBy(a, agentId)
                   || io.casehub.neocortex.mindmap.NodeOwnership.ownedBy(b, agentId);
        }
    }

    private Scope tenantWide() {
        return new Scope(mindMapStore, null);
    }

    private void runFor(Scope scope, String tenantId) {
        var progress = progressScope != null ? progressScope
                : io.casehub.neocortex.cognition.progress.ProgressScope.NOOP;

        List<MindMapNode> underConnected;
        List<CandidatePair> candidates;
        int coOccurrenceCount;
        try (var discover = progress.beginSubStage("discover", "Finding candidate pairs", 0)) {
            underConnected = findUnderConnectedNodes(scope, tenantId);
            if (underConnected.isEmpty()) return;

            List<CandidatePair> coOccurrenceCandidates = buildCandidates(scope, underConnected, tenantId);
            coOccurrenceCount = coOccurrenceCandidates.size();

            Set<String> existingPairKeys = new HashSet<>();
            for (CandidatePair cp : coOccurrenceCandidates) {
                existingPairKeys.add(pairKey(cp.nodeIdA(), cp.nodeIdB()));
            }

            int remaining = maxCandidates - coOccurrenceCandidates.size();
            List<CandidatePair> embeddingCandidates = remaining > 0
                ? buildEmbeddingCandidates(scope, underConnected, existingPairKeys, tenantId)
                : List.of();

            candidates = new ArrayList<>(coOccurrenceCandidates);
            if (!embeddingCandidates.isEmpty()) {
                candidates.addAll(embeddingCandidates.subList(0, Math.min(remaining, embeddingCandidates.size())));
            }

            if (candidates.isEmpty()) return;
            discover.item(1, candidates.size(), 0, candidates.size() + " pairs from " + underConnected.size() + " nodes");
        }

        LOG.info("Edge inference: " + candidates.size() + " candidate pairs ("
                 + coOccurrenceCount + " co-occurrence, "
                 + (candidates.size() - coOccurrenceCount) + " embedding) from "
                 + underConnected.size() + " under-connected nodes");

        List<ParsedRelationship> inferred;
        try (var infer = progress.beginSubStage("infer", "Inferring edges via LLM", candidates.size())) {
            inferred = invokeEdgeInference(candidates);
            infer.item(1, inferred.size(), 0, inferred.size() + " relationships inferred");
        }

        if (!inferred.isEmpty()) {
            try (var persist = progress.beginSubStage("persist", "Persisting inferred edges", inferred.size())) {
                persistEdges(scope, inferred, tenantId);
                persist.item(1, inferred.size(), 0, inferred.size() + " edges persisted");
            }
        }
    }

    record CandidatePair(String nodeIdA, String nameA,
                         String nodeIdB, String nameB,
                         int coOccurrenceCount, List<String> sharedContexts) {}

    /** Tenant-wide form, kept for unit tests of the thresholds; {@link #run} works agent by agent. */
    List<MindMapNode> findUnderConnectedNodes(String tenantId) {
        return findUnderConnectedNodes(tenantWide(), tenantId);
    }

    private List<MindMapNode> findUnderConnectedNodes(Scope scope, String tenantId) {
        MindMapStore mindMapStore = scope.graph();
        List<MindMapNode> result = new ArrayList<>();
        int threshold = effectiveDegreeThreshold(connectiveBias(tenantId));
        for (MindMapSubgraph sg : mindMapStore.listSubgraphs(tenantId)) {
            for (MindMapNode node : mindMapStore.nodesIn(sg.id(), tenantId)) {
                if (node.traits().contains(ConsolidationTraits.SUMMARY) || node.traits().contains("CapsGenerated")) continue;
                int degree = mindMapStore.neighbors(node.id(), tenantId).size();
                if (degree <= threshold) {
                    result.add(node);
                }
            }
        }
        return result;
    }

    /** Tenant-wide form, kept for unit tests of the thresholds; {@link #run} works agent by agent. */
    List<CandidatePair> buildCandidates(List<MindMapNode> underConnected, String tenantId) {
        return buildCandidates(tenantWide(), underConnected, tenantId);
    }

    private List<CandidatePair> buildCandidates(Scope scope, List<MindMapNode> underConnected, String tenantId) {
        MindMapStore             mindMapStore = scope.graph();
        Map<String, MindMapNode> lowerToNode  = new HashMap<>();
        for (MindMapNode n : underConnected) {lowerToNode.put(n.name().toLowerCase(), n);}
        Set<String>         nodeNamesLower        = new HashSet<>();
        Map<String, String> lowerToId             = new HashMap<>();
        Map<String, String> lowerToName           = new HashMap<>();
        Map<String, String> lowerToCanonicalLower = new HashMap<>();
        for (MindMapNode n : underConnected) {
            String lower = n.name().toLowerCase();
            nodeNamesLower.add(lower);
            lowerToId.put(lower, n.id());
            lowerToName.put(lower, n.name());
            lowerToCanonicalLower.put(lower, lower);
        }
        for (MindMapNode n : underConnected) {
            String      canonicalLower = n.name().toLowerCase();
            Set<String> aliases        = mindMapStore.getAliases(n.id(), tenantId);
            for (String alias : aliases) {
                String aliasLower = alias.toLowerCase();
                if (!nodeNamesLower.contains(aliasLower)) {
                    nodeNamesLower.add(aliasLower);
                    lowerToId.put(aliasLower, n.id());
                    lowerToName.put(aliasLower, n.name());
                    lowerToCanonicalLower.put(aliasLower, canonicalLower);
                }
            }
        }

        Map<String, Integer>      pairCounts   = new HashMap<>();
        Map<String, List<String>> pairContexts = new HashMap<>();

        var newest = MemoryScanRequest.newest(tenantId, "experience", 500);
        List<Memory> memories = scope.agentId() != null
                                ? memoryStore.scanSubject(newest, scope.agentId())
                                : memoryStore.scan(newest);

        for (Memory mem : memories) {
            String      subject            = mem.attributes().getOrDefault("subject", "").toLowerCase();
            String      relatedRaw         = mem.attributes().getOrDefault("related_entities", "");
            Set<String> mentionedCanonical = new HashSet<>();
            if (nodeNamesLower.contains(subject)) {mentionedCanonical.add(lowerToCanonicalLower.get(subject));}
            for (String part : relatedRaw.split(",")) {
                String trimmed = part.strip().toLowerCase();
                if (nodeNamesLower.contains(trimmed)) {mentionedCanonical.add(lowerToCanonicalLower.get(trimmed));}
            }
            if (mentionedCanonical.size() < 2) {continue;}

            List<String> sorted = new ArrayList<>(mentionedCanonical);
            sorted.sort(String::compareTo);
            for (int i = 0; i < sorted.size(); i++) {
                for (int j = i + 1; j < sorted.size(); j++) {
                    String pairKey = sorted.get(i) + "|" + sorted.get(j);
                    pairCounts.merge(pairKey, 1, Integer::sum);
                    List<String> contexts = pairContexts.computeIfAbsent(pairKey, k -> new ArrayList<>());
                    if (contexts.size() < 3) {
                        String snippet = mem.text().substring(0, Math.min(200, mem.text().length()));
                        contexts.add(snippet);
                    }
                }
            }
        }

        List<CandidatePair> candidates = new ArrayList<>();
        int                 minCount   = minCoOccurrence(connectiveBias(tenantId));
        for (var entry : pairCounts.entrySet()) {
            if (entry.getValue() < minCount) {continue;}
            String[] ids   = entry.getKey().split("\\|");
            String   nameA = lowerToName.getOrDefault(ids[0], ids[0]);
            String   nameB = lowerToName.getOrDefault(ids[1], ids[1]);
            candidates.add(new CandidatePair(
                    ids[0], nameA,
                    ids[1], nameB,
                    entry.getValue(),
                    pairContexts.getOrDefault(entry.getKey(), List.of())));
        }
        candidates.sort((a, b) -> Integer.compare(b.coOccurrenceCount(), a.coOccurrenceCount()));
        return candidates;
    }

    /** Tenant-wide form, kept for unit tests of the thresholds; {@link #run} works agent by agent. */
    List<CandidatePair> buildEmbeddingCandidates(List<MindMapNode> underConnected,
                                                   Set<String> existingPairKeys,
                                                   String tenantId) {
        return buildEmbeddingCandidates(tenantWide(), underConnected, existingPairKeys, tenantId);
    }

    private List<CandidatePair> buildEmbeddingCandidates(Scope scope, List<MindMapNode> underConnected,
                                                   Set<String> existingPairKeys,
                                                   String tenantId) {
        MindMapStore mindMapStore = scope.graph();
        if (denseEmbedder == null || !embeddingEnabled || underConnected.size() < 2) {
            return List.of();
        }

        List<String> texts = new ArrayList<>(underConnected.size());
        for (MindMapNode node : underConnected) {
            texts.add(buildNodeText(node));
        }
        List<float[]> embeddings = denseEmbedder.embedBatch(texts);
        double similarityThreshold = effectiveEmbeddingThreshold(connectiveBias(tenantId));

        record Scored(String idA, String nameA, String idB, String nameB, double similarity) {}
        List<Scored> scored = new ArrayList<>();

        for (int i = 0; i < underConnected.size(); i++) {
            for (int j = i + 1; j < underConnected.size(); j++) {
                MindMapNode a = underConnected.get(i);
                MindMapNode b = underConnected.get(j);

                if (existingPairKeys.contains(pairKey(a.id(), b.id()))) continue;
                if (!scope.mayLink(a, b)) continue;

                boolean hasEdge = mindMapStore.neighbors(a.id(), tenantId).stream()
                    .anyMatch(e -> e.targetNodeId().equals(b.id()) || e.sourceNodeId().equals(b.id()));
                if (hasEdge) continue;

                double similarity = TextSimilarityCorroborator.cosineSimilarity(
                    embeddings.get(i), embeddings.get(j));
                if (similarity >= similarityThreshold) {
                    scored.add(new Scored(a.id(), a.name(), b.id(), b.name(), similarity));
                }
            }
        }

        scored.sort((x, y) -> Double.compare(y.similarity(), x.similarity()));

        return scored.stream()
            .map(s -> new CandidatePair(s.idA(), s.nameA(), s.idB(), s.nameB(), 0,
                List.of(String.format("Semantic similarity: %.2f", s.similarity()))))
            .toList();
    }

    static String buildNodeText(MindMapNode node) {
        var sb = new StringBuilder(node.name());
        for (String trait : node.traits()) {
            sb.append(' ').append(trait);
        }
        for (var entry : node.properties().entrySet()) {
            if (entry.getValue() != null) {
                sb.append(' ').append(entry.getValue());
            }
        }
        return sb.toString();
    }

    static String pairKey(String idA, String idB) {
        return idA.compareTo(idB) < 0 ? idA + "|" + idB : idB + "|" + idA;
    }

    List<ParsedRelationship> invokeEdgeInference(List<CandidatePair> candidates) {
        String userPrompt = buildUserPrompt(candidates);
        List<ParsedRelationship> inferred = new ArrayList<>();

        var tasks = new ArrayList<Consumer<AgentSession>>();
        tasks.add(session -> {
            try {
                var buf = new StringBuilder();
                session.query(userPrompt).subscribe().asStream()
                    .filter(e -> e instanceof AgentEvent.TextDelta)
                    .map(e -> ((AgentEvent.TextDelta) e).text())
                    .forEach(buf::append);
                List<ParsedRelationship> parsed = parseRelationships(buf.toString());
                synchronized (inferred) {
                    inferred.addAll(parsed);
                }
            } catch (Exception e) {
                LOG.log(Level.WARNING, "Edge inference LLM call failed", e);
            }
        });

        try {
            ParallelLlmExecutor.execute(sessionPipeline, "consolidation", 1,
                SYSTEM_PROMPT, "edge-inference", tasks);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Edge inference execution failed", e);
        }

        return inferred;
    }

    static List<ParsedRelationship> parseRelationships(String json) {
        try {
            JsonNode tree = JSON.readTree(json);
            JsonNode relationships = tree.get("relationships");
            if (relationships == null || !relationships.isArray()) return List.of();

            List<ParsedRelationship> result = new ArrayList<>();
            for (JsonNode node : relationships) {
                JsonNode srcNode = node.get("source");
                JsonNode tgtNode = node.get("target");
                JsonNode typeNode = node.get("type");
                if (srcNode == null || tgtNode == null || typeNode == null) continue;
                result.add(new ParsedRelationship(
                    srcNode.asText(), tgtNode.asText(), typeNode.asText(), ConfidenceOrigin.INFERRED));
            }
            return result;
        } catch (Exception e) {
            LOG.log(Level.FINE, "Failed to parse edge inference response as JSON", e);
            return List.of();
        }
    }

    private String buildUserPrompt(List<CandidatePair> candidates) {
        var sb = new StringBuilder("Entity pairs to evaluate for relationships:\n\n");
        for (int i = 0; i < candidates.size(); i++) {
            CandidatePair cp = candidates.get(i);
            sb.append(i + 1).append(". ").append(cp.nameA()).append(" <-> ").append(cp.nameB());
            sb.append(" (co-occurs ").append(cp.coOccurrenceCount()).append("x)\n");
            for (String ctx : cp.sharedContexts()) {
                sb.append("   Context: ").append(ctx).append("\n");
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    /** Tenant-wide form, kept for unit tests; {@link #run} works agent by agent. */
    void persistEdges(List<ParsedRelationship> relationships, String tenantId) {
        persistEdges(tenantWide(), relationships, tenantId);
    }

    private void persistEdges(Scope scope, List<ParsedRelationship> relationships, String tenantId) {
        // Names are resolved in the agent's view: its own node of that name before a public one.
        MindMapStore mindMapStore = scope.graph();
        List<EdgeInput> edgeInputs = new ArrayList<>();
        for (ParsedRelationship pr : relationships) {
            MindMapNode source = mindMapStore.resolveNode(pr.source(), null, tenantId);
            MindMapNode target = mindMapStore.resolveNode(pr.target(), null, tenantId);
            if (source == null || target == null) {
                LOG.fine("Skipping unresolvable edge: " + pr.source() + " -> " + pr.target());
                continue;
            }
            if (!scope.mayLink(source, target)) {continue;}

            boolean exists = mindMapStore.neighbors(source.id(), tenantId).stream()
                .anyMatch(e -> (e.targetNodeId().equals(target.id()) || e.sourceNodeId().equals(target.id()))
                               && e.edgeType().equals(pr.type()));
            if (exists) continue;

            edgeInputs.add(new EdgeInput(
                source.id(), target.id(), pr.type(),
                MindMapConfidenceDefaults.forOrigin(pr.origin(), clock.instant()),
                "edge-inference-consolidation",
                null, null, null, null, null, Map.of(), null));
        }

        if (!edgeInputs.isEmpty()) {
            mindMapStore.addEdges(edgeInputs, tenantId);
            LOG.info("Edge inference: persisted " + edgeInputs.size() + " inferred edges");
        }
    }
}
