package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognition.inspection.Concern;
import io.casehub.neocortex.cognition.inspection.ConcernStatus;
import io.casehub.neocortex.mindmap.ConsolidationArtifact;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.SubgraphTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

@jakarta.enterprise.context.ApplicationScoped
@jakarta.annotation.Priority(340)
public class ConcernApplicationPhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(
            ConcernApplicationPhase.class.getName());

    private final MindMapStore store;
    private final ConcernWriter concernWriter;
    private final List<ConsolidationArtifact> pendingArtifacts = new ArrayList<>();

    public ConcernApplicationPhase(MindMapStore store, ConcernWriter concernWriter) {
        this.store = store;
        this.concernWriter = concernWriter;
    }

    @jakarta.inject.Inject
    public ConcernApplicationPhase(MindMapStore store,
                                    jakarta.enterprise.inject.Instance<ConcernWriter> concernWriter) {
        this.store = store;
        this.concernWriter = concernWriter.isResolvable() ? concernWriter.get() : null;
    }

    @Override
    public String name() { return "concern-application"; }

    @Override
    public void beginTick() { pendingArtifacts.clear(); }

    @Override
    public List<ConsolidationArtifact> artifacts() {
        var result = List.copyOf(pendingArtifacts);
        pendingArtifacts.clear();
        return result;
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        runWithOutcome(tenantId, subgraphPriority);
    }

    @Override
    public PhaseOutcome runWithOutcome(String tenantId, List<String> subgraphPriority) {
        if (concernWriter == null) {
            pendingArtifacts.add(new ConsolidationArtifact.ConcernApplied(
                    tenantId, 0, 0, Instant.now()));
            return PhaseOutcome.ZERO;
        }
        var allConcerns = concernWriter.loadExistingConcerns(tenantId);
        var accepted = allConcerns.values().stream()
                .filter(c -> c.status() == ConcernStatus.ACCEPTED)
                .toList();

        if (accepted.isEmpty()) {
            pendingArtifacts.add(new ConsolidationArtifact.ConcernApplied(
                    tenantId, 0, 0, Instant.now()));
            return PhaseOutcome.ZERO;
        }

        var registryNodes = store.search(MindMapQuery.of(tenantId, 10_000)
                .withType(SubgraphTypes.CONCERN_REGISTRY));
        Map<String, io.casehub.neocortex.mindmap.MindMapNode> nodesByConcernId = new java.util.HashMap<>();
        for (var node : registryNodes) {
            if (node.name().startsWith("concern:")) {
                nodesByConcernId.put(node.name().substring("concern:".length()), node);
            }
        }

        int applied = 0, skipped = 0;
        int removed = 0, updated = 0;

        for (var concern : accepted) {
            var liveEntityIds = concern.affectedEntityIds().stream()
                    .filter(id -> store.getNode(id, tenantId) != null)
                    .toList();

            if (liveEntityIds.isEmpty()) {
                markStale(concern, nodesByConcernId, tenantId);
                skipped++;
                continue;
            }

            if (liveEntityIds.size() < concern.affectedEntityIds().size()) {
                LOG.warning("Partially stale concern " + concern.concernId()
                        + ": " + (concern.affectedEntityIds().size() - liveEntityIds.size())
                        + " of " + concern.affectedEntityIds().size()
                        + " affected entities no longer exist [tenant=" + tenantId + "]");
            }

            try {
                applyRecommendation(concern, tenantId);
                transitionToApplied(concern, nodesByConcernId, tenantId);
                applied++;
                if (concern.recommendation() == io.casehub.neocortex.cognition.inspection.ConcernRecommendation.REMOVE_NODE) {
                    removed++;
                } else if (concern.recommendation() == io.casehub.neocortex.cognition.inspection.ConcernRecommendation.KEEP_WITH_CAVEAT) {
                    updated++;
                }
            } catch (Exception e) {
                LOG.log(Level.WARNING,
                        "Failed to apply concern " + concern.concernId(), e);
                skipped++;
            }
        }

        pendingArtifacts.add(new ConsolidationArtifact.ConcernApplied(
                tenantId, applied, skipped, Instant.now()));

        LOG.info("Concern application: " + applied + " applied, "
                + skipped + " skipped [tenant=" + tenantId + "]");
        return new PhaseOutcome(0, updated, 0, 0, removed);
    }

    private void applyRecommendation(Concern concern, String tenantId) {
        switch (concern.recommendation()) {
            case REMOVE_NODE -> {
                for (String entityId : concern.affectedEntityIds()) {
                    if (store.getNode(entityId, tenantId) != null) {
                        store.eraseNode(entityId, tenantId);
                    }
                }
            }
            case KEEP_WITH_CAVEAT -> {
                String caveat = "[" + concern.category() + "] " + concern.question();
                for (String entityId : concern.affectedEntityIds()) {
                    if (store.getNode(entityId, tenantId) != null) {
                        store.updateNode(entityId,
                                NodeUpdate.empty().withPropertiesToSet(
                                        Map.of("caveat", caveat)),
                                tenantId);
                    }
                }
            }
            case NEEDS_HUMAN_JUDGMENT -> LOG.warning(
                    "NEEDS_HUMAN_JUDGMENT concern reached ACCEPTED: "
                            + concern.concernId());
        }
    }

    private void transitionToApplied(Concern concern,
                                     Map<String, io.casehub.neocortex.mindmap.MindMapNode> nodesByConcernId,
                                     String tenantId) {
        var node = nodesByConcernId.get(concern.concernId());
        if (node != null) {
            store.updateNode(node.id(),
                    NodeUpdate.empty().withPropertiesToSet(
                            Map.of("status", ConcernStatus.APPLIED.name(),
                                   "applied-at-run", Instant.now().toString())),
                    tenantId);
        }
    }

    private void markStale(Concern concern,
                           Map<String, io.casehub.neocortex.mindmap.MindMapNode> nodesByConcernId,
                           String tenantId) {
        var node = nodesByConcernId.get(concern.concernId());
        if (node != null) {
            store.updateNode(node.id(),
                    NodeUpdate.empty().withPropertiesToSet(
                            Map.of("stale", "true")),
                    tenantId);
        }
    }
}
