package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.memory.MemoryScanRequest;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeUpdate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

@jakarta.enterprise.context.ApplicationScoped
@jakarta.annotation.Priority(300)
public class ConfidenceCalibrationPhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(
            ConfidenceCalibrationPhase.class.getName());

    private final MindMapStore store;
    private final CaseMemoryStore memoryStore;
    private final ConfidenceCalibrationConfig config;
    private volatile io.casehub.neocortex.cognition.progress.ProgressScope progressScope;

    public ConfidenceCalibrationPhase(MindMapStore store, CaseMemoryStore memoryStore,
                                      ConfidenceCalibrationConfig config) {
        this.store = store;
        this.memoryStore = memoryStore;
        this.config = config;
    }

    @jakarta.inject.Inject
    public ConfidenceCalibrationPhase(MindMapStore store, CaseMemoryStore memoryStore,
                                      jakarta.enterprise.inject.Instance<ConfidenceCalibrationConfig> config) {
        this.store       = store;
        this.memoryStore = memoryStore;
        ConfidenceCalibrationConfig c = config.isResolvable() ? config.get() : null;
        this.config = c != null ? c : new ConfidenceCalibrationConfig(10, 5, 3, 0.4, 0.4, 0.2);
    }


    @Override
    public String name() {
        return "confidence-calibration";
    }

    @Override
    public void setProgressScope(io.casehub.neocortex.cognition.progress.ProgressScope scope) {
        this.progressScope = scope;
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        runWithOutcome(tenantId, subgraphPriority);
    }

    @Override
    public PhaseOutcome runWithOutcome(String tenantId, List<String> subgraphPriority) {
        var scope = progressScope != null ? progressScope
                : io.casehub.neocortex.cognition.progress.ProgressScope.NOOP;

        Map<String, Integer> mentionCache = buildMentionCache(tenantId);

        var subgraphs = store.listSubgraphs(tenantId);

        List<MindMapNode> allNodes;
        try (var discover = scope.beginSubStage("discover",
                "Scanning nodes for calibration", 0)) {
            allNodes = subgraphs.stream()
                    .flatMap(sg -> store.nodesIn(sg.id(), tenantId).stream())
                    .toList();
            discover.item(1, allNodes.size(), 0,
                    "found " + allNodes.size() + " nodes across " + subgraphs.size() + " subgraphs");
        }

        if (allNodes.isEmpty()) return PhaseOutcome.ZERO;

        int updated = 0;
        int failed = 0;
        try (var resolve = scope.beginSubStage("resolve",
                "Calibrating confidence", allNodes.size())) {
            int processed = 0;
            for (MindMapNode node : allNodes) {
                int edgeCount = store.neighbors(node.id(), tenantId).size();
                int mentionCount = mentionCache.getOrDefault(node.name().toLowerCase(), 0);
                var sourceProp = node.property("source-passages");
                boolean hasSourceDiversity = sourceProp.isPresent();
                int sourceCount = sourceProp.map(s -> s.split(",").length).orElse(0);

                double corroboration = computeCorroboration(
                        edgeCount, mentionCount, sourceCount, hasSourceDiversity);

                Confidence original = node.confidence();
                double newValue;
                if (original.origin() == ConfidenceOrigin.STATED) {
                    newValue = Math.max(original.value(), corroboration);
                } else {
                    newValue = corroboration;
                }

                processed++;
                if (Math.abs(newValue - original.value()) > 1e-9) {
                    store.updateNode(node.id(),
                            NodeUpdate.empty()
                                    .withConfidence(original.withValue(newValue))
                                    .withPropertiesToSet(
                                            Map.of("confidence-calibrated", "true")),
                            tenantId);
                    updated++;
                }
                resolve.item(processed, updated, failed, node.name());
            }
        }

        LOG.info("Confidence calibration: " + updated + " of " + allNodes.size()
                + " nodes updated [tenant=" + tenantId + "]");
        return new PhaseOutcome(0, updated, 0, 0, 0);
    }

    Map<String, Integer> buildMentionCache(String tenantId) {
        Map<String, Integer> cache = new HashMap<>();
        String cursor = null;
        while (true) {
            var request = new MemoryScanRequest(tenantId, "experience",
                    null, null, 500, cursor);
            List<Memory> page = memoryStore.scan(request);
            if (page.isEmpty()) break;
            for (Memory mem : page) {
                String related = mem.attributes().getOrDefault("related_entities", "");
                if (related.isBlank()) continue;
                for (String part : related.split(",")) {
                    String name = part.strip().toLowerCase();
                    if (!name.isEmpty()) {
                        cache.merge(name, 1, Integer::sum);
                    }
                }
            }
            cursor = page.getLast().memoryId();
        }
        return cache;
    }

    double computeCorroboration(int edgeCount, int mentionCount,
                                int sourceCount, boolean hasSourceDiversity) {
        double edgeScore = Math.min(1.0, (double) edgeCount / config.edgeSaturation());
        double mentionScore = Math.min(1.0, (double) mentionCount / config.mentionSaturation());

        if (hasSourceDiversity) {
            double diversityScore = Math.min(1.0, (double) sourceCount / config.sourceSaturation());
            return config.edgeWeight() * edgeScore
                    + config.mentionWeight() * mentionScore
                    + config.diversityWeight() * diversityScore;
        }

        double totalWeight = config.edgeWeight() + config.mentionWeight();
        return (config.edgeWeight() / totalWeight) * edgeScore
                + (config.mentionWeight() / totalWeight) * mentionScore;
    }
}
