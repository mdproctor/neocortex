package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognition.inspection.Concern;
import io.casehub.neocortex.cognition.inspection.ConcernIdentity;
import io.casehub.neocortex.cognition.inspection.ConcernRecommendation;
import io.casehub.neocortex.cognition.inspection.ConcernStatus;
import io.casehub.neocortex.cognition.inspection.FindingCategory;
import io.casehub.neocortex.cognition.inspection.InspectionFinding;
import io.casehub.neocortex.cognition.inspection.RemediationOutcome;
import io.casehub.neocortex.cognition.inspection.RemediationResult;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.intelligence.SubgraphUtils;

import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;
import java.util.stream.Collectors;

public class ConcernWriter {

    private final MindMapStore store;
    private final ConcernSnapshotConfig config;

    public ConcernWriter(MindMapStore store, ConcernSnapshotConfig config) {
        this.store = Objects.requireNonNull(store);
        this.config = Objects.requireNonNull(config);
    }

    public record WriteReport(int newConcerns, int updatedConcerns, int skippedConcerns) {}

    public WriteReport writeConcerns(List<RemediationResult> results,
                                      String tenantId, Instant runTimestamp) {
        Map<String, Concern> existing = loadExistingConcerns(tenantId);
        Map<String, String> nodeIdByConcernId = loadConcernNodeIds(tenantId);
        int created = 0, updated = 0, skipped = 0;

        for (var result : results) {
            if (result.outcome() == RemediationOutcome.RESOLVED
                || result.outcome() == RemediationOutcome.PARTIALLY_RESOLVED) {
                skipped++;
                continue;
            }

            var identity = identityFor(result.finding());
            String cid = identity.concernId();

            if (existing.containsKey(cid)) {
                var ex = existing.get(cid);
                if (ex.status().isTerminal()) {
                    skipped++;
                } else {
                    String nodeId = nodeIdByConcernId.get(cid);
                    if (nodeId != null) {
                        store.updateNode(nodeId,
                                NodeUpdate.empty().withPropertiesToSet(
                                        Map.of("last-updated-at-run", runTimestamp.toString())),
                                tenantId);
                    }
                    updated++;
                }
                continue;
            }

            var recommendation = mapRecommendation(result.outcome(),
                    result.finding().category());
            createConcernNode(cid, result.finding(), recommendation,
                    result.reason(), identity.descriptionHash(),
                    runTimestamp, tenantId);
            created++;
        }

        if (config.depth() == ConcernSnapshotDepth.FULL) {
            writeSnapshot(tenantId, runTimestamp);
        }

        return new WriteReport(created, updated, skipped);
    }

    public Map<String, Concern> loadExistingConcerns(String tenantId) {
        var nodes = store.search(MindMapQuery.of(tenantId, 10_000)
                .withType(SubgraphTypes.CONCERN_REGISTRY));
        Map<String, Concern> concerns = new LinkedHashMap<>();
        for (var node : nodes) {
            if (node.name().startsWith("_concern-snapshot-")) continue;
            if (!node.name().startsWith("concern:")) continue;
            var concern = fromNode(node);
            if (concern != null) concerns.put(concern.concernId(), concern);
        }
        return concerns;
    }

    static ConcernIdentity identityFor(InspectionFinding finding) {
        return new ConcernIdentity(
                finding.category(),
                new TreeSet<>(finding.affectedEntities()),
                finding.description().hashCode());
    }

    static ConcernRecommendation mapRecommendation(RemediationOutcome outcome,
                                                     FindingCategory category) {
        if (outcome == RemediationOutcome.REMOVAL_RECOMMENDED) {
            return switch (category) {
                case NOISE_NODE, ORPHANED_NODE -> ConcernRecommendation.REMOVE_NODE;
                default -> ConcernRecommendation.NEEDS_HUMAN_JUDGMENT;
            };
        }
        return switch (category) {
            case KNOWLEDGE_GAP -> ConcernRecommendation.KEEP_WITH_CAVEAT;
            default -> ConcernRecommendation.NEEDS_HUMAN_JUDGMENT;
        };
    }

    private void createConcernNode(String concernId, InspectionFinding finding,
                                    ConcernRecommendation recommendation,
                                    String llmResponse, int descriptionHash,
                                    Instant runTimestamp, String tenantId) {
        String sgId = SubgraphUtils.ensureSubgraph(store,
                SubgraphTypes.CONCERN_REGISTRY, tenantId);

        Map<String, String> props = new LinkedHashMap<>();
        props.put("category", finding.category().name());
        props.put("status", ConcernStatus.OPEN.name());
        props.put("recommendation", recommendation.name());
        props.put("description", finding.description());
        props.put("question", finding.question());
        props.put("llm-response", llmResponse);
        props.put("affected-entity-ids",
                String.join(",", finding.affectedEntities()));
        props.put("description-hash", String.valueOf(descriptionHash));
        props.put("created-at-run", runTimestamp.toString());
        props.put("last-updated-at-run", runTimestamp.toString());
        props.put("source", "quality-remediation");

        for (var ctx : finding.context().entrySet()) {
            props.put("ctx-" + ctx.getKey(), ctx.getValue());
        }

        store.addNode(NodeInput.of("concern:" + concernId, sgId)
                .withProperties(props)
                .withProvenance("quality-remediation"), tenantId);
    }

    private Map<String, String> loadConcernNodeIds(String tenantId) {
        var nodes = store.search(MindMapQuery.of(tenantId, 10_000)
                .withType(SubgraphTypes.CONCERN_REGISTRY));
        Map<String, String> nodeIdByConcernId = new LinkedHashMap<>();
        for (var node : nodes) {
            if (node.name().startsWith("concern:")) {
                nodeIdByConcernId.put(node.name().substring("concern:".length()), node.id());
            }
        }
        return nodeIdByConcernId;
    }

    private void writeSnapshot(String tenantId, Instant runTimestamp) {
        Map<String, Concern> concerns = loadExistingConcerns(tenantId);
        String sgId = SubgraphUtils.ensureSubgraph(store,
                SubgraphTypes.CONCERN_REGISTRY, tenantId);

        var entries = concerns.values().stream()
                .map(c -> new io.casehub.neocortex.cognition.inspection.ConcernEntry(
                        c.concernId(), c.status(), c.recommendation()))
                .toList();
        var snapshot = new io.casehub.neocortex.cognition.inspection.ConcernSnapshot(
                tenantId, runTimestamp, entries);

        Map<String, String> props = new LinkedHashMap<>();
        props.put("run-timestamp", snapshot.runTimestamp().toString());
        props.put("concern-count", String.valueOf(snapshot.entries().size()));
        for (int i = 0; i < snapshot.entries().size(); i++) {
            var entry = snapshot.entries().get(i);
            props.put("entry-" + i + "-id", entry.concernId());
            props.put("entry-" + i + "-status", entry.status().name());
            props.put("entry-" + i + "-recommendation", entry.recommendation().name());
        }

        store.addNode(NodeInput.of("_concern-snapshot-" + runTimestamp, sgId)
                .withProperties(props)
                .withProvenance("concern-snapshot"), tenantId);

        pruneOldSnapshots(tenantId);
    }

    private void pruneOldSnapshots(String tenantId) {
        var nodes = store.search(MindMapQuery.of(tenantId, 10_000)
                .withType(SubgraphTypes.CONCERN_REGISTRY));
        var snapshots = nodes.stream()
                .filter(n -> n.name().startsWith("_concern-snapshot-"))
                .sorted(Comparator.comparing(MindMapNode::name))
                .collect(Collectors.toList());

        while (snapshots.size() > config.maxSnapshotRetention()) {
            store.eraseNode(snapshots.removeFirst().id(), tenantId);
        }
    }

    private static Concern fromNode(MindMapNode node) {
        var props = node.properties();
        String categoryStr = props.get("category");
        String statusStr = props.get("status");
        String recStr = props.get("recommendation");
        if (categoryStr == null || statusStr == null || recStr == null) return null;

        String concernId = node.name().substring("concern:".length());
        Map<String, String> context = new LinkedHashMap<>();
        for (var entry : props.entrySet()) {
            if (entry.getKey().startsWith("ctx-")) {
                context.put(entry.getKey().substring(4), entry.getValue());
            }
        }

        return new Concern(
                concernId,
                FindingCategory.valueOf(categoryStr),
                ConcernStatus.valueOf(statusStr),
                ConcernRecommendation.valueOf(recStr),
                props.getOrDefault("description", ""),
                props.getOrDefault("question", ""),
                props.getOrDefault("llm-response", ""),
                props.containsKey("affected-entity-ids")
                        ? List.of(props.get("affected-entity-ids").split(","))
                        : List.of(),
                context,
                Instant.parse(props.getOrDefault("created-at-run", Instant.EPOCH.toString())),
                Instant.parse(props.getOrDefault("last-updated-at-run", Instant.EPOCH.toString()))
        );
    }
}
