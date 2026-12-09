package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.JsonNode;
import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapStore;

final class GoalLinkagePhase {

    private GoalLinkagePhase() {}

    static void execute(JsonNode nodesArray, MindMapStore store, String tenantId,
                        ImportContext ctx, String subjectName) {
        if (nodesArray == null || !nodesArray.isArray()) return;
        String subjectId = ctx.getNodeId(subjectName);
        if (subjectId == null) return;

        int count = 0;
        for (JsonNode node : nodesArray) {
            String type = node.path("subgraph_type").asText("");
            if (!"goal".equals(type)) continue;
            String goalName = node.get("name").asText();
            String goalId = ctx.getNodeId(goalName);
            if (goalId == null || goalId.equals(subjectId)) continue;

            store.addEdge(EdgeInput.of(subjectId, goalId, "pursues")
                    .withConfidence(new Confidence(ConfidenceOrigin.INFERRED, 0.7, null)), tenantId);
            ctx.addEdgeType("pursues");
            count++;
        }
        ctx.stats().edgeCount += count;
    }
}
