package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.JsonNode;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.cognitive.index.CognitiveDerivationEngine;
import io.casehub.neocortex.cognitive.index.DescriptorView;
import io.casehub.neocortex.cognitive.index.DispositionAxes;
import io.casehub.neocortex.cognitive.index.PersonalityFacet;
import io.casehub.neocortex.cognitive.index.WeightedTerm;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeUpdate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class PersonalityImportPhase {

    private PersonalityImportPhase() {}

    static void execute(JsonNode personalityProfile, MindMapStore store,
                        CognitiveDefaultsRegistry registry, String agentId,
                        ImportContext ctx, String tenantId, String subjectName) {
        if (personalityProfile == null || !personalityProfile.isObject()) return;

        JsonNode disposition = personalityProfile.get("disposition");
        if (disposition == null || !disposition.isObject()) return;

        var axes = extractDispositionAxes(disposition);
        var facets = extractAmpdFacets(personalityProfile);
        var descriptor = new DescriptorView(agentId, axes, List.of(), List.of(), null, facets);
        var defaults = CognitiveDerivationEngine.derive(descriptor);
        registry.register(defaults);
        ctx.stats().personalityDerived = true;

        storeFrameworksAsNodeProperties(personalityProfile, store, ctx, tenantId, subjectName);
    }

    private static DispositionAxes extractDispositionAxes(JsonNode disposition) {
        return new DispositionAxes(
                mapAxisValue(disposition, "socialOrient"),
                mapAxisValue(disposition, "ruleFollowing"),
                mapAxisValue(disposition, "riskAppetite"),
                mapAxisValue(disposition, "autonomy"),
                mapAxisValue(disposition, "conflictMode")
        );
    }

    private static String mapAxisValue(JsonNode disposition, String field) {
        if (!disposition.has(field)) return "moderate";
        JsonNode val = disposition.get(field);
        if (val.isTextual()) return val.asText();
        double v = val.asDouble(0.5);
        return switch (field) {
            case "socialOrient" -> v > 0.5 ? "extrovert" : "introvert";
            case "ruleFollowing" -> v > 0.5 ? "strict" : "flexible";
            case "riskAppetite" -> v > 0.5 ? "bold" : "cautious";
            case "autonomy" -> v > 0.5 ? "autonomous" : "collaborative";
            case "conflictMode" -> v > 0.5 ? "competing" : "avoiding";
            default -> "moderate";
        };
    }

    private static List<PersonalityFacet> extractAmpdFacets(JsonNode profile) {
        JsonNode frameworks = profile.get("frameworks");
        if (frameworks == null || !frameworks.isObject()) return List.of();
        JsonNode ampd = frameworks.get("ampd");
        if (ampd == null || !ampd.isObject()) return List.of();

        var facets = new ArrayList<PersonalityFacet>();
        var fields = ampd.fields();
        while (fields.hasNext()) {
            var f = fields.next();
            String facetName = f.getKey();
            if (facetName.equals("source") || facetName.equals("confidence")) continue;
            if (!f.getValue().isNumber()) continue;
            double score = f.getValue().asDouble();
            if (score > 1.0) score = score / 100.0;
            String normalized = normalizeFacetName(facetName);
            try {
                facets.add(new PersonalityFacet(normalized, Math.max(0.0, Math.min(1.0, score)), "engram"));
            } catch (Exception ignored) {}
        }
        return facets;
    }

    private static String normalizeFacetName(String name) {
        var sb = new StringBuilder();
        boolean nextUpper = true;
        for (char c : name.replace('_', ' ').toCharArray()) {
            if (Character.isWhitespace(c)) {
                nextUpper = true;
                sb.append(c);
            } else if (nextUpper) {
                sb.append(Character.toUpperCase(c));
                nextUpper = false;
            } else {
                sb.append(Character.toLowerCase(c));
                nextUpper = false;
            }
        }
        return sb.toString();
    }

    private static void storeFrameworksAsNodeProperties(JsonNode profile, MindMapStore store,
                                                         ImportContext ctx, String tenantId,
                                                         String subjectName) {
        JsonNode frameworks = profile.get("frameworks");
        if (frameworks == null || !frameworks.isObject()) return;
        String subjectId = ctx.getNodeId(subjectName);
        if (subjectId == null) return;

        var props = new HashMap<String, String>();
        JsonNode mbti = frameworks.get("mbti");
        if (mbti != null && mbti.has("type")) props.put("personality.mbti", mbti.get("type").asText());
        JsonNode enneagram = frameworks.get("enneagram");
        if (enneagram != null && enneagram.has("type"))
            props.put("personality.enneagram", enneagram.get("type").asText());
        JsonNode ocean = frameworks.get("ocean");
        if (ocean != null && ocean.isObject()) {
            var ob = ocean.fields();
            while (ob.hasNext()) {
                var f = ob.next();
                if (f.getValue().isNumber()) {
                    props.put("personality.ocean." + f.getKey(), String.format("%.2f", f.getValue().asDouble()));
                }
            }
        }
        JsonNode attachment = frameworks.get("attachment");
        if (attachment != null && attachment.has("style"))
            props.put("personality.attachment", attachment.get("style").asText());

        if (!props.isEmpty()) {
            store.updateNode(subjectId, NodeUpdate.empty().withPropertiesToSet(props), tenantId);
        }
    }
}
