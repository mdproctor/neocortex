package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.mindmap.AttentionSignal;
import io.casehub.neocortex.mindmap.MindMapEdge;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.MindMapSubgraph;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.SignalCategory;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

@ApplicationScoped
@Priority(280)
public class GoalPrioritizationPhase implements ConsolidationPhase {

    private static final Logger      LOG                   = Logger.getLogger(GoalPrioritizationPhase.class.getName());
    private static final Set<String> IMPORTANCE_EDGE_TYPES = Set.of("contributes-to", "enables");

    private final MindMapStore          store;
    private volatile Clock              clock;
    private final GoalLifecycleConfig   config;
    private final List<AttentionSignal> pendingSignals = new ArrayList<>();
    /** Per-pass guard: one signal per goal and category within a consolidation pass. */
    private final Set<String>           emittedSignals = new HashSet<>();
    private volatile io.casehub.neocortex.cognition.progress.ProgressScope progressScope;
    /**
     * Conditions that are currently true and have already been signalled. A condition that
     * simply persists (a goal that is still urgent, still decaying) is not news; it is
     * signalled again only after it has cleared and come back.
     */
    private final Set<String>           latched        = new HashSet<>();
    private final Set<String>           heldThisPass   = new HashSet<>();

    @Inject
    public GoalPrioritizationPhase(Instance<MindMapStore> store, Instance<GoalLifecycleConfig> config) {
        this.store  = store.isResolvable() ? store.get() : null;
        this.config = config.isResolvable() ? config.get() : null;
        this.clock  = Clock.systemUTC();
    }

    public GoalPrioritizationPhase(MindMapStore store, Clock clock, GoalLifecycleConfig config) {
        this.store  = store;
        this.clock  = clock;
        this.config = config;
    }

    public GoalPrioritizationPhase(MindMapStore store, Clock clock) {
        this(store, clock, null);
    }

    public GoalPrioritizationPhase(MindMapStore store) {
        this(store, Clock.systemUTC(), null);
    }

    @Override
    public void setClock(Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    private double urgencyWeight()              {return config != null ? config.urgencyWeight() : 0.3;}

    private double feasibilityWeight()          {return config != null ? config.feasibilityWeight() : 0.2;}

    private double affectiveWeight()            {return config != null ? config.affectiveWeight() : 0.2;}

    private double importanceWeight()           {return config != null ? config.importanceWeight() : 0.3;}

    private double dormantConfidenceThreshold() {return config != null ? config.dormantConfidenceThreshold() : 0.4;}

    private double abandonConfidenceThreshold() {return config != null ? config.abandonConfidenceThreshold() : 0.2;}

    private double urgencySpikeThreshold()      {return config != null ? config.urgencySpikeThreshold() : 0.7;}

    private double priorityShiftThreshold()     {return config != null ? config.priorityShiftThreshold() : 0.2;}

    @Override
    public void setProgressScope(io.casehub.neocortex.cognition.progress.ProgressScope scope) {
        this.progressScope = scope;
    }

    @Override
    public String name() {
        return "goal-prioritization";
    }

    @Override
    public void beginTick() {
        pendingSignals.clear();
        emittedSignals.clear();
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
        if (store == null) {return PhaseOutcome.ZERO;}

        String goalSgId = findGoalSubgraph(tenantId);
        if (goalSgId == null) {return PhaseOutcome.ZERO;}

        var scope = progressScope != null ? progressScope
                : io.casehub.neocortex.cognition.progress.ProgressScope.NOOP;

        List<MindMapNode> goalNodes = writableGoals(goalSgId, tenantId);
        // Literal status=active on purpose, here and in decay(): the general rule is that a goal with no
        // status is active (GoalStatus), but this phase rewrites priority from a formula with no term for a
        // seeded want's strength and makes a low-confidence goal dormant. Applying the rule here would replace
        // every seeded strength with one common value. Open: docs/research/2026-12-13-motive-system-protocol.md
        // sections 14.4 and 15.2.
        List<MindMapNode> activeGoals = goalNodes.stream()
                                                 .filter(n -> "active".equals(n.property("status").orElse(null)))
                                                 .toList();

        heldThisPass.clear();
        int updated = 0;
        try (var stage = scope.beginSubStage("prioritize",
                "Prioritizing active goals", activeGoals.size())) {
            if (!activeGoals.isEmpty()) {
                updated += prioritize(activeGoals, tenantId);
            }
            stage.item(1, activeGoals.size(), 0,
                    "prioritized " + activeGoals.size() + " active goals");
        }

        try (var stage = scope.beginSubStage("decay",
                "Checking goal decay", goalNodes.size())) {
            updated += decay(goalNodes, tenantId);
            stage.item(1, goalNodes.size(), 0,
                    "checked " + goalNodes.size() + " goals for decay");
        }

        String tenantPrefix = tenantId + "|";
        latched.removeIf(key -> key.startsWith(tenantPrefix) && !heldThisPass.contains(key));
        return new PhaseOutcome(0, updated, 0, 0, 0);
    }

    /** True the first time a condition is seen; false while it continues to hold. */
    private boolean newlyTrue(String tenantId, String key) {
        String scoped = tenantId + "|" + key;
        heldThisPass.add(scoped);
        return latched.add(scoped) && emittedSignals.add(key);
    }

    private int prioritize(List<MindMapNode> activeGoals, String tenantId) {
        Instant now        = clock.instant();
        // Importance is a goal's share of the busiest goal among the same agent's goals. Scaling by the
        // busiest goal in the tenant let one agent's goal edges shrink every other agent's importance.
        Map<String, Integer> maxInboundByOwner = new java.util.HashMap<>();
        for (MindMapNode node : activeGoals) {
            maxInboundByOwner.merge(ownershipKey(node), Math.max(1, countImportanceEdges(node, tenantId)), Math::max);
        }

        for (MindMapNode node : activeGoals) {
            double urgency     = GoalUrgency.computeUrgency(node, now);
            double feasibility = node.property("feasibility").map(Double::parseDouble).orElse(0.0);

            double pleasure         = node.pleasure() != null ? node.pleasure() : 0.0;
            double dominance        = node.dominance() != null ? node.dominance() : 0.0;
            double affectiveValence = (pleasure + dominance + 2.0) / 4.0;

            double importance = (double) countImportanceEdges(node, tenantId)
                                / maxInboundByOwner.getOrDefault(ownershipKey(node), 1);

            double priority = urgencyWeight() * urgency
                              + feasibilityWeight() * feasibility
                              + affectiveWeight() * affectiveValence
                              + importanceWeight() * importance;

            priority = Math.max(0.0, Math.min(1.0, priority));

            String principalId = io.casehub.neocortex.mindmap.NodeOwnership.addressee(node);

            String urgencyKey = node.id() + ":URGENCY_SPIKE";
            if (urgency > urgencySpikeThreshold() && newlyTrue(tenantId, urgencyKey)) {
                pendingSignals.add(new AttentionSignal(
                        principalId, tenantId, SignalCategory.URGENCY_SPIKE,
                        node.id(), node.name(), urgency,
                        "urgency rose to " + String.format("%.2f", urgency)));
            }

            double previousPriority = node.property("priority").map(Double::parseDouble).orElse(0.0);
            String priorityKey = node.id() + ":PRIORITY_SHIFT";
            if (Math.abs(priority - previousPriority) > priorityShiftThreshold() && emittedSignals.add(priorityKey)) {
                pendingSignals.add(new AttentionSignal(
                        principalId, tenantId, SignalCategory.PRIORITY_SHIFT,
                        node.id(), node.name(), Math.abs(priority - previousPriority),
                        "priority shifted from " + String.format("%.2f", previousPriority) + " to " + String.format("%.2f", priority)));
            }

            store.updateNode(node.id(),
                             NodeUpdate.empty().withPropertiesToSet(
                                     Map.of("priority", Double.toString(priority),
                                            "importance", Double.toString(importance))),
                             tenantId);
        }
        return activeGoals.size();
    }

    private int decay(List<MindMapNode> allGoalNodes, String tenantId) {
        int updated = 0;
        for (MindMapNode node : allGoalNodes) {
            if (!"active".equals(node.property("status").orElse(null))) {continue;}

            Confidence conf = node.confidence();
            if (conf == null || conf.value() >= dormantConfidenceThreshold()) {continue;}

            boolean isLinked    = node.property("eidos-goal-name").isPresent();
            String  principalId = io.casehub.neocortex.mindmap.NodeOwnership.addressee(node);

            String decayKey = node.id() + ":DECAY_DETECTED";
            if (conf.value() < abandonConfidenceThreshold()) {
                if (isLinked) {
                    store.updateNode(node.id(),
                                     NodeUpdate.empty().withPropertiesToSet(
                                             Map.of("decay-signal", "abandon")),
                                     tenantId);
                } else {
                    store.updateNode(node.id(),
                                     NodeUpdate.empty().withPropertiesToSet(
                                             Map.of("status", "abandoned",
                                                    "abandonment-reason", "Extended inactivity with declining affect")),
                                     tenantId);
                }
                updated++;
                if (newlyTrue(tenantId, decayKey)) {
                    pendingSignals.add(new AttentionSignal(
                            principalId, tenantId, SignalCategory.DECAY_DETECTED,
                            node.id(), node.name(), 1.0 - conf.value(),
                            "goal abandoned — confidence " + String.format("%.2f", conf.value())));
                }
                LOG.fine("Decay: abandoned goal '" + node.name() + "'");
            } else {
                if (isLinked) {
                    store.updateNode(node.id(),
                                     NodeUpdate.empty().withPropertiesToSet(
                                             Map.of("decay-signal", "dormant")),
                                     tenantId);
                } else {
                    store.updateNode(node.id(),
                                     NodeUpdate.empty().withPropertiesToSet(
                                             Map.of("status", "dormant")),
                                     tenantId);
                }
                updated++;
                if (newlyTrue(tenantId, decayKey)) {
                    pendingSignals.add(new AttentionSignal(
                            principalId, tenantId, SignalCategory.DECAY_DETECTED,
                            node.id(), node.name(), 1.0 - conf.value(),
                            "goal dormant — confidence " + String.format("%.2f", conf.value())));
                }
                LOG.fine("Decay: dormant goal '" + node.name() + "'");
            }
        }
        return updated;
    }

    /** Goals are ranked against goals in the same ownership: one agent's, the public ones, the ownerless. */
    private static String ownershipKey(MindMapNode node) {
        String owner = io.casehub.neocortex.mindmap.NodeOwnership.owner(node);
        if (owner != null) {return "agent:" + owner;}
        return io.casehub.neocortex.mindmap.NodeOwnership.isPublic(node) ? "public" : "none";
    }

        private int countImportanceEdges(MindMapNode node, String tenantId) {
        int count = 0;
        for (String edgeType : IMPORTANCE_EDGE_TYPES) {
            List<MindMapEdge> edges = store.neighbors(node.id(), edgeType, tenantId);
            count += edges.stream()
                          .filter(e -> e.targetNodeId().equals(node.id()))
                          .count();
        }
        return count;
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
