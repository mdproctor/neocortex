package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.JsonNode;
import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.mindmap.JaroWinkler;
import io.casehub.neocortex.mindmap.LifecycleResolver;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.NodeRef;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

final class NodeImportPhase {

    private NodeImportPhase() {}

    static void execute(JsonNode nodesArray, MindMapStore store, String tenantId, ImportContext ctx,
                        String agentId) {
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
                String nodeId = store.addNode(EngramOwner.node(input, agentId), tenantId);
                ctx.putNodeId(name, nodeId);
                registerNamePartAliases(name, type, nodeId, store, tenantId);
            }
        }
        ctx.stats().nodeCount = ctx.nodeIds().size();
    }

    static void registerNamePartAliases(String name, String type, String nodeId,
                                        MindMapStore store, String tenantId) {
        if (name == null || name.isBlank() || type == null) {return;}
        switch (type.toLowerCase()) {
            case "person" -> registerPersonAliases(name, nodeId, store, tenantId);
            case "organisation" -> registerOrganisationAliases(name, nodeId, store, tenantId);
            case "place" -> registerPlaceAliases(name, nodeId, store, tenantId);
            case "concept" -> registerConceptAliases(name, nodeId, store, tenantId);
            case "project" -> registerProjectAliases(name, nodeId, store, tenantId);
            default -> {}
        }
    }

    private static void registerPersonAliases(String name, String nodeId,
                                              MindMapStore store, String tenantId) {
        String[] parts = name.trim().split("\\s+");
        if (parts.length < 2) {return;}
        String lastName = parts[parts.length - 1];
        AliasRegistration.registerIfUnambiguous(nodeId, lastName, store, tenantId);
        if (parts.length > 2) {
            String firstLast = parts[0] + " " + lastName;
            AliasRegistration.registerIfUnambiguous(nodeId, firstLast, store, tenantId);
        }
    }

    private static void registerOrganisationAliases(String name, String nodeId,
                                                    MindMapStore store, String tenantId) {
        String working = name.trim();
        if (working.toLowerCase().startsWith("the ") && working.length() > 4) {
            String withoutThe = working.substring(4).trim();
            if (withoutThe.split("\\s+").length >= 2) {
                AliasRegistration.registerIfUnambiguous(nodeId, withoutThe, store, tenantId);
            }
        }
        String[] suffixes = {"Ltd", "Inc", "Company", "Co", "Society", "Corporation",
                             "Corp", "Association", "Foundation", "Institute"};
        for (String suffix : suffixes) {
            if (working.endsWith(" " + suffix)) {
                String stripped = working.substring(0, working.length() - suffix.length() - 1).trim();
                if (!stripped.isBlank() && !stripped.equals(working)) {
                    AliasRegistration.registerIfUnambiguous(nodeId, stripped, store, tenantId);
                }
                break;
            }
        }
        Set<String>   stopWords = Set.of("the", "of", "and", "for", "in", "on", "at", "to", "a", "an");
        String[]      words     = working.split("\\s+");
        StringBuilder acronym   = new StringBuilder();
        for (String word : words) {
            if (!word.isEmpty() && Character.isUpperCase(word.charAt(0))
                && !stopWords.contains(word.toLowerCase())) {
                acronym.append(word.charAt(0));
            }
        }
        if (acronym.length() >= 3) {
            AliasRegistration.registerIfUnambiguous(nodeId, acronym.toString(), store, tenantId);
        }
    }

    private static void registerPlaceAliases(String name, String nodeId,
                                             MindMapStore store, String tenantId) {
        String working = name.trim();
        String[] qualifiers = {"City of ", "Port of ", "Isle of ", "County of ",
                               "Province of ", "Republic of "};
        for (String q : qualifiers) {
            if (working.toLowerCase().startsWith(q.toLowerCase())) {
                String stripped = working.substring(q.length()).trim();
                if (stripped.length() >= 2) {
                    AliasRegistration.registerIfUnambiguous(nodeId, stripped, store, tenantId);
                }
                break;
            }
        }
    }

    private static void registerConceptAliases(String name, String nodeId,
                                               MindMapStore store, String tenantId) {
        String working = name.trim();
        String lower   = working.toLowerCase();
        String[] qualifiers = {"the theory of ", "the principle of ", "the concept of ",
                               "the law of ", "the idea of "};
        for (String q : qualifiers) {
            if (lower.startsWith(q)) {
                String stripped = working.substring(q.length()).trim();
                if (!stripped.isBlank()) {
                    AliasRegistration.registerIfUnambiguous(nodeId, stripped, store, tenantId);
                }
                return;
            }
        }
        if (lower.startsWith("the ") && working.length() > 4) {
            String withoutThe = working.substring(4).trim();
            if (withoutThe.split("\\s+").length >= 2) {
                AliasRegistration.registerIfUnambiguous(nodeId, withoutThe, store, tenantId);
            }
        }
    }

    private static void registerProjectAliases(String name, String nodeId,
                                               MindMapStore store, String tenantId) {
        String working  = name.trim();
        String stripped = working.replaceAll("\\s+v\\d+.*$", "").trim();
        if (stripped.equals(working)) {
            stripped = working.replaceAll("\\s+\\d+\\.\\d+.*$", "").trim();
        }
        if (!stripped.equals(working) && !stripped.isBlank()) {
            AliasRegistration.registerIfUnambiguous(nodeId, stripped, store, tenantId);
        }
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
