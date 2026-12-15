package io.casehub.neocortex.generation.bioml;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.SubgraphTypes;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

public class InventoryCompiler {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public record CompileResult(
        int nodes, int edges,
        Map<String, String> entityNodeIds
    ) {}

    public static CompileResult compile(String inventoryJson,
            MindMapStore mindMap, String tenantId) {
        try {
            JsonNode root = MAPPER.readTree(inventoryJson);
            var ctx = new Context(mindMap, tenantId);

            JsonNode entities = root.get("entities");
            if (entities != null && entities.isArray()) {
                for (JsonNode entity : entities) {
                    compileEntity(entity, ctx);
                }
            }

            JsonNode relationships = root.get("relationships");
            if (relationships != null && relationships.isArray()) {
                for (JsonNode rel : relationships) {
                    compileRelationship(rel, ctx);
                }
            }

            return new CompileResult(ctx.nodeCount, ctx.edgeCount,
                    Map.copyOf(ctx.entityNodeIds));
        } catch (Exception e) {
            throw new BiomlParseException("Failed to compile inventory", e);
        }
    }

    private static void compileEntity(JsonNode entity, Context ctx) {
        String id = entity.get("id").asText();
        String name = entity.get("name").asText();
        String type = entity.get("type").asText().toLowerCase();
        String confidenceStr = entity.has("confidence")
                ? entity.get("confidence").asText().toLowerCase() : "stated";

        String subgraphType = mapType(type);
        String subgraphId = ctx.getOrCreateSubgraph(subgraphType, type);

        var nodeInput = NodeInput.of(name, subgraphId)
                .withConfidence(mapConfidence(confidenceStr));

        if (entity.has("significance")) {
            nodeInput = nodeInput.withProperty("significance",
                    entity.get("significance").asText());
        }

        String nodeId = ctx.mindMap.addNode(nodeInput, ctx.tenantId);
        ctx.entityNodeIds.put(id, nodeId);
        ctx.nodeCount++;

        if (entity.has("aliases")) {
            for (JsonNode alias : entity.get("aliases")) {
                ctx.mindMap.addAlias(nodeId, alias.asText(), ctx.tenantId);
            }
        }
    }

    private static void compileRelationship(JsonNode rel, Context ctx) {
        String sourceId = rel.get("source").asText();
        String targetId = rel.get("target").asText();
        String type = rel.get("type").asText();

        String sourceNodeId = ctx.entityNodeIds.get(sourceId);
        String targetNodeId = ctx.entityNodeIds.get(targetId);
        if (sourceNodeId == null || targetNodeId == null) return;

        var edgeInput = EdgeInput.of(sourceNodeId, targetNodeId, type);
        if (rel.has("confidence")) {
            edgeInput = edgeInput.withConfidence(
                    mapConfidence(rel.get("confidence").asText().toLowerCase()));
        }
        ctx.mindMap.addEdge(edgeInput, ctx.tenantId);
        ctx.edgeCount++;
    }

    private static String mapType(String type) {
        return switch (type) {
            case "person" -> SubgraphTypes.PERSON;
            case "place" -> SubgraphTypes.PLACE;
            case "organisation" -> SubgraphTypes.ORGANISATION;
            case "concept" -> SubgraphTypes.CONCEPT;
            case "activity" -> SubgraphTypes.ACTIVITY;
            case "project" -> SubgraphTypes.PROJECT;
            case "goal" -> SubgraphTypes.GOAL;
            default -> SubgraphTypes.GENERAL;
        };
    }

    private static Confidence mapConfidence(String str) {
        var now = Instant.now();
        return switch (str) {
            case "stated" -> Confidence.stated(1.0, now);
            case "inferred" -> Confidence.inferred(0.7, now);
            case "speculated" -> Confidence.speculated(0.4, now);
            default -> Confidence.unknown(0.5);
        };
    }

    private static class Context {
        final MindMapStore mindMap;
        final String tenantId;
        final Map<String, String> entityNodeIds = new LinkedHashMap<>();
        final Map<String, String> subgraphIds = new LinkedHashMap<>();
        int nodeCount;
        int edgeCount;

        Context(MindMapStore mindMap, String tenantId) {
            this.mindMap = mindMap;
            this.tenantId = tenantId;
        }

        String getOrCreateSubgraph(String type, String name) {
            return subgraphIds.computeIfAbsent(type, t -> {
                var input = new SubgraphInput(name, t, null);
                return mindMap.createSubgraph(input, tenantId);
            });
        }
    }
}
