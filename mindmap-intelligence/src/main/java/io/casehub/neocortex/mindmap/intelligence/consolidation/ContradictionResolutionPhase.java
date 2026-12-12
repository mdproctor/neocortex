package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.mindmap.MindMapEdge;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.MindMapSubgraph;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.runtime.MindMapAnalyzer;
import io.casehub.platform.agent.session.SessionPipeline;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;

@ApplicationScoped
@Priority(28)
public class ContradictionResolutionPhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(
            ContradictionResolutionPhase.class.getName());

    static final Set<String> MULTI_CARDINALITY_TYPES = Set.of(
            "influenced-by", "participated", "studied", "contributed-to",
            "attended", "visited", "collaborated-with", "inspired-by",
            "depicted-in", "championed", "taught-by", "treated-by",
            "embodies", "exemplifies", "created-by", "motivated-by"
    );

    static final Set<String> SUBSUMPTION_EDGE_TYPES = Set.of(
            "located-in", "part-of", "child-of", "subtype-of", "member-of"
    );

    final MindMapStore store;
    private volatile SessionPipeline sessionPipeline;
    final int maxPerPass;

    private volatile java.time.Clock clock = java.time.Clock.systemUTC();

    @Inject
    public ContradictionResolutionPhase(MindMapStore store,
                                        Instance<ContradictionResolutionConfig> config) {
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
    public void setSessionPipeline(SessionPipeline pipeline) {
        this.sessionPipeline = pipeline;
    }

    @Override
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        List<String> subgraphIds = orderedSubgraphs(tenantId, subgraphPriority);
        int resolved = 0;

        for (String sgId : subgraphIds) {
            if (resolved >= maxPerPass) break;

            var clusters = MindMapAnalyzer.contradictions(store, sgId, tenantId);
            for (var cluster : clusters) {
                if (resolved >= maxPerPass) break;
                if (MULTI_CARDINALITY_TYPES.contains(cluster.edgeType())) continue;

                var edges = edgesForCluster(cluster, tenantId);
                if (edges.size() < 2) continue;

                if (tryTemporalResolution(edges)) continue;
                if (trySubsumptionResolution(cluster, edges, tenantId)) {
                    resolved++;
                    continue;
                }

                if (sessionPipeline != null) {
                    if (tryLlmResolution(cluster, edges, tenantId)) {
                        resolved++;
                    }
                }
            }
        }

        if (resolved > 0) {
            LOG.info("Contradiction resolution: resolved " + resolved + " clusters");
        }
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
        // Layer 2 — implemented in Batch 2
        return false;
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
