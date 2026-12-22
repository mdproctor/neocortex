package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.casehub.neocortex.caps.CapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.memory.MemoryScanRequest;
import io.casehub.neocortex.mindmap.MindMapEdge;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.MindMapStore;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class EngramSerializer {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final Map<String, String> ATTR_TO_ENGRAM = Map.ofEntries(
            Map.entry("event-type", "event_type"),
            Map.entry("period", "period"),
            Map.entry("source-passage", "source_passage"),
            Map.entry("temporal-period", "temporal_period"),
            Map.entry("related-entities", "related_entities"),
            Map.entry("mentioned-entities", "mentioned_entities"),
            Map.entry("developmental-period", "developmental_period"),
            Map.entry("situation-types", "situation_types"),
            Map.entry("reflection-level", "reflection_level"),
            Map.entry("contradicts", "contradicts")
    );

    private EngramSerializer() {}

    public static String serialize(MindMapStore mindMap, CaseMemoryStore memory,
                                   CapsEngine caps, CognitiveDefaultsRegistry defaults,
                                   String tenantId, String subjectName) {
        return serialize(mindMap, memory, caps, defaults, tenantId, subjectName, null);
    }

    public static String serialize(MindMapStore mindMap, CaseMemoryStore memory,
                                   CapsEngine caps, CognitiveDefaultsRegistry defaults,
                                   String tenantId, String subjectName,
                                   JsonNode personalityProfile) {
        ObjectNode root = MAPPER.createObjectNode();

        root.put("format", "engram-v1");
        root.put("subject", subjectName);

        List<MindMapNode> allNodes = mindMap.search(MindMapQuery.of(tenantId, 10000));
        serializeNodes(root, allNodes);
        serializeEdges(root, mindMap, tenantId, allNodes);
        serializeMemories(root, memory, tenantId);
        root.putObject("entity_enrichments");
        if (personalityProfile != null && personalityProfile.isObject()) {
            root.set("personality_profile", personalityProfile);
        } else {
            root.putObject("personality_profile");
        }
        root.putObject("trajectories");

        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(root);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize engram", e);
        }
    }

    private static void serializeNodes(ObjectNode root, List<MindMapNode> allNodes) {
        ArrayNode nodes = root.putArray("nodes");
        for (MindMapNode node : allNodes) {
            ObjectNode n = nodes.addObject();
            n.put("name", node.name());
            n.put("subgraph_type", node.subgraphType() != null ? node.subgraphType() : "general");

            if (node.pleasure() != null || node.arousal() != null || node.dominance() != null) {
                ObjectNode pad = n.putObject("pad");
                if (node.pleasure() != null) pad.put("pleasure", node.pleasure());
                if (node.arousal() != null) pad.put("arousal", node.arousal());
                if (node.dominance() != null) pad.put("dominance", node.dominance());
            }

            if (node.confidence() != null) {
                n.put("confidence", node.confidence().value());
            }

            Map<String, String> props = node.properties();
            if (props != null && !props.isEmpty()) {
                ObjectNode propsNode = n.putObject("properties");
                props.forEach(propsNode::put);
            }
        }
    }

    private static void serializeEdges(ObjectNode root, MindMapStore store, String tenantId,
                                        List<MindMapNode> allNodes) {
        ArrayNode edges = root.putArray("edges");
        Map<String, String> nameById = new HashMap<>();
        for (MindMapNode node : allNodes) {
            nameById.put(node.id(), node.name());
        }
        Set<String> seen = new HashSet<>();

        for (MindMapNode node : allNodes) {
            for (MindMapEdge edge : store.neighbors(node.id(), tenantId)) {
                String key = edge.sourceNodeId() + "|" + edge.targetNodeId() + "|" + edge.edgeType();
                if (seen.add(key)) {
                    ObjectNode e = edges.addObject();
                    e.put("source", nameById.getOrDefault(edge.sourceNodeId(), edge.sourceNodeId()));
                    e.put("target", nameById.getOrDefault(edge.targetNodeId(), edge.targetNodeId()));
                    e.put("type", edge.edgeType());
                }
            }
        }
    }

    private static void serializeMemories(ObjectNode root, CaseMemoryStore store, String tenantId) {
        ArrayNode memories = root.putArray("memories");
        var allMemories = store.scan(new MemoryScanRequest(tenantId, null, null, null, 10000, null));
        for (Memory mem : allMemories) {
            ObjectNode m = memories.addObject();
            m.put("text", mem.text());
            m.put("domain", mem.domain().name());

            if (mem.subject() != null) {
                m.put("subject", mem.subject().id());
            }

            if (mem.confidence() != null) {
                m.put("confidence", mem.confidence().value());
            }

            Map<String, String> attrs = mem.attributes();
            if (attrs != null) {
                for (var entry : attrs.entrySet()) {
                    String engramKey = ATTR_TO_ENGRAM.getOrDefault(entry.getKey(),
                            entry.getKey());
                    m.put(engramKey, entry.getValue());
                }
            }
        }
    }
}
