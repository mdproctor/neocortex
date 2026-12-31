package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapConfidenceDefaults;
import io.casehub.neocortex.mindmap.MindMapEdge;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.MindMapSubgraph;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.runtime.MindMapAnalyzer;
import io.casehub.platform.agent.AgentEvent;
import io.casehub.platform.agent.session.ParallelLlmExecutor;
import io.casehub.platform.agent.session.SessionPipeline;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

@ApplicationScoped
@Priority(220)
public class ContradictionResolutionPhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(
            ContradictionResolutionPhase.class.getName());

    public static final Set<String> SINGLETON_CARDINALITY_TYPES = Set.of(
            "born-in", "born-at", "died-in", "died-at",
            "married-to", "buried-at", "nationality"
    );

    static final Set<String> SUBSUMPTION_EDGE_TYPES = Set.of(
            "located-in", "part-of", "child-of", "subtype-of", "member-of"
    );

    private static final ObjectMapper JSON = new ObjectMapper();

    static final String SYSTEM_PROMPT = """
            You are a knowledge graph contradiction resolver. You are given an entity \
            that has multiple edges of the same type pointing to different targets. \
            This is ambiguous — determine the correct relationship structure.

            For each target, decide one action:
            - KEEP: the edge is correct as-is
            - REFINE: the edge type should be changed (provide newEdgeType)
            - REMOVE: the edge is incorrect

            Respond with JSON only:
            {"resolutions": [{"action": "KEEP|REFINE|REMOVE", "targetNode": "...", \
            "newEdgeType": "...", "reason": "..."}]}""";

    record ResolutionAction(String action, String targetNode,
                            String newEdgeType, String reason) {}

    final MindMapStore store;
    private volatile SessionPipeline sessionPipeline;
    private volatile io.casehub.neocortex.cognition.progress.ProgressScope progressScope;
    final int maxPerPass;

    private volatile java.time.Clock clock = java.time.Clock.systemUTC();

    @Inject
    public ContradictionResolutionPhase(MindMapStore store,
                                        Instance<ContradictionResolutionCdiConfig> config) {
        this.store = store;
        this.maxPerPass = config.isResolvable() ? config.get().maxPerPass() : 20;
    }

    ContradictionResolutionPhase(MindMapStore store, SessionPipeline pipeline) {
        this.store = store;
        this.sessionPipeline = pipeline;
        this.maxPerPass = 20;
    }

    @Override
    public String name() {
        return "contradiction-resolution";
    }

    @Override
    public void setProgressScope(io.casehub.neocortex.cognition.progress.ProgressScope scope) {
        this.progressScope = scope;
    }

    @Override
    public void setSessionPipeline(SessionPipeline pipeline) {
        this.sessionPipeline = pipeline;
    }

    @Override
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        runWithOutcome(tenantId, subgraphPriority);
    }

    @Override
    public PhaseOutcome runWithOutcome(String tenantId, List<String> subgraphPriority) {
        var scope = progressScope != null ? progressScope
                : io.casehub.neocortex.cognition.progress.ProgressScope.NOOP;
        List<String> subgraphIds = orderedSubgraphs(tenantId, subgraphPriority);
        int resolved = 0;
        int processed = 0;

        try (var resolve = scope.beginSubStage("resolve", "Resolving contradictions", 0)) {
            for (String sgId : subgraphIds) {
                if (resolved >= maxPerPass) break;

                var clusters = MindMapAnalyzer.contradictions(store, sgId, tenantId);
                for (var cluster : clusters) {
                    if (resolved >= maxPerPass) break;
                    if (!SINGLETON_CARDINALITY_TYPES.contains(cluster.edgeType())) continue;

                    var edges = edgesForCluster(cluster, tenantId);
                    if (edges.size() < 2) continue;

                    processed++;
                    if (tryTemporalResolution(edges)) continue;
                    if (trySubsumptionResolution(cluster, edges, tenantId)) {
                        resolved++;
                        resolve.item(processed, resolved, 0, cluster.name() + " — subsumption");
                        continue;
                    }

                    if (sessionPipeline != null) {
                        if (tryLlmResolution(cluster, edges, tenantId)) {
                            resolved++;
                            resolve.item(processed, resolved, 0, cluster.name() + " — LLM");
                        }
                    } else {
                        if (fallbackConfidenceResolution(cluster, edges, tenantId)) {
                            resolved++;
                            resolve.item(processed, resolved, 0, cluster.name() + " — confidence");
                        }
                    }
                }
            }
        }

        if (resolved > 0) {
            LOG.info("Contradiction resolution: resolved " + resolved + " clusters");
        }
        return new PhaseOutcome(0, resolved, 0, 0, 0);
    }

    List<MindMapEdge> edgesForCluster(
            MindMapAnalyzer.ContradictionCluster cluster, String tenantId) {
        return store.neighbors(cluster.nodeId(), cluster.edgeType(), tenantId)
                    .stream()
                    .filter(e -> e.sourceNodeId().equals(cluster.nodeId()))
                    .filter(e -> cluster.conflictingTargets().contains(e.targetNodeId()))
                    .toList();
    }

    boolean tryTemporalResolution(List<MindMapEdge> edges) {
        boolean allTemporal = edges.stream().allMatch(
                e -> e.validFrom() != null && e.validUntil() != null);
        if (!allTemporal) return false;

        var sorted = edges.stream()
                .sorted(Comparator.comparing(MindMapEdge::validFrom))
                .toList();
        for (int i = 0; i < sorted.size() - 1; i++) {
            if (sorted.get(i).validUntil().isAfter(sorted.get(i + 1).validFrom())) {
                return false;
            }
        }
        return true;
    }

    boolean trySubsumptionResolution(
            MindMapAnalyzer.ContradictionCluster cluster,
            List<MindMapEdge> edges, String tenantId) {
        for (int i = 0; i < edges.size(); i++) {
            for (int j = 0; j < edges.size(); j++) {
                if (i == j) continue;
                String specificTarget = edges.get(i).targetNodeId();
                String generalTarget = edges.get(j).targetNodeId();
                if (isAncestor(specificTarget, generalTarget, tenantId, 4)) {
                    store.removeEdge(edges.get(j).id(), tenantId);
                    var specificNode = store.getNode(specificTarget, tenantId);
                    var generalNode = store.getNode(generalTarget, tenantId);
                    String specificName = specificNode != null ? specificNode.name() : specificTarget;
                    String generalName = generalNode != null ? generalNode.name() : generalTarget;
                    store.updateNode(cluster.nodeId(),
                            NodeUpdate.empty().withPropertiesToSet(Map.of(
                                    "contradiction-resolved-" + cluster.edgeType(),
                                    "subsumption: kept " + specificName
                                            + ", removed " + generalName)),
                            tenantId);
                    return true;
                }
            }
        }
        return false;
    }

    boolean isAncestor(String descendantId, String ancestorId,
                       String tenantId, int maxDepth) {
        Set<String> visited = new HashSet<>();
        Queue<String> queue = new ArrayDeque<>();
        queue.add(descendantId);
        visited.add(descendantId);
        int depth = 0;

        while (!queue.isEmpty() && depth < maxDepth) {
            int levelSize = queue.size();
            for (int i = 0; i < levelSize; i++) {
                String current = queue.poll();
                for (MindMapEdge edge : store.neighbors(current, tenantId)) {
                    if (!edge.sourceNodeId().equals(current)) continue;
                    if (!SUBSUMPTION_EDGE_TYPES.contains(edge.edgeType())) continue;
                    String parent = edge.targetNodeId();
                    if (parent.equals(ancestorId)) return true;
                    if (visited.add(parent)) queue.add(parent);
                }
            }
            depth++;
        }
        return false;
    }

    boolean tryLlmResolution(MindMapAnalyzer.ContradictionCluster cluster,
                             List<MindMapEdge> edges, String tenantId) {
        String llmResponse = invokeLlmResolution(cluster, edges, tenantId);
        List<ResolutionAction> actions = parseResolutions(llmResponse);

        if (actions.isEmpty()) {
            return fallbackConfidenceResolution(cluster, edges, tenantId);
        }

        return applyResolutions(cluster, edges, actions, tenantId);
    }

    String invokeLlmResolution(MindMapAnalyzer.ContradictionCluster cluster,
                               List<MindMapEdge> edges, String tenantId) {
        String userPrompt = buildContradictionPrompt(cluster, edges, tenantId);
        var buf = new StringBuilder();

        var tasks = new ArrayList<java.util.function.Consumer<io.casehub.platform.agent.AgentSession>>();
        tasks.add(session -> {
            try {
                session.query(userPrompt).subscribe().asStream()
                        .filter(e -> e instanceof AgentEvent.TextDelta)
                        .map(e -> ((AgentEvent.TextDelta) e).text())
                        .forEach(buf::append);
            } catch (Exception e) {
                LOG.log(Level.WARNING, "Contradiction resolution LLM call failed", e);
            }
        });

        try {
            ParallelLlmExecutor.execute(sessionPipeline, "consolidation", 1,
                    SYSTEM_PROMPT, "contradiction-resolution", tasks);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Contradiction resolution execution failed", e);
        }

        return buf.toString();
    }

    String buildContradictionPrompt(MindMapAnalyzer.ContradictionCluster cluster,
                                    List<MindMapEdge> edges, String tenantId) {
        MindMapNode sourceNode = store.getNode(cluster.nodeId(), tenantId);
        String sourceName = sourceNode != null ? sourceNode.name() : cluster.name();
        String sourceType = sourceNode != null ? sourceNode.subgraphType() : "unknown";

        var sb = new StringBuilder();
        sb.append("Entity: ").append(sourceName).append(" (type: ").append(sourceType).append(")\n");
        sb.append("Conflicting edge type: ").append(cluster.edgeType()).append("\n\n");
        sb.append("This entity has multiple '").append(cluster.edgeType())
                .append("' edges pointing to different targets:\n\n");

        for (MindMapEdge edge : edges) {
            MindMapNode target = store.getNode(edge.targetNodeId(), tenantId);
            String targetName = target != null ? target.name() : edge.targetNodeId();
            String targetType = target != null ? target.subgraphType() : "unknown";
            sb.append("- ").append(targetName).append(" (type: ").append(targetType);
            if (edge.confidence() != null) {
                sb.append(", confidence: ").append(String.format("%.2f", edge.confidence().value()));
            }
            sb.append(")\n");
        }

        sb.append("\nWhat is the correct relationship? For each target, choose ");
        sb.append("KEEP (correct), REFINE (change edge type), or REMOVE (incorrect).\n");
        return sb.toString();
    }

    static List<ResolutionAction> parseResolutions(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            JsonNode tree = JSON.readTree(json);
            JsonNode resolutions = tree.get("resolutions");
            if (resolutions == null || !resolutions.isArray()) return List.of();

            List<ResolutionAction> result = new ArrayList<>();
            for (JsonNode node : resolutions) {
                JsonNode actionNode = node.get("action");
                JsonNode targetNode = node.get("targetNode");
                if (actionNode == null || targetNode == null) continue;
                String newEdgeType = node.has("newEdgeType") ? node.get("newEdgeType").asText() : null;
                String reason = node.has("reason") ? node.get("reason").asText() : null;
                result.add(new ResolutionAction(
                        actionNode.asText(), targetNode.asText(), newEdgeType, reason));
            }
            return result;
        } catch (Exception e) {
            LOG.log(Level.FINE, "Failed to parse contradiction resolution response", e);
            return List.of();
        }
    }

    boolean applyResolutions(MindMapAnalyzer.ContradictionCluster cluster,
                             List<MindMapEdge> edges,
                             List<ResolutionAction> actions, String tenantId) {
        boolean changed = false;
        for (ResolutionAction action : actions) {
            MindMapEdge matchingEdge = findEdgeByTargetName(edges, action.targetNode(), tenantId);
            if (matchingEdge == null) continue;

            switch (action.action().toUpperCase()) {
                case "KEEP" -> {}
                case "REFINE" -> {
                    if (action.newEdgeType() != null && !action.newEdgeType().isBlank()) {
                        store.removeEdge(matchingEdge.id(), tenantId);
                        Confidence conf = matchingEdge.confidence() != null
                                ? matchingEdge.confidence()
                                : MindMapConfidenceDefaults.forOrigin(
                                        io.casehub.neocortex.cognitive.ConfidenceOrigin.INFERRED,
                                        clock.instant());
                        store.addEdge(new EdgeInput(
                                matchingEdge.sourceNodeId(), matchingEdge.targetNodeId(),
                                action.newEdgeType(), conf,
                                "contradiction-resolution",
                                matchingEdge.validFrom(), matchingEdge.validUntil(),
                                matchingEdge.pleasure(), matchingEdge.arousal(),
                                matchingEdge.dominance(), Map.of()), tenantId);
                        store.updateNode(cluster.nodeId(),
                                NodeUpdate.empty().withPropertiesToSet(Map.of(
                                        "contradiction-resolved-" + cluster.edgeType(),
                                        "refined: " + action.targetNode()
                                                + " → " + action.newEdgeType())),
                                tenantId);
                        changed = true;
                    }
                }
                case "REMOVE" -> {
                    store.removeEdge(matchingEdge.id(), tenantId);
                    String reason = action.reason() != null ? action.reason() : "LLM resolution";
                    store.updateNode(cluster.nodeId(),
                            NodeUpdate.empty().withPropertiesToSet(Map.of(
                                    "contradiction-resolved-" + cluster.edgeType(),
                                    "removed: " + action.targetNode() + " (" + reason + ")")),
                            tenantId);
                    changed = true;
                }
                default -> LOG.fine("Unknown resolution action: " + action.action());
            }
        }
        return changed;
    }

    boolean fallbackConfidenceResolution(MindMapAnalyzer.ContradictionCluster cluster,
                                         List<MindMapEdge> edges, String tenantId) {
        var sorted = new ArrayList<>(edges);
        sorted.sort(Comparator.comparingDouble(
                (MindMapEdge e) -> e.confidence() != null ? e.confidence().value() : 0.0).reversed());

        MindMapEdge keeper = sorted.getFirst();
        boolean removed = false;
        var removedNames = new ArrayList<String>();
        for (int i = 1; i < sorted.size(); i++) {
            MindMapEdge loser = sorted.get(i);
            MindMapNode targetNode = store.getNode(loser.targetNodeId(), tenantId);
            String targetName = targetNode != null ? targetNode.name() : loser.targetNodeId();
            store.removeEdge(loser.id(), tenantId);
            removedNames.add(targetName);
            removed = true;
        }

        if (removed) {
            store.updateNode(cluster.nodeId(),
                    NodeUpdate.empty().withPropertiesToSet(Map.of(
                            "contradiction-removed-" + cluster.edgeType(),
                            "llm-unresolvable: removed " + String.join(", ", removedNames))),
                    tenantId);
        }
        return removed;
    }

    private MindMapEdge findEdgeByTargetName(List<MindMapEdge> edges,
                                              String targetName, String tenantId) {
        for (MindMapEdge edge : edges) {
            MindMapNode target = store.getNode(edge.targetNodeId(), tenantId);
            if (target != null && target.name().equalsIgnoreCase(targetName)) {
                return edge;
            }
        }
        return null;
    }

    private List<String> orderedSubgraphs(String tenantId, List<String> priority) {
        List<String> all = store.listSubgraphs(tenantId).stream()
                .map(MindMapSubgraph::id)
                .collect(Collectors.toCollection(ArrayList::new));
        List<String> ordered = new ArrayList<>();
        for (String sgId : priority) {
            if (all.remove(sgId)) ordered.add(sgId);
        }
        ordered.addAll(all);
        return ordered;
    }
}
