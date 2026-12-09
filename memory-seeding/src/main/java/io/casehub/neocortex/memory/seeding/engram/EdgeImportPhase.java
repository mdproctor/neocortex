package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.JsonNode;
import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapStore;

import java.util.HashMap;
import java.util.Map;

final class EdgeImportPhase {

    private EdgeImportPhase() {}

    static void execute(JsonNode edgesArray, MindMapStore store, String tenantId, ImportContext ctx) {
        if (edgesArray == null || !edgesArray.isArray()) return;
        int count = 0;
        for (JsonNode edge : edgesArray) {
            String source = edge.get("source").asText().toLowerCase();
            String target = edge.get("target").asText().toLowerCase();
            String type = edge.get("type").asText();

            String sourceId = ctx.getNodeId(source);
            String targetId = ctx.getNodeId(target);
            if (sourceId == null || targetId == null) continue;

            var edgeInput = EdgeInput.of(sourceId, targetId, type);

            var edgeProps = buildEdgeProperties(edge);
            if (!edgeProps.isEmpty()) {
                edgeInput = edgeInput.withProperties(edgeProps);
            }
            String confOrigin = edge.path("confidence_origin").asText(null);
            if (confOrigin != null) {
                try {
                    edgeInput = edgeInput.withConfidence(
                            new Confidence(ConfidenceOrigin.valueOf(confOrigin), 0.8, null));
                } catch (Exception ignored) {}
            }

            store.addEdge(edgeInput, tenantId);
            ctx.addEdgeType(type);
            count++;
        }
        ctx.stats().edgeCount += count;
    }

    static Map<String, String> buildEdgeProperties(JsonNode edge) {
        var props = new HashMap<String, String>();
        if (edge.has("confidence_origin")) props.put("confidence-origin", edge.get("confidence_origin").asText());
        if (edge.has("validation_tier")) props.put("validation-tier", edge.get("validation_tier").asText());
        if (edge.has("source_passage")) props.put("source-passage", edge.get("source_passage").asText());
        return props;
    }
}
