package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.JsonNode;
import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapStore;

import java.util.ArrayList;
import java.util.HashSet;

final class CooccurrenceEdgePhase {

    private CooccurrenceEdgePhase() {}

    static void execute(JsonNode memoriesArray, MindMapStore store, String tenantId, ImportContext ctx) {
        if (memoriesArray == null || !memoriesArray.isArray()) return;
        var createdPairs = new HashSet<String>();
        int count = 0;

        for (JsonNode mem : memoriesArray) {
            JsonNode relatedNode = mem.get("related_entities");
            if (relatedNode == null || !relatedNode.isArray() || relatedNode.isEmpty()) continue;

            var entities = new ArrayList<String>();
            for (JsonNode re : relatedNode) {
                String name = re.asText().trim().toLowerCase();
                if (!name.isEmpty() && ctx.getNodeId(name) != null) entities.add(name);
            }
            if (entities.size() < 2) continue;

            for (int i = 0; i < entities.size(); i++) {
                for (int j = i + 1; j < entities.size(); j++) {
                    String a = entities.get(i);
                    String b = entities.get(j);
                    String pairKey = a.compareTo(b) < 0 ? a + "|" + b : b + "|" + a;
                    if (!createdPairs.add(pairKey)) continue;

                    String sourceId = ctx.getNodeId(a);
                    String targetId = ctx.getNodeId(b);
                    if (sourceId == null || targetId == null) continue;

                    store.addEdge(EdgeInput.of(sourceId, targetId, "associated-with")
                            .withConfidence(new Confidence(ConfidenceOrigin.INFERRED, 0.6, null)), tenantId);
                    count++;
                }
            }
        }
        ctx.addEdgeType("associated-with");
        ctx.stats().edgeCount += count;
    }
}
