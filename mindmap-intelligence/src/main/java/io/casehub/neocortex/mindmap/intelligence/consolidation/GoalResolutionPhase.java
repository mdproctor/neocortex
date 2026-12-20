package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.mindmap.AttentionSignal;
import io.casehub.neocortex.mindmap.JaroWinkler;
import io.casehub.neocortex.mindmap.CognitiveGoalDecomposer;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.GoalDecompositionResult;
import io.casehub.neocortex.mindmap.GoalLifecycleProvider;
import io.casehub.neocortex.mindmap.GoalTier;
import io.casehub.neocortex.mindmap.MindMapEdge;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.MindMapSubgraph;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.SignalCategory;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

@ApplicationScoped
@Priority(260)
public class GoalResolutionPhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(GoalResolutionPhase.class.getName());
    private static final Set<String> DISTANT_HORIZONS = Set.of("aspirational", "long");
    private static final Set<String> DAG_EDGE_TYPES = Set.of("blocks", "requires", "decomposes-into");
    private static final Set<String> RESOLVED_STATUSES = Set.of("completed", "abandoned");

    private final MindMapStore store;
    private final CognitiveGoalDecomposer decomposer;
    private final GoalLifecycleProvider lifecycleProvider;
    private final List<AttentionSignal> pendingSignals = new ArrayList<>();
    private int _nodesAdded, _nodesUpdated, _edgesAdded, _nodesMerged, _nodesRemoved;
    private volatile io.casehub.neocortex.cognition.progress.ProgressScope progressScope;

    @Inject
    public GoalResolutionPhase(Instance<MindMapStore> store,
                                Instance<CognitiveGoalDecomposer> decomposer,
                                Instance<GoalLifecycleProvider> lifecycleProvider) {
        this.store = store.isResolvable() ? store.get() : null;
        this.decomposer = decomposer.isResolvable() ? decomposer.get() : null;
        this.lifecycleProvider = lifecycleProvider.isResolvable() ? lifecycleProvider.get() : null;
    }

    public GoalResolutionPhase(MindMapStore store,
                         CognitiveGoalDecomposer decomposer,
                         GoalLifecycleProvider lifecycleProvider) {
        this.store = store;
        this.decomposer = decomposer;
        this.lifecycleProvider = lifecycleProvider;
    }

    /** Forwards the scheduler's pipeline to an LLM-backed decomposer. */
    @Override
    public void setSessionPipeline(io.casehub.platform.agent.session.SessionPipeline pipeline) {
        if (decomposer instanceof io.casehub.neocortex.mindmap.intelligence.goal.SessionPipelineAware aware) {
            aware.setSessionPipeline(pipeline);
        }
    }

    private volatile java.time.Clock clock = java.time.Clock.systemUTC();

    /** Clock used for every time-dependent decision; replace it to replay deterministically. */
    @Override
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    @Override
    public String name() {
        return "goal-resolution";
    }

    @Override
    public void setProgressScope(io.casehub.neocortex.cognition.progress.ProgressScope scope) {
        this.progressScope = scope;
    }

    @Override
    public void beginTick() {
        pendingSignals.clear();
    }

    @Override
    public List<AttentionSignal> signals() {
        var result = List.copyOf(pendingSignals);
        pendingSignals.clear();
        return result;
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        runWithOutcome(tenantId, subgraphPriority);
    }

    @Override
    public PhaseOutcome runWithOutcome(String tenantId, List<String> subgraphPriority) {
        _nodesAdded = 0; _nodesUpdated = 0; _edgesAdded = 0; _nodesMerged = 0; _nodesRemoved = 0;
        if (store == null) {return PhaseOutcome.ZERO;}

        String goalSgId = findGoalSubgraph(tenantId);
        if (goalSgId == null) {return PhaseOutcome.ZERO;}

        List<MindMapNode> goalNodes = writableGoals(goalSgId, tenantId);
        if (goalNodes.isEmpty()) {return PhaseOutcome.ZERO;}

        var scope = progressScope != null ? progressScope
                : io.casehub.neocortex.cognition.progress.ProgressScope.NOOP;

        try (var stage = scope.beginSubStage("resolve", "Resolving goals", goalNodes.size())) {
            prune(goalNodes, tenantId);
            stage.item(1, 1, 0, "pruned distant sub-goals");
            expand(tenantId, goalSgId);
            stage.item(2, 2, 0, "expanded urgent goals");
            merge(tenantId, goalSgId);
            stage.item(3, 3, 0, "merged duplicate sub-goals");
            revise(tenantId, goalSgId);
            stage.item(4, 4, 0, "revised blocked goals");
            sync(tenantId, goalSgId);
            stage.item(5, 5, 0, "synced lifecycle states");
            computeProgress(tenantId, goalSgId);
            stage.item(6, 6, 0, "computed goal progress");
        }
        return new PhaseOutcome(_nodesAdded, _nodesUpdated, _edgesAdded, _nodesMerged, _nodesRemoved);
    }

    private void prune(List<MindMapNode> goalNodes, String tenantId) {
        for (MindMapNode node : goalNodes) {
            String resolution = node.property("resolution").orElse(null);
            if (!"high".equals(resolution) && !"medium".equals(resolution)) continue;

            String horizon = node.property("horizon").orElse(null);
            if (horizon == null || !DISTANT_HORIZONS.contains(horizon)) continue;

            double urgency = node.property("urgency").map(Double::parseDouble).orElse(0.0);
            if (urgency > 0.7) continue;

            List<MindMapEdge> decomposeEdges = store.neighbors(node.id(), "decomposes-into", tenantId)
                    .stream()
                    .filter(e -> e.sourceNodeId().equals(node.id()))
                    .toList();

            if (decomposeEdges.isEmpty()) continue;

            for (MindMapEdge edge : decomposeEdges) {
                try {
                    store.eraseNode(edge.targetNodeId(), tenantId);
                    _nodesRemoved++;
                } catch (Exception e) {
                    LOG.fine("Could not remove sub-goal: " + e.getMessage());
                }
            }

            store.updateNode(node.id(),
                    NodeUpdate.empty().withPropertiesToSet(Map.of("resolution", "low")),
                    tenantId);
            _nodesUpdated++;
            LOG.fine("Pruned sub-goals for distant goal: " + node.name());
        }
    }

    private void expand(String tenantId, String goalSgId) {
        if (decomposer == null) {return;}

        List<MindMapNode> goalNodes = writableGoals(goalSgId, tenantId);
        for (MindMapNode node : goalNodes) {
            String resolution = node.property("resolution").orElse("low");
            if ("high".equals(resolution)) {continue;}

            double urgency = node.property("urgency").map(Double::parseDouble).orElse(0.0);
            if (urgency <= 0.7) {continue;}

            String description = node.property("description").orElse(node.name());
            // Context for the decomposer: the other goals in the same ownership as this one (the same
            // agent's, or the public ones for a public goal). Never another agent's goals.
            List<MindMapNode> contextNodes = goalNodes.stream()
                                                      .filter(n -> !n.id().equals(node.id()))
                                                      .filter(n -> io.casehub.neocortex.mindmap.NodeOwnership.sameOwnership(n, node))
                                                      .toList();

            GoalDecompositionResult result = decomposer.decompose(description, contextNodes, tenantId);
            if (result.subGoals().isEmpty()) {continue;}

            Map<String, String> nameToId = new HashMap<>();
            nameToId.put(description, node.id());

            for (GoalDecompositionResult.SubGoal subGoal : result.subGoals()) {
                Map<String, String> props = new HashMap<>(subGoal.properties());
                props.put("description", subGoal.description());
                props.put("status", "active");
                if (subGoal.suggestedHorizon() != null) {
                    props.put("horizon", subGoal.suggestedHorizon());
                }
                props.put("goal-tier", GoalTier.fromHorizon(subGoal.suggestedHorizon()).name());
                node.property("contentDomain").ifPresent(d -> props.putIfAbsent("contentDomain", d));
                node.property("motivationOrigin").ifPresent(o -> props.putIfAbsent("motivationOrigin", o));

                // A sub-goal belongs to whoever the goal belongs to (and is public only if the goal is).
                String owner = io.casehub.neocortex.mindmap.NodeOwnership.owner(node);
                NodeInput subInput = NodeInput.of(subGoal.description(), goalSgId);
                if (owner != null) {
                    props.put(io.casehub.neocortex.cognitive.AgentVisibility.AGENT_ID, owner);
                    subInput = subInput.withPrincipalId(io.casehub.platform.api.identity.PrincipalId.agent(owner));
                }
                if (io.casehub.neocortex.mindmap.NodeOwnership.isPublic(node)) {
                    props.put(io.casehub.neocortex.cognitive.AgentVisibility.PROPERTY,
                              io.casehub.neocortex.cognitive.AgentVisibility.PUBLIC);
                }
                String subId = store.addNode(subInput.withProperties(props), tenantId);
                _nodesAdded++;
                nameToId.put(subGoal.description(), subId);
            }

            for (GoalDecompositionResult.GoalRelationship rel : result.relationships()) {
                String sourceId = nameToId.get(rel.sourceDescription());
                String targetId = nameToId.get(rel.targetDescription());
                if (sourceId != null && targetId != null) {
                    store.addEdge(EdgeInput.of(sourceId, targetId, rel.edgeType()), tenantId);
                    _edgesAdded++;
                }
            }

            store.updateNode(node.id(),
                             NodeUpdate.empty().withPropertiesToSet(Map.of("resolution", "high")),
                             tenantId);
            _nodesUpdated++;
            LOG.fine("Expanded goal: " + node.name() + " into " + result.subGoals().size() + " sub-goals");
        }
    }

    private void merge(String tenantId, String goalSgId) {
        List<MindMapNode> goalNodes = writableGoals(goalSgId, tenantId);
        if (goalNodes.size() <= 1) {return;}

        Map<String, List<String>> parentsByChild = new HashMap<>();
        for (MindMapNode node : goalNodes) {
            List<MindMapEdge> decomposeEdges = store.neighbors(node.id(), "decomposes-into", tenantId)
                                                    .stream()
                                                    .filter(e -> e.sourceNodeId().equals(node.id()))
                                                    .toList();
            for (MindMapEdge edge : decomposeEdges) {
                parentsByChild.computeIfAbsent(edge.targetNodeId(), k -> new ArrayList<>())
                              .add(node.id());
            }
        }

        Set<String> merged = new HashSet<>();
        List<MindMapNode> childNodes = goalNodes.stream()
                                                .filter(n -> parentsByChild.containsKey(n.id()))
                                                .toList();

        for (int i = 0; i < childNodes.size(); i++) {
            MindMapNode a = childNodes.get(i);
            if (merged.contains(a.id())) {continue;}

            for (int j = i + 1; j < childNodes.size(); j++) {
                MindMapNode b = childNodes.get(j);
                if (merged.contains(b.id())) {continue;}

                // Sub-goals of two different agents are never merged, however alike their names.
                if (!io.casehub.neocortex.mindmap.NodeOwnership.sameOwnership(a, b)) continue;

                double similarity = JaroWinkler.similarity(a.name(), b.name());
                if (similarity < 0.90) continue;

                Set<String> wordsA = contentWords(a.name());
                Set<String> wordsB = contentWords(b.name());
                if (jaccard(wordsA, wordsB) < 0.67) continue;
                // Two names that each carry a word the other lacks ("buy the milk" /
                // "buy the bread") are about different things, however much else they share.
                if (!wordsB.containsAll(wordsA) && !wordsA.containsAll(wordsB)) continue;

                String domainA = a.property("contentDomain").orElse(null);
                String domainB = b.property("contentDomain").orElse(null);
                boolean domainCompatible = java.util.Objects.equals(domainA, domainB);
                if (domainCompatible) {
                    try {
                        store.mergeNodes(a.id(), b.id(), tenantId);
                        _nodesMerged++;
                        merged.add(b.id());

                        List<String> parentsOfB = parentsByChild.getOrDefault(b.id(), List.of());
                        for (String parentId : parentsOfB) {
                            boolean alreadyLinked = store.neighbors(a.id(), "contributes-to", tenantId)
                                                         .stream()
                                                         .anyMatch(e -> e.targetNodeId().equals(parentId)
                                                                        || e.sourceNodeId().equals(parentId));
                            if (!alreadyLinked) {
                                store.addEdge(EdgeInput.of(a.id(), parentId, "contributes-to"), tenantId);
                            }
                        }
                        LOG.fine("Merged sub-goals: " + a.name() + " and " + b.name());
                    } catch (Exception e) {
                        LOG.fine("Could not merge sub-goals: " + e.getMessage());
                    }
                }
            }
        }
    }

    private static final Set<String> FUNCTION_WORDS = Set.of(
            "a", "an", "the", "to", "of", "for", "in", "on", "at", "and", "or", "with", "by", "from", "my", "our");

    /** Lower-cased words of a goal name, without the function words that say nothing about it. */
    private static Set<String> contentWords(String name) {
        Set<String> words = new HashSet<>();
        for (String word : name.toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (!word.isEmpty() && !FUNCTION_WORDS.contains(word)) {words.add(word);}
        }
        return words;
    }

    private static double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() && b.isEmpty()) {return 1.0;}
        long intersection = a.stream().filter(b::contains).count();
        long union        = a.size() + b.size() - intersection;
        return union == 0 ? 0.0 : (double) intersection / union;
    }


    private void revise(String tenantId, String goalSgId) {
        List<MindMapNode> goalNodes = writableGoals(goalSgId, tenantId);

        for (MindMapNode node : goalNodes) {
            if (!"blocked".equals(node.property("status").orElse(null))) continue;

            List<MindMapEdge> blockingEdges = store.neighbors(node.id(), "blocks", tenantId)
                    .stream()
                    .filter(e -> e.targetNodeId().equals(node.id()))
                    .toList();

            boolean allResolved = !blockingEdges.isEmpty() && blockingEdges.stream().allMatch(edge -> {
                MindMapNode blocker = store.getNode(edge.sourceNodeId(), tenantId);
                if (blocker == null) return true;
                String status = blocker.property("status").orElse("active");
                return RESOLVED_STATUSES.contains(status);
            });

            if (allResolved) {
                store.updateNode(node.id(),
                        NodeUpdate.empty().withPropertiesToSet(Map.of("status", "active")),
                        tenantId);
                _nodesUpdated++;
                pendingSignals.add(new AttentionSignal(
                    node.property("agent-id").orElse(null), tenantId,
                    SignalCategory.BLOCKER_RESOLVED, node.id(), node.name(),
                    0.8, "all blockers resolved — goal unblocked"));
                LOG.fine("Unblocked goal: " + node.name());
            }
        }

        detectAndBreakCycles(tenantId, goalSgId);
    }

    private void detectAndBreakCycles(String tenantId, String goalSgId) {
        List<MindMapNode> goalNodes = writableGoals(goalSgId, tenantId);
        Map<String, List<MindMapEdge>> outgoingBySource = new HashMap<>();

        for (MindMapNode node : goalNodes) {
            for (String edgeType : DAG_EDGE_TYPES) {
                List<MindMapEdge> edges = store.neighbors(node.id(), edgeType, tenantId)
                        .stream()
                        .filter(e -> e.sourceNodeId().equals(node.id()))
                        .toList();
                outgoingBySource.computeIfAbsent(node.id(), k -> new ArrayList<>()).addAll(edges);
            }
        }

        for (MindMapNode node : goalNodes) {
            Set<String> visited = new HashSet<>();
            ArrayDeque<String> stack = new ArrayDeque<>();
            stack.push(node.id());
            visited.add(node.id());

            while (!stack.isEmpty()) {
                String current = stack.pop();
                List<MindMapEdge> outgoing = outgoingBySource.getOrDefault(current, List.of());
                for (MindMapEdge edge : outgoing) {
                    String target = edge.targetNodeId();
                    if (target.equals(node.id()) && !current.equals(node.id())) {
                        store.removeEdge(edge.id(), tenantId);
                        LOG.warning("Removed cyclic edge: " + edge.edgeType()
                                + " from " + current + " to " + target);
                        return;
                    }
                    if (visited.add(target)) {
                        stack.push(target);
                    }
                }
            }
        }
    }

    private void sync(String tenantId, String goalSgId) {
        if (lifecycleProvider == null) return;

        List<MindMapNode> goalNodes = writableGoals(goalSgId, tenantId);

        Map<String, List<MindMapNode>> byAgent = new HashMap<>();
        for (MindMapNode node : goalNodes) {
            String eidosName = node.property("eidos-goal-name").orElse(null);
            if (eidosName == null) continue;

            String agentId = node.principalId() != null ? node.principalId().id() : "default";
            byAgent.computeIfAbsent(agentId, k -> new ArrayList<>()).add(node);
        }

        for (var entry : byAgent.entrySet()) {
            Map<String, String> states = lifecycleProvider.getLifecycleStates(entry.getKey(), tenantId);
            if (states.isEmpty()) continue;

            for (MindMapNode node : entry.getValue()) {
                String eidosName = node.property("eidos-goal-name").orElse(null);
                String newStatus = states.get(eidosName);
                if (newStatus == null) continue;

                Map<String, String> propsToSet = new HashMap<>();
                propsToSet.put("status", newStatus);
                if (!newStatus.equals(node.property("status").orElse(null))) {
                    // A lifecycle change reported by the goal's owner is activity on the goal.
                    propsToSet.putAll(io.casehub.neocortex.mindmap.NodeActivity.observed(node, clock.instant()).propertiesToSet());
                }

                Set<String> propsToRemove = new HashSet<>();
                if (node.property("decay-signal").isPresent()) {
                    propsToRemove.add("decay-signal");
                }

                store.updateNode(node.id(),
                        NodeUpdate.empty()
                                .withPropertiesToSet(propsToSet)
                                .withPropertiesToRemove(propsToRemove),
                        tenantId);
                _nodesUpdated++;
                LOG.fine("Synced goal '" + node.name() + "' status to: " + newStatus);
            }
        }
    }


    private void computeProgress(String tenantId, String goalSgId) {
        List<MindMapNode> goalNodes = writableGoals(goalSgId, tenantId);

        Map<String, MindMapNode>  nodeMap     = new HashMap<>();
        Map<String, List<String>> childrenMap = new HashMap<>();
        for (MindMapNode node : goalNodes) {
            nodeMap.put(node.id(), node);
        }

        for (MindMapNode node : goalNodes) {
            List<MindMapEdge> decompEdges = store.neighbors(node.id(), "decomposes-into", tenantId)
                                                 .stream()
                                                 .filter(e -> e.sourceNodeId().equals(node.id()))
                                                 .toList();
            if (!decompEdges.isEmpty()) {
                childrenMap.put(node.id(), decompEdges.stream()
                                                      .map(MindMapEdge::targetNodeId)
                                                      .toList());
            }
        }

        if (childrenMap.isEmpty()) {return;}

        Map<String, Double> cache = new HashMap<>();
        for (String parentId : childrenMap.keySet()) {
            double progress = effectiveProgress(parentId, childrenMap, nodeMap, cache, new HashSet<>());
            MindMapNode parent = nodeMap.get(parentId);
            double previous = parent == null ? 0.0 : parent.property("progress").map(v -> {
                try { return Double.parseDouble(v); } catch (NumberFormatException e) { return 0.0; }
            }).orElse(0.0);
            String formatted = String.format(java.util.Locale.ROOT, "%.2f", progress);
            if (parent != null && formatted.equals(parent.property("progress").orElse(null))) {continue;}
            Map<String, String> props = new HashMap<>();
            props.put("progress", formatted);
            // Progress is work on the goal: a re-observation that refreshes its confidence decay.
            if (parent != null && progress > previous + 1e-9) {
                props.putAll(io.casehub.neocortex.mindmap.NodeActivity.observed(parent, clock.instant()).propertiesToSet());
            }
            store.updateNode(parentId, NodeUpdate.empty().withPropertiesToSet(props), tenantId);
            _nodesUpdated++;
        }
    }

    private double effectiveProgress(String nodeId, Map<String, List<String>> childrenMap,
                                     Map<String, MindMapNode> nodeMap, Map<String, Double> cache,
                                     Set<String> visited) {
        if (cache.containsKey(nodeId)) {return cache.get(nodeId);}
        if (!visited.add(nodeId)) {return 0.0;}

        List<String> children = childrenMap.get(nodeId);
        if (children == null || children.isEmpty()) {
            MindMapNode node     = nodeMap.get(nodeId);
            double      progress = node != null && "completed".equals(node.property("status").orElse(null)) ? 1.0 : 0.0;
            cache.put(nodeId, progress);
            return progress;
        }

        double sum = 0.0;
        for (String childId : children) {
            sum += effectiveProgress(childId, childrenMap, nodeMap, cache, visited);
        }
        double progress = sum / children.size();
        cache.put(nodeId, progress);
        return progress;
    }

    private String findGoalSubgraph(String tenantId) {
        for (MindMapSubgraph sg : store.listSubgraphs(tenantId)) {
            if (SubgraphTypes.GOAL.equals(sg.type())) {
                return sg.id();
            }
        }
        return null;
    }

    /**
     * The goal nodes this phase may write. A node marked {@code visibility=public} is read by all
     * agents and written only by the host, so it is left out: this phase never expands, prunes,
     * revises, re-prioritises or re-scores it.
     * Provenance: engineering choice — access control, not a claim about minds.
     */
    private List<MindMapNode> writableGoals(String goalSgId, String tenantId) {
        return store.nodesIn(goalSgId, tenantId).stream()
                    .filter(n -> !io.casehub.neocortex.mindmap.NodeOwnership.isPublic(n))
                    .toList();
    }
}
