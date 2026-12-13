package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeUpdate;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import java.util.List;
import java.util.Map;

@ApplicationScoped
@Priority(10)
public class AccessFrequencyPhase implements ConsolidationPhase {

    private final MindMapStore store;
    private final RetrievalAccessTracker tracker;
    private volatile java.time.Clock clock = java.time.Clock.systemUTC();

    @Inject
    public AccessFrequencyPhase(MindMapStore store, RetrievalAccessTracker tracker) {
        this.store = store;
        this.tracker = tracker;
    }

    /** Also passes {@code clock} to the access tracker, so access times and fallbacks agree. */
    @Override
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
        if (tracker != null) {tracker.setClock(clock);}
    }

    @Override
    public String name() {
        return "access-frequency";
    }

    private AccessSnapshot cachedSnapshot;
    private long lastSnapshotTick;
    private long currentTick;
    private int lastNodesUpdated;

    @Override
    public void beginTick() {
        currentTick++;
        lastNodesUpdated = 0;
    }

    @Override
    public PhaseOutcome runWithOutcome(String tenantId, List<String> subgraphPriority) {
        run(tenantId, subgraphPriority);
        return new PhaseOutcome(0, lastNodesUpdated, 0, 0, 0);
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        if (lastSnapshotTick < currentTick) {
            cachedSnapshot = tracker.swapAndReset();
            lastSnapshotTick = currentTick;
        }
        var snapshot = cachedSnapshot;
        if (snapshot == null || snapshot.counts().isEmpty()) return;

        for (var entry : snapshot.counts().entrySet()) {
            String nodeId = entry.getKey();
            long increment = entry.getValue();
            try {
                var node = store.getNode(nodeId, tenantId);
                if (node == null) continue;
                int existing = node.property("storageStrength")
                    .map(Integer::parseInt).orElse(0);
                int newStrength = existing + (int) increment;
                String lastAccessed = snapshot.lastAccessTimes()
                    .containsKey(nodeId)
                    ? snapshot.lastAccessTimes().get(nodeId).toString()
                    : clock.instant().toString();
                store.updateNode(nodeId,
                    NodeUpdate.empty().withPropertiesToSet(Map.of(
                        "storageStrength", String.valueOf(newStrength),
                        "lastAccessed", lastAccessed)),
                    tenantId);
                lastNodesUpdated++;
            } catch (Exception e) {
                // node may have been erased between snapshot and flush
            }
        }
    }
}
