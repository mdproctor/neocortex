package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.mindmap.AttentionSignal;
import io.casehub.neocortex.mindmap.ConsolidationTraits;
import io.casehub.neocortex.mindmap.JaroWinkler;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.MindMapSubgraph;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.SignalCategory;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;

@ApplicationScoped
@Priority(160)
public class MergeDetectionPhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(
            MergeDetectionPhase.class.getName());

    final         MindMapStore          store;
    final         Object                embeddingModel;
    private final List<AttentionSignal> pendingSignals = new ArrayList<>();
    final         MergeDetectionCdiConfig  config;
    private int lastMergeCount;
    private volatile io.casehub.neocortex.cognition.progress.ProgressScope progressScope;

    @Inject
    public MergeDetectionPhase(MindMapStore store,
                               @SuppressWarnings("unused")
                               Instance<Object> embeddingModel,
                               Instance<MergeDetectionCdiConfig> config) {
        this.store          = store;
        this.embeddingModel = null;
        this.config         = config.isResolvable() ? config.get() : null;
    }

    MergeDetectionPhase(MindMapStore store, MergeDetectionCdiConfig config) {
        this.store          = store;
        this.embeddingModel = null;
        this.config         = config;
    }

    private double nameThreshold()      {return config != null ? config.nameThreshold() : 0.85;}

    private double neighborThreshold()  {return config != null ? config.neighborThreshold() : 0.3;}

    private double autoMergeThreshold() {return config != null ? config.autoMergeThreshold() : 0.9;}

    private double reviewThreshold()    {return config != null ? config.reviewThreshold() : 0.7;}

    private double nameWeight()         {return config != null ? config.nameWeight() : 0.6;}

    private double neighborWeight()     {return config != null ? config.neighborWeight() : 0.4;}

    private int    maxPerPass()         {return config != null ? config.maxPerPass()         : 10;  }
    private double candidateMinScore()  {return config != null ? config.candidateMinScore()  : 0.6; }

    private volatile java.time.Clock clock = java.time.Clock.systemUTC();

    /** Clock used for every time-dependent decision; replace it to replay deterministically. */
    @Override
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    @Override
    public String name() {
        return "merge-detection";
    }

    @Override
    public void setProgressScope(io.casehub.neocortex.cognition.progress.ProgressScope scope) {
        this.progressScope = scope;
    }

    @Override
    public void beginTick() {
        pendingSignals.clear();
        lastMergeCount = 0;
    }

    @Override
    public PhaseOutcome runWithOutcome(String tenantId, List<String> subgraphPriority) {
        run(tenantId, subgraphPriority);
        return new PhaseOutcome(0, 0, 0, lastMergeCount, 0);
    }

    @Override
    public List<AttentionSignal> signals() {
        var result = List.copyOf(pendingSignals);
        pendingSignals.clear();
        return result;
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        List<String> subgraphIds = orderedSubgraphs(tenantId, subgraphPriority);
        int          mergeCount  = 0;

        var scope = progressScope != null ? progressScope
                : io.casehub.neocortex.cognition.progress.ProgressScope.NOOP;
        int processIdx = 0;
        try (var process = scope.beginSubStage("process",
                "Detecting and merging duplicates", subgraphIds.size())) {
        for (String sgId : subgraphIds) {
            processIdx++;
            if (mergeCount >= maxPerPass()) {break;}
            List<MergeCandidate> candidates = detectCandidates(sgId, tenantId);

            for (MergeCandidate candidate : candidates) {
                if (mergeCount >= maxPerPass()) {break;}
                if (candidate.score() >= autoMergeThreshold()) {
                    try {
                        String keepId = chooseKeepNode(
                                candidate.nodeId1(), candidate.nodeId2(), tenantId);
                        String removeId = keepId.equals(candidate.nodeId1())
                                          ? candidate.nodeId2() : candidate.nodeId1();
                        store.mergeNodes(keepId, removeId, tenantId);
                        MindMapNode kept = store.getNode(keepId, tenantId);
                        pendingSignals.add(new AttentionSignal(
                                io.casehub.neocortex.mindmap.NodeOwnership.addressee(kept), tenantId,
                                SignalCategory.MERGE_CANDIDATE,
                                keepId, kept != null ? kept.name() : keepId,
                                candidate.score(),
                                "auto-merged (score " + String.format("%.2f", candidate.score()) + ")"));
                        mergeCount++;
                    } catch (Exception e) {
                        LOG.warning("Merge failed: " + e.getMessage());
                    }
                } else if (candidate.score() >= reviewThreshold()) {
                    flagCandidate(candidate, tenantId);
                    pendingSignals.add(new AttentionSignal(
                            io.casehub.neocortex.mindmap.NodeOwnership.addressee(
                                    store.getNode(candidate.nodeId1(), tenantId)), tenantId,
                            SignalCategory.MERGE_CANDIDATE,
                            candidate.nodeId1(), candidate.nodeId1(),
                            candidate.score(),
                            "flagged for review (score " + String.format("%.2f", candidate.score()) + ")"));
                }
            }
            process.item(processIdx, mergeCount, 0, "subgraph " + sgId);
        }
        }
        lastMergeCount = mergeCount;
    }

    List<MergeCandidate> detectCandidates(String subgraphId, String tenantId) {
        List<MindMapNode> nodes = store.nodesIn(subgraphId, tenantId).stream()
                                       // Public nodes are read by all agents and written only by the host:
                                       // consolidation never merges or flags them.
                                       .filter(n -> !io.casehub.neocortex.mindmap.NodeOwnership.isPublic(n))
                                       .filter(n -> !n.traits().contains(ConsolidationTraits.SUMMARY))
                                       .filter(n -> !n.traits().contains("CapsGenerated"))
                                       .toList();

        if (nodes.size() <= 1) {
            return List.of();
        }

        Map<String, Set<String>> neighborSets = bulkLoadNeighbors(nodes, tenantId);
        Map<String, Set<String>> aliasSets    = bulkLoadAliases(nodes, tenantId);

        Map<String, List<MindMapNode>> buckets = prefixBucketWithAliases(nodes, aliasSets);

        Set<String>          seenPairs  = new HashSet<>();
        List<MergeCandidate> candidates = new ArrayList<>();
        for (List<MindMapNode> bucket : buckets.values()) {
            for (int i = 0; i < bucket.size(); i++) {
                for (int j = i + 1; j < bucket.size(); j++) {
                    MindMapNode a = bucket.get(i);
                    MindMapNode b = bucket.get(j);

                    String pairKey = a.id().compareTo(b.id()) < 0
                                     ? a.id() + "|" + b.id() : b.id() + "|" + a.id();
                    if (!seenPairs.add(pairKey)) {continue;}
                    // Two agents may each hold a node with the same name; they are two nodes. A merge
                    // deletes one and rewrites the other's properties, owner included.
                    if (!io.casehub.neocortex.mindmap.NodeOwnership.sameOwnership(a, b)) {continue;}

                    Set<String> aliasesA = aliasSets.getOrDefault(a.id(), Set.of());
                    Set<String> aliasesB = aliasSets.getOrDefault(b.id(), Set.of());
                    AliasMatchResult aliasResult = computeAliasSimilarity(
                            a.name(), aliasesA, b.name(), aliasesB);
                    if (aliasResult.bestSim < nameThreshold()) {continue;}

                    Set<String> neighborsA      = neighborSets.getOrDefault(a.id(), Set.of());
                    Set<String> neighborsB      = neighborSets.getOrDefault(b.id(), Set.of());
                    double      neighborOverlap = jaccard(neighborsA, neighborsB);

                    double combined = nameWeight() * aliasResult.bestSim
                                      + neighborWeight() * neighborOverlap;

                    int  totalNeighborCount = neighborsA.size() + neighborsB.size();
                    long sharedCount        = neighborsA.stream().filter(neighborsB::contains).count();

                    if (aliasResult.exactMatch && sharedCount >= 2) {
                        combined = Math.max(combined, 0.9);
                    } else if (aliasResult.exactMatch && totalNeighborCount > 0 && sharedCount < 2) {
                        combined = Math.max(combined, reviewThreshold());
                    } else if (aliasResult.exactMatch) {
                        combined = Math.max(combined, 0.9);
                    }

                    boolean thinEvidence = !aliasResult.exactMatch
                                           && aliasResult.bestSim < 0.95
                                           && sharedCount < 2 && totalNeighborCount > 0;
                    if (thinEvidence) {
                        combined = Math.min(combined, autoMergeThreshold() - 0.01);
                    }

                    if (combined >= candidateMinScore()) {
                        String reason = aliasResult.exactMatch ? "alias-match"
                                                               : thinEvidence ? "name-similarity (insufficient neighbors for auto-merge)"
                                                                              : neighborOverlap > 0 ? "name+neighbors" : "name-similarity";
                        candidates.add(new MergeCandidate(
                                a.id(), b.id(), combined, reason, clock.instant()));
                    }
                }
            }
        }

        candidates.sort(Comparator.comparingDouble(MergeCandidate::score).reversed());
        return candidates;
    }

    private Map<String, Set<String>> bulkLoadNeighbors(List<MindMapNode> nodes,
                                                       String tenantId) {
        Map<String, Set<String>> result = new HashMap<>();
        for (MindMapNode node : nodes) {
            Set<String> ids = store.neighbors(node.id(), tenantId).stream()
                                   .map(edge -> edge.sourceNodeId().equals(node.id())
                                                ? edge.targetNodeId() : edge.sourceNodeId())
                                   .collect(Collectors.toSet());
            result.put(node.id(), ids);
        }
        return result;
    }

    private Map<String, Set<String>> bulkLoadAliases(List<MindMapNode> nodes, String tenantId) {
        Map<String, Set<String>> result = new HashMap<>();
        for (MindMapNode node : nodes) {
            Set<String> aliases = store.getAliases(node.id(), tenantId);
            if (!aliases.isEmpty()) {
                result.put(node.id(), aliases);
            }
        }
        return result;
    }

    static Map<String, List<MindMapNode>> prefixBucketWithAliases(
            List<MindMapNode> nodes, Map<String, Set<String>> aliasSets) {
        Map<String, List<MindMapNode>> buckets = new HashMap<>();
        for (MindMapNode node : nodes) {
            Set<String> prefixes = new HashSet<>();
            prefixes.add(prefixKey(node.name()));
            Set<String> aliases = aliasSets.getOrDefault(node.id(), Set.of());
            for (String alias : aliases) {
                prefixes.add(prefixKey(alias));
            }
            for (String prefix : prefixes) {
                buckets.computeIfAbsent(prefix, k -> new ArrayList<>()).add(node);
            }
        }
        return buckets;
    }

    private static String prefixKey(String name) {
        String trimmed = name.trim().toLowerCase();
        return trimmed.length() >= 3 ? trimmed.substring(0, 3) : trimmed;
    }

    record AliasMatchResult(double bestSim, boolean exactMatch) {}

    static AliasMatchResult computeAliasSimilarity(String nameA, Set<String> aliasesA,
                                                    String nameB, Set<String> aliasesB) {
        List<String> formsA = new ArrayList<>();
        formsA.add(nameA);
        formsA.addAll(aliasesA);

        List<String> formsB = new ArrayList<>();
        formsB.add(nameB);
        formsB.addAll(aliasesB);

        boolean exactMatch = false;
        double  bestSim    = 0.0;
        for (String a : formsA) {
            for (String b : formsB) {
                if (a.equalsIgnoreCase(b)) {
                    exactMatch = true;
                }
                double sim = JaroWinkler.similarity(a.toLowerCase(), b.toLowerCase());
                if (sim > bestSim) {bestSim = sim;}
            }
        }
        if (exactMatch) {
            bestSim = Math.max(bestSim, 0.95);
        }
        return new AliasMatchResult(bestSim, exactMatch);
    }


    private double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() && b.isEmpty()) {return 0.0;}
        Set<String> intersection = new HashSet<>(a);
        intersection.retainAll(b);
        Set<String> union = new HashSet<>(a);
        union.addAll(b);
        return (double) intersection.size() / union.size();
    }

    private String chooseKeepNode(String id1, String id2, String tenantId) {
        MindMapNode n1 = store.getNode(id1, tenantId);
        MindMapNode n2 = store.getNode(id2, tenantId);
        int         s1 = n1.property("storageStrength").map(Integer::parseInt).orElse(0);
        int         s2 = n2.property("storageStrength").map(Integer::parseInt).orElse(0);
        return s1 >= s2 ? id1 : id2;
    }

    private void flagCandidate(MergeCandidate candidate, String tenantId) {
        try {
            store.updateNode(candidate.nodeId1(),
                             NodeUpdate.empty().withPropertiesToSet(Map.of(
                                     "mergeCandidate", candidate.nodeId2())),
                             tenantId);
            store.updateNode(candidate.nodeId2(),
                             NodeUpdate.empty().withPropertiesToSet(Map.of(
                                     "mergeCandidate", candidate.nodeId1())),
                             tenantId);
        } catch (Exception e) {
            LOG.fine("Could not flag merge candidate: " + e.getMessage());
        }
    }

    private List<String> orderedSubgraphs(String tenantId, List<String> priority) {
        List<String> all = store.listSubgraphs(tenantId).stream()
                                .map(MindMapSubgraph::id).collect(Collectors.toCollection(ArrayList::new));
        List<String> ordered = new ArrayList<>();
        for (String sgId : priority) {
            if (all.remove(sgId)) {ordered.add(sgId);}
        }
        ordered.addAll(all);
        return ordered;
    }
}
