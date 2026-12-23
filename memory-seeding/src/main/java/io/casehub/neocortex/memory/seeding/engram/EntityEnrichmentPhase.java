package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.JsonNode;
import io.casehub.neocortex.caps.CapsEngine;
import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.cognitive.index.DispositionAxes;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.platform.api.identity.PrincipalId;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

final class EntityEnrichmentPhase {

    private EntityEnrichmentPhase() {}

    static void execute(JsonNode enrichments, MindMapStore store, CaseMemoryStore memoryStore,
                        CapsEngine capsEngine, String tenantId, String agentId,
                        ImportContext ctx, Subject subject, PrincipalId owner) {
        if (enrichments == null || !enrichments.isObject()) return;

        var fields = enrichments.fields();
        int count = 0;
        while (fields.hasNext()) {
            var entry = fields.next();
            String entityName = entry.getKey();
            JsonNode data = entry.getValue();
            if (!data.isObject()) continue;

            String nodeId = ctx.getNodeId(entityName);

            count += importDriveBaselines(data, store, nodeId, tenantId);
            count += importBehaviouralAttractors(data, store, ctx, tenantId, agentId);
            count += importCognitiveSchemas(data, store, ctx, tenantId, agentId);
            count += importEntityIdentity(data, store, nodeId, tenantId);
            count += importGoalCoherence(data, store, ctx, tenantId, entityName, subject, owner, agentId);
            count += importRelationshipStages(data, memoryStore, tenantId, entityName, subject, owner);
            count += importRelationshipBdi(data, memoryStore, tenantId, entityName, subject, owner);
            count += importTheoryOfMind(data, memoryStore, tenantId, entityName, subject, owner);
            count += importRelationshipCognitiveState(data, memoryStore, tenantId, entityName, subject, owner);
            count += importMotivationTaxonomy(data, store, ctx, tenantId);
            count += importCapsPatterns(data, capsEngine, tenantId, agentId, entityName, ctx);
        }
        ctx.stats().enrichmentsApplied = count;
    }

    private static int importDriveBaselines(JsonNode data, MindMapStore store, String nodeId, String tenantId) {
        JsonNode baselines = data.get("drive_baselines");
        if (baselines == null || !baselines.isObject() || nodeId == null) return 0;
        var driveFields = baselines.fields();
        int count = 0;
        while (driveFields.hasNext()) {
            var df = driveFields.next();
            if (df.getValue().isNumber()) {
                store.updateNode(nodeId,
                        NodeUpdate.empty().withPropertiesToSet(
                                Map.of("drive." + df.getKey(), String.format("%.2f", df.getValue().asDouble()))),
                        tenantId);
                count++;
            }
        }
        return count;
    }

    private static int importBehaviouralAttractors(JsonNode data, MindMapStore store,
                                                    ImportContext ctx, String tenantId, String agentId) {
        JsonNode attractors = data.get("behavioural_attractors");
        if (attractors == null || !attractors.isArray()) return 0;
        String sgId = ctx.getSubgraphId("behavioral");
        if (sgId == null) return 0;
        int count = 0;
        for (JsonNode attractor : attractors) {
            String name = attractor.path("name").asText("unnamed-attractor");
            var input = NodeInput.of(name, sgId)
                    .withConfidence(new Confidence(ConfidenceOrigin.INFERRED,
                            attractor.path("strength").asDouble(0.7), null))
                    .withTraits(Set.of("CapsGenerated"))
                    .withProperty("provenance", "biographical-import")
                    .withProperty("attractor.strength", String.format("%.2f", attractor.path("strength").asDouble(0.7)))
                    .withProperty("attractor.trigger", attractor.path("trigger").asText(""))
                    .withProperty("attractor.response", attractor.path("response").asText(""));
            if (attractor.has("description")) {
                input = input.withProperty("description", attractor.get("description").asText());
            }
            String attractorId = store.addNode(EngramOwner.node(input, agentId), tenantId);
            ctx.putNodeId(name, attractorId);
            count++;
        }
        return count;
    }

    private static int importCognitiveSchemas(JsonNode data, MindMapStore store,
                                               ImportContext ctx, String tenantId, String agentId) {
        JsonNode schemas = data.get("cognitive_schemas");
        if (schemas == null || !schemas.isArray()) return 0;
        String sgId = ctx.getSubgraphId("cognitive-schema");
        if (sgId == null) return 0;
        int count = 0;
        for (JsonNode schema : schemas) {
            String text = schema.path("text").asText("");
            String schemaType = schema.path("schema_type").asText("belief");
            double confidence = schema.path("confidence").asDouble(0.7);
            var input = NodeInput.of(text.length() > 80 ? text.substring(0, 80) : text, sgId)
                    .withConfidence(new Confidence(ConfidenceOrigin.INFERRED, confidence, null))
                    .withTraits(Set.of("Schemalike"))
                    .withProperty("provenance", "engram-import")
                    .withProperty("schema.type", schemaType)
                    .withProperty("schema.text", text);
            JsonNode related = schema.get("related_schemas");
            if (related != null && related.isArray() && !related.isEmpty()) {
                var sb = new StringBuilder();
                for (JsonNode r : related) {
                    if (!sb.isEmpty()) sb.append(",");
                    sb.append(r.asText());
                }
                input = input.withProperty("schema.related", sb.toString());
            }
            store.addNode(EngramOwner.node(input, agentId), tenantId);
            count++;
        }
        return count;
    }

    private static int importEntityIdentity(JsonNode data, MindMapStore store,
                                            String nodeId, String tenantId) {
        JsonNode identity = data.get("entity_identity");
        if (identity == null || !identity.isObject() || nodeId == null) {return 0;}
        var props = new HashMap<String, String>();
        if (identity.has("canonical_name")) {
            props.put("entity.canonical-name", identity.get("canonical_name").asText());
        }
        if (identity.has("pronouns")) {props.put("entity.pronouns", identity.get("pronouns").asText());}
        if (identity.has("role_description")) {
            props.put("entity.role-description", identity.get("role_description").asText());
        }

        JsonNode aliases = identity.get("aliases");
        if (aliases != null && aliases.isArray() && !aliases.isEmpty()) {
            var sb = new StringBuilder();
            for (JsonNode a : aliases) {
                if (!sb.isEmpty()) {sb.append(",");}
                sb.append(a.asText());
            }
            props.put("entity.aliases", sb.toString());
            for (JsonNode a : aliases) {
                AliasRegistration.registerIfUnambiguous(nodeId, a.asText(), store, tenantId);
            }
        }
        JsonNode preferred = identity.get("preferred_forms");
        if (preferred != null && preferred.isArray() && !preferred.isEmpty()) {
            var sb = new StringBuilder();
            for (JsonNode p : preferred) {
                if (!sb.isEmpty()) {sb.append(",");}
                sb.append(p.asText());
            }
            props.put("entity.preferred-forms", sb.toString());
        }
        if (!props.isEmpty()) {
            store.updateNode(nodeId, NodeUpdate.empty().withPropertiesToSet(props), tenantId);
        }
        return props.isEmpty() ? 0 : 1;
    }

    private static int importGoalCoherence(JsonNode data, MindMapStore store, ImportContext ctx,
                                            String tenantId, String entityName, Subject subject, PrincipalId owner,
                                            String agentId) {
        JsonNode gc = data.get("goal_coherence");
        if (gc == null || !gc.isObject()) return 0;
        String goalSgId = ctx.getSubgraphId("goal");
        if (goalSgId == null) return 0;
        int count = 0;

        JsonNode conflicts = gc.get("conflicts");
        if (conflicts != null && conflicts.isArray()) {
            for (JsonNode c : conflicts) {
                JsonNode goals = c.get("goals");
                if (goals == null || goals.size() < 2) continue;
                for (int i = 0; i < goals.size(); i++) {
                    for (int j = i + 1; j < goals.size(); j++) {
                        String aId = resolveOrCreateGoal(goals.get(i).asText(), store, ctx, goalSgId, tenantId, agentId);
                        String bId = resolveOrCreateGoal(goals.get(j).asText(), store, ctx, goalSgId, tenantId, agentId);
                        if (aId != null && bId != null) {
                            var props = new HashMap<String, String>();
                            if (c.has("nature")) props.put("conflict-nature", c.get("nature").asText());
                            store.addEdge(EdgeInput.of(aId, bId, "blocks").withProperties(props)
                                    .withConfidence(new Confidence(ConfidenceOrigin.INFERRED, 0.7, null)), tenantId);
                            ctx.addEdgeType("blocks");
                            count++;
                        }
                    }
                }
            }
        }

        JsonNode synergies = gc.get("synergies");
        if (synergies != null && synergies.isArray()) {
            for (JsonNode s : synergies) {
                JsonNode goals = s.get("goals");
                if (goals == null || goals.size() < 2) continue;
                for (int i = 0; i < goals.size(); i++) {
                    for (int j = i + 1; j < goals.size(); j++) {
                        String aId = resolveOrCreateGoal(goals.get(i).asText(), store, ctx, goalSgId, tenantId, agentId);
                        String bId = resolveOrCreateGoal(goals.get(j).asText(), store, ctx, goalSgId, tenantId, agentId);
                        if (aId != null && bId != null) {
                            var props = new HashMap<String, String>();
                            if (s.has("nature")) props.put("synergy-nature", s.get("nature").asText());
                            store.addEdge(EdgeInput.of(aId, bId, "enables").withProperties(props)
                                    .withConfidence(new Confidence(ConfidenceOrigin.INFERRED, 0.7, null)), tenantId);
                            ctx.addEdgeType("enables");
                            count++;
                        }
                    }
                }
            }
        }

        return count;
    }

    private static String resolveOrCreateGoal(String goalName, MindMapStore store,
                                               ImportContext ctx, String goalSgId, String tenantId, String agentId) {
        String existing = ctx.getNodeId(goalName);
        if (existing != null) return existing;
        var input = NodeInput.of(goalName, goalSgId)
                .withConfidence(new Confidence(ConfidenceOrigin.INFERRED, 0.6, null))
                .withProperty("goal.tier", "theme")
                .withProperty("provenance", "goal-coherence-import");
        String id = store.addNode(EngramOwner.node(input, agentId), tenantId);
        ctx.putNodeId(goalName, id);
        return id;
    }

    private static int importRelationshipStages(JsonNode data, CaseMemoryStore store,
                                                 String tenantId, String entityName, Subject subject, PrincipalId owner) {
        JsonNode stages = data.get("relationship_stages");
        if (stages == null || !stages.isArray()) return 0;
        int count = 0;
        for (JsonNode stage : stages) {
            String otherAgent = stage.path("other_agent").asText(entityName);
            JsonNode transitions = stage.get("transitions");
            if (transitions == null || !transitions.isArray()) continue;
            for (JsonNode t : transitions) {
                var attrs = new LinkedHashMap<String, String>();
                attrs.put("entity", entityName);
                attrs.put("other-agent", otherAgent);
                attrs.put("enrichment-type", "relationship-stage");
                if (t.has("from_stage")) attrs.put("stage-from", t.get("from_stage").asText());
                if (t.has("to_stage")) attrs.put("stage-to", t.get("to_stage").asText());
                if (t.has("trigger")) attrs.put("stage-trigger", t.get("trigger").asText());
                if (t.has("period")) attrs.put("period", t.get("period").asText());
                String text = String.format("Relationship with %s transitioned from %s to %s",
                        otherAgent,
                        t.path("from_stage").asText("unknown"),
                        t.path("to_stage").asText("unknown"));
                store.store(EngramOwner.input(owner, subject, new MemoryDomain("relationship"), tenantId, text)
                        .withAttributes(attrs));
                count++;
            }
        }
        return count;
    }

    private static int importRelationshipBdi(JsonNode data, CaseMemoryStore store,
                                              String tenantId, String entityName, Subject subject, PrincipalId owner) {
        JsonNode bdiList = data.get("relationship_bdi");
        if (bdiList == null || !bdiList.isArray()) return 0;
        int count = 0;
        for (JsonNode bdi : bdiList) {
            String otherAgent = bdi.path("other_agent").asText(entityName);
            var attrs = new LinkedHashMap<String, String>();
            attrs.put("entity", entityName);
            attrs.put("other-agent", otherAgent);
            attrs.put("enrichment-type", "relationship-bdi");
            if (bdi.has("bdi_beliefs")) attrs.put("bdi-beliefs", bdi.get("bdi_beliefs").toString());
            if (bdi.has("bdi_desires")) attrs.put("bdi-desires", bdi.get("bdi_desires").toString());
            if (bdi.has("bdi_intentions")) attrs.put("bdi-intentions", bdi.get("bdi_intentions").toString());
            String text = String.format("%s's beliefs, desires and intentions regarding %s", entityName, otherAgent);
            store.store(EngramOwner.input(owner, subject, new MemoryDomain("reflection"), tenantId, text)
                    .withAttributes(attrs));
            count++;
        }
        return count;
    }

    private static int importTheoryOfMind(JsonNode data, CaseMemoryStore store,
                                           String tenantId, String entityName, Subject subject, PrincipalId owner) {
        JsonNode tomList = data.get("theory_of_mind");
        if (tomList == null || !tomList.isArray()) return 0;
        int count = 0;
        for (JsonNode tom : tomList) {
            String otherAgent = tom.path("other_agent").asText(entityName);
            var attrs = new LinkedHashMap<String, String>();
            attrs.put("entity", entityName);
            attrs.put("other-agent", otherAgent);
            attrs.put("enrichment-type", "theory-of-mind");
            if (tom.has("tom_beliefs")) attrs.put("tom-beliefs", tom.get("tom_beliefs").toString());
            if (tom.has("tom_desires")) attrs.put("tom-desires", tom.get("tom_desires").toString());
            if (tom.has("tom_knowledge")) attrs.put("tom-knowledge", tom.get("tom_knowledge").toString());
            if (tom.has("tom_accuracy")) attrs.put("tom-accuracy", String.format("%.2f", tom.get("tom_accuracy").asDouble()));
            String text = String.format("%s's theory of mind model of %s", entityName, otherAgent);
            store.store(EngramOwner.input(owner, subject, new MemoryDomain("reflection"), tenantId, text)
                    .withAttributes(attrs));
            count++;
        }
        return count;
    }

    private static int importRelationshipCognitiveState(JsonNode data, CaseMemoryStore store,
                                                         String tenantId, String entityName, Subject subject, PrincipalId owner) {
        JsonNode stateList = data.get("relationship_cognitive_state");
        if (stateList == null || !stateList.isArray()) return 0;
        int count = 0;
        for (JsonNode state : stateList) {
            String otherAgent = state.path("other_agent").asText(entityName);
            var attrs = new LinkedHashMap<String, String>();
            attrs.put("entity", entityName);
            attrs.put("other-agent", otherAgent);
            attrs.put("enrichment-type", "relationship-cognitive-state");
            for (var it = state.fields(); it.hasNext(); ) {
                var f = it.next();
                if (f.getKey().startsWith("rel_") && f.getValue().isNumber()) {
                    attrs.put(f.getKey().replace('_', '-'), String.format("%.2f", f.getValue().asDouble()));
                }
            }
            String text = String.format("Cognitive state of %s's relationship with %s", entityName, otherAgent);
            store.store(EngramOwner.input(owner, subject, new MemoryDomain("relationship"), tenantId, text)
                    .withAttributes(attrs));
            count++;
        }
        return count;
    }

    private static int importMotivationTaxonomy(JsonNode data, MindMapStore store,
                                                 ImportContext ctx, String tenantId) {
        JsonNode motList = data.get("motivation_taxonomy");
        if (motList == null || !motList.isArray()) return 0;
        int count = 0;
        for (JsonNode mot : motList) {
            String goalName = mot.path("goal_name").asText("");
            if (goalName.isEmpty()) continue;
            String goalId = ctx.getNodeId(goalName);
            if (goalId == null) continue;
            var props = new HashMap<String, String>();
            if (mot.has("content_domain")) props.put("motivation.content-domain", mot.get("content_domain").asText());
            if (mot.has("content_subdomain")) props.put("motivation.content-subdomain", mot.get("content_subdomain").asText());
            if (mot.has("motivation_origin")) props.put("motivation.origin", mot.get("motivation_origin").asText());
            JsonNode links = mot.get("cross_tier_links");
            if (links != null && links.isArray() && !links.isEmpty()) {
                var sb = new StringBuilder();
                for (JsonNode l : links) {
                    if (!sb.isEmpty()) sb.append(",");
                    sb.append(l.asText());
                }
                props.put("motivation.cross-tier-links", sb.toString());
            }
            if (!props.isEmpty()) {
                store.updateNode(goalId, NodeUpdate.empty().withPropertiesToSet(props), tenantId);
                count++;
            }
        }
        return count;
    }

    private static int importCapsPatterns(JsonNode data, CapsEngine engine, String tenantId,
                                           String agentId, String entityName, ImportContext ctx) {
        JsonNode patterns = data.get("caps_patterns");
        if (patterns == null || !patterns.isArray()) return 0;

        var state = engine.loadState(tenantId, agentId);
        if (state == null) {
            state = engine.initializeAgent(tenantId, agentId,
                    new DispositionAxes("cooperative", "moderate", "calculated", "moderate", "cooperative"));
        }

        var topoNodes = engine.topology().nodes();
        int patternsApplied = 0;
        for (JsonNode pattern : patterns) {
            String desc = pattern.path("pattern").asText("");
            if (desc.isBlank()) continue;
            double confidence = pattern.path("confidence").asDouble(0.7);
            int frequency = pattern.path("frequency").asInt(1);

            var inputMap = new java.util.LinkedHashMap<String, Double>();
            JsonNode inputActivations = pattern.get("input_activations");
            if (inputActivations != null && inputActivations.isObject()) {
                var fields = inputActivations.fields();
                while (fields.hasNext()) {
                    var f = fields.next();
                    if (topoNodes.containsKey(f.getKey())) {
                        inputMap.put(f.getKey(), f.getValue().asDouble());
                    }
                }
            }
            if (inputMap.isEmpty()) {
                for (var nodeId : topoNodes.keySet()) {
                    if (desc.contains(nodeId)) inputMap.put(nodeId, confidence);
                }
            }
            if (inputMap.isEmpty()) continue;

            for (int i = 0; i < frequency; i++) {
                var context = new io.casehub.neocortex.caps.WeightUpdateContext(
                        inputMap, confidence, 0.0, 1.0, "continuous");
                state = engine.updateWeights(state, context);
            }
            patternsApplied++;
        }

        if (patternsApplied > 0) {
            engine.saveState(state);
        }
        return patternsApplied > 0 ? 1 : 0;
    }
}
