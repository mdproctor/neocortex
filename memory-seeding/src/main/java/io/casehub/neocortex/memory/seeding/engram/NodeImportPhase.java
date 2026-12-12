package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.JsonNode;
import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.mindmap.JaroWinkler;
import io.casehub.neocortex.mindmap.LifecycleResolver;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.NodeRef;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class NodeImportPhase {

    private NodeImportPhase() {}

    static void execute(JsonNode nodesArray, MindMapStore store, String tenantId, ImportContext ctx) {
        if (nodesArray == null || !nodesArray.isArray()) return;

        for (JsonNode node : nodesArray) {
            String name = node.get("name").asText();
            String type = node.has("subgraph_type") ? node.get("subgraph_type").asText() : "concept";
            String sgId = ctx.getSubgraphId(type);
            if (sgId == null) sgId = ctx.getSubgraphId("concept");
            if (sgId == null) continue;

            var input = NodeInput.of(name, sgId);

            input = applyConfidence(input, node);
            input = applyTraits(input, node, ctx);
            input = applyPad(input, node, ctx);
            input = applyNodeRef(input, node);

            for (var entry : buildNodeProperties(node).entrySet()) {
                input = input.withProperty(entry.getKey(), entry.getValue());
            }

            input = applyTemporalBounds(input, node);

            // Check for near-duplicate names against already-imported nodes
            boolean merged = false;
            for (var existing : ctx.nodeIds().keySet()) {
                double jw = JaroWinkler.similarity(name.toLowerCase(), existing);
                if (jw >= 0.85 && !name.equalsIgnoreCase(existing)) {
                    if (jw >= 0.95 && type.equals(resolveType(existing, ctx, nodesArray))) {
                        ctx.qualityReport().addFinding(new ImportQualityReport.Finding(
                                "N-DUP-" + ctx.stats().nodeCount,
                                FindingCategory.ENTITY_AMBIGUITY,
                                ImportQualityReport.Severity.INFO,
                                "NodeImportPhase",
                                "Auto-merged: '" + name + "' into '" + existing + "'",
                                ImportQualityReport.Action.MERGED,
                                Map.of("score", jw, "existingName", existing)));
                        ctx.putNodeId(name, ctx.getNodeId(existing));
                        merged = true;
                        break;
                    } else {
                        ctx.qualityReport().addFinding(new ImportQualityReport.Finding(
                                "N-DUP-" + ctx.stats().nodeCount,
                                FindingCategory.ENTITY_AMBIGUITY,
                                ImportQualityReport.Severity.WARNING,
                                "NodeImportPhase",
                                "Near-duplicate: '" + name + "' and '" + existing + "'",
                                ImportQualityReport.Action.REPORTED,
                                Map.of("score", jw, "existingName", existing)));
                    }
                }
            }
            if (!merged) {
                String nodeId = store.addNode(input, tenantId);
                ctx.putNodeId(name, nodeId);
                registerNamePartAliases(name, type, nodeId, store, tenantId);
            }
        }
        ctx.stats().nodeCount = ctx.nodeIds().size();
    }

    static void registerNamePartAliases(String name, String type, String nodeId,
                                        MindMapStore store, String tenantId) {
        if (!"person".equalsIgnoreCase(type)) {return;}
        String[] parts = name.trim().split("\\s+");
        if (parts.length < 2) {return;}

        String lastName = parts[parts.length - 1];
        registerIfUnambiguous(nodeId, lastName, store, tenantId);

        if (parts.length > 2) {
            String firstLast = parts[0] + " " + lastName;
            registerIfUnambiguous(nodeId, firstLast, store, tenantId);
        }
    }

    private static void registerIfUnambiguous(String nodeId, String alias,
                                              MindMapStore store, String tenantId) {
        MindMapNode existing = store.resolveNode(alias, null, tenantId);
        if (existing != null && !existing.id().equals(nodeId)) {return;}
        store.addAlias(nodeId, alias, tenantId);
    }


    private static NodeInput applyConfidence(NodeInput input, JsonNode node) {
        JsonNode confNode = node.get("confidence");
        if (confNode != null && confNode.isObject()) {
            String origin = confNode.path("origin").asText("STATED");
            double value = confNode.path("value").asDouble(0.8);
            try {
                return input.withConfidence(new Confidence(ConfidenceOrigin.valueOf(origin), value, null));
            } catch (Exception e) {
                return input.withConfidence(new Confidence(ConfidenceOrigin.STATED, value, null));
            }
        }
        return input.withConfidence(new Confidence(ConfidenceOrigin.STATED, 0.8, null));
    }

    private static NodeInput applyTraits(NodeInput input, JsonNode node, ImportContext ctx) {
        JsonNode traits = node.get("traits");
        if (traits != null && traits.isArray() && !traits.isEmpty()) {
            var traitSet = new HashSet<String>();
            for (JsonNode trait : traits) traitSet.add(trait.asText());
            ctx.stats().traitsAssigned++;
            return input.withTraits(traitSet);
        }
        return input;
    }

    private static NodeInput applyPad(NodeInput input, JsonNode node, ImportContext ctx) {
        JsonNode pad = node.get("pad");
        if (pad != null && pad.isObject()) {
            ctx.stats().nodesWithPad++;
            return input.withPad(
                    pad.path("pleasure").asDouble(0),
                    pad.path("arousal").asDouble(0),
                    pad.path("dominance").asDouble(0));
        }
        return input;
    }

    private static NodeInput applyNodeRef(NodeInput input, JsonNode node) {
        JsonNode nodeRef = node.get("node_ref");
        if (nodeRef != null && nodeRef.isObject()) {
            return input.withRefs(Set.of(new NodeRef(
                    nodeRef.path("scheme").asText("biography"),
                    nodeRef.path("id").asText(""),
                    nodeRef.path("qualifier").asText(null))));
        }
        return input;
    }

    private static NodeInput applyTemporalBounds(NodeInput input, JsonNode node) {
        var bounds = resolveTemporalBounds(node);
        if (bounds.validFrom() != null) {
            input = input.withValidFrom(bounds.validFrom());
        } else if (node.has("valid_from")) {
            try {
                String vf = node.get("valid_from").asText();
                if (vf.length() == 10) vf = vf + "T00:00:00Z";
                input = input.withValidFrom(java.time.Instant.parse(vf));
            } catch (Exception ignored) {}
        }
        if (bounds.validUntil() != null) {
            input = input.withValidUntil(bounds.validUntil());
        } else if (node.has("valid_until")) {
            try {
                String vu = node.get("valid_until").asText();
                if (vu.length() == 10) vu = vu + "T00:00:00Z";
                input = input.withValidUntil(java.time.Instant.parse(vu));
            } catch (Exception ignored) {}
        }
        return input;
    }

    static LifecycleResolver.TemporalBounds resolveTemporalBounds(JsonNode node) {
        String type = node.has("subgraph_type") ? node.get("subgraph_type").asText() : "concept";
        JsonNode props = node.get("properties");
        if (props == null || !props.isObject()) {
            return new LifecycleResolver.TemporalBounds(null, null);
        }
        var properties = new HashMap<String, String>();
        var fields = props.fields();
        while (fields.hasNext()) {
            var f = fields.next();
            String val = f.getValue().asText();
            if (f.getKey().startsWith("lifecycle.") && val.contains(" ")) {
                val = val.split(" ")[0];
            }
            properties.put(f.getKey(), val);
        }
        try {
            return LifecycleResolver.resolve(properties, type);
        } catch (Exception e) {
            return new LifecycleResolver.TemporalBounds(null, null);
        }
    }

    static Map<String, String> buildNodeProperties(JsonNode node) {
        var props = new HashMap<String, String>();

        JsonNode existingProps = node.get("properties");
        if (existingProps != null && existingProps.isObject()) {
            var fields = existingProps.fields();
            while (fields.hasNext()) {
                var field = fields.next();
                props.put(field.getKey(), field.getValue().asText());
            }
        }

        for (String gk : new String[]{"goal_tier", "goal_horizon", "goal_status", "goal_urgency",
                                      "goal_need_tier", "goal_priority", "goal_feasibility", "goal_target_date"}) {
            if (node.has(gk)) {
                String propKey = "goal." + gk.substring(5).replace('_', '-');
                props.put(propKey, node.get(gk).asText());
            }
        }

        JsonNode traitProps = node.get("trait_properties");
        if (traitProps != null && traitProps.isObject()) {
            var fields = traitProps.fields();
            while (fields.hasNext()) {
                var f = fields.next();
                props.put("trait." + f.getKey(), f.getValue().asText());
            }
        }

        JsonNode sourcePassages = node.get("source_passages");
        if (sourcePassages != null && sourcePassages.isArray() && !sourcePassages.isEmpty()) {
            var sb = new StringBuilder();
            for (JsonNode sp : sourcePassages) {
                if (!sb.isEmpty()) sb.append(",");
                sb.append(sp.asText());
            }
            props.put("source-passages", sb.toString());
        }

        return props;
    }

    private static String resolveType(String existingNameLower, ImportContext ctx, JsonNode nodesArray) {
        if (nodesArray == null) {return "concept";}
        for (JsonNode node : nodesArray) {
            if (node.get("name").asText().toLowerCase().equals(existingNameLower)) {
                return node.has("subgraph_type") ? node.get("subgraph_type").asText() : "concept";
            }
        }
        return "concept";
    }

}
