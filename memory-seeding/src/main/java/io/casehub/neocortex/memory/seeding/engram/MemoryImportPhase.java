package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.JsonNode;
import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.MemoryInput;
import io.casehub.neocortex.memory.Subject;
import io.casehub.platform.api.identity.PrincipalId;
import io.casehub.neocortex.memory.experience.SubThoughtAttributeKeys;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

final class MemoryImportPhase {

    private MemoryImportPhase() {}

    static void execute(JsonNode memoriesArray, CaseMemoryStore store, String tenantId,
                        ImportContext ctx, Subject subject, PrincipalId owner) {
        if (memoriesArray == null || !memoriesArray.isArray()) return;

        var nodeNames = new ArrayList<>(ctx.nodeIds().keySet());
        // Longest first (so a longer name is matched before a name it contains), then by name: the order of
        // the mentioned-entities list must not depend on the node-id map's iteration order (A16, design choice
        // for the tie-break).
        nodeNames.sort(java.util.Comparator.comparingInt(String::length).reversed().thenComparing(java.util.Comparator.naturalOrder()));

        int count = 0;
        var seenTexts = new java.util.HashSet<String>();
        for (JsonNode mem : memoriesArray) {
            String text = mem.get("text").asText();
            String normalised = text.toLowerCase().replaceAll("\\s+", " ").trim()
                    .replaceAll("[.!?,;:]+$", "");
            if (!seenTexts.add(normalised)) {
                ctx.qualityReport().addFinding(new ImportQualityReport.Finding(
                        "M-DUP-" + count,
                        FindingCategory.DUPLICATE_MEMORY,
                        ImportQualityReport.Severity.INFO,
                        "MemoryImportPhase",
                        "Duplicate memory skipped: '" + text.substring(0, Math.min(60, text.length())) + "...'",
                        ImportQualityReport.Action.DEDUPED,
                        Map.of("text", text.substring(0, Math.min(100, text.length())))));
                continue;
            }
            String domain = mem.has("domain") ? mem.get("domain").asText() : "experience";
            if (!"experience".equals(domain)) ctx.stats().domainsSplit++;

            var attrs = buildMemoryAttributes(mem);
            var mentioned = detectMentionedEntities(text, attrs, nodeNames);
            if (!mentioned.isEmpty()) attrs.put("mentioned-entities", String.join(",", mentioned));

            var input = EngramOwner.input(owner, subject, new MemoryDomain(domain), tenantId, text)
                    .withAttributes(attrs);

            JsonNode cogNode = mem.get("cognitive");
            if (cogNode == null) cogNode = mem;

            JsonNode pad = cogNode.get("pad");
            if (pad == null) pad = mem.get("pad");
            if (pad != null && pad.isObject()) {
                input = input.withPad(
                        pad.path("pleasure").asDouble(0),
                        pad.path("arousal").asDouble(0),
                        pad.path("dominance").asDouble(0));
            }

            JsonNode conf = cogNode.get("confidence");
            if (conf == null) conf = mem.get("confidence");
            if (conf != null && conf.isObject()) {
                double value = conf.path("value").asDouble(0.8);
                String origin = conf.path("origin").asText("STATED");
                try {
                    input = input.withConfidence(new Confidence(ConfidenceOrigin.valueOf(origin), value, null));
                } catch (Exception ignored) {
                    input = input.withConfidence(new Confidence(ConfidenceOrigin.STATED, value, null));
                }
            }

            store.store(input);
            count++;
        }
        ctx.stats().memoryCount = count;
    }

    static Map<String, String> buildMemoryAttributes(JsonNode mem) {
        var attrs = new HashMap<String, String>();

        putIfPresent(attrs, mem, "event_type", "event-type");
        putIfPresent(attrs, mem, "period", "period");
        putIfPresent(attrs, mem, "source_passage", "source-passage");
        putIfPresent(attrs, mem, "enrichment_version", "enrichment-version");
        putIfPresent(attrs, mem, "extraction_method", "extraction-method");
        putIfPresent(attrs, mem, "extraction_pass", "extraction-pass");
        putIfPresent(attrs, mem, "extraction_phase", "extraction-phase");
        putIfPresent(attrs, mem, "enrichment_timestamp", "enrichment-timestamp");
        putIfPresent(attrs, mem, "pad_justification", "pad-justification");
        putIfPresent(attrs, mem, "drive_justification", "drive-justification");
        putIfPresent(attrs, mem, "confidence_justification", "confidence-justification");
        putIfPresent(attrs, mem, "temporal_period", "temporal-period");
        putIfPresent(attrs, mem, "contradicts", "contradicts");

        if ("formative-experience".equals(mem.path("event_type").asText(null))) {
            putIfPresent(attrs, mem, "developmental_period", "developmental-period");
            putIfPresent(attrs, mem, "situation_types", "situation-types");
            putIfPresent(attrs, mem, "salience_multiplier", "salience-multiplier");
            putIfPresent(attrs, mem, "reinforcement_schedule", "reinforcement-schedule");
        }

        putJsonIfPresent(attrs, mem, "belief_extraction", "belief-extraction");
        putJsonIfPresent(attrs, mem, "caps_training_labels", "caps-training-labels");
        putJsonIfPresent(attrs, mem, "defense_mechanisms", "defense-mechanisms");
        putJsonIfPresent(attrs, mem, "moral_reasoning", "moral-reasoning");
        putJsonIfPresent(attrs, mem, "cultural_context", "cultural-context");

        putArrayAsCommaList(attrs, mem, "mentioned_entities", "mentioned-entities");
        putArrayAsCommaList(attrs, mem, "related_entities", "related-entities");

        if (mem.has("source_start")) attrs.put("source-start", mem.get("source_start").asText());
        if (mem.has("source_end")) attrs.put("source-end", mem.get("source_end").asText());
        if (mem.has("reflection_level")) attrs.put("reflection-level", mem.get("reflection_level").asText());

        JsonNode sourceIndices = mem.get("source_memory_indices");
        if (sourceIndices != null && sourceIndices.isArray() && !sourceIndices.isEmpty()) {
            var sb = new StringBuilder();
            for (JsonNode idx : sourceIndices) {
                if (!sb.isEmpty()) sb.append(",");
                sb.append(idx.asText());
            }
            attrs.put("source-memory-indices", sb.toString());
        }

        JsonNode cogNode = mem.get("cognitive");
        if (cogNode == null) cogNode = mem;

        buildOccEmotions(attrs, cogNode);
        buildActionTendencies(attrs, cogNode);
        buildCognitiveDistortions(attrs, cogNode);
        buildSec(attrs, cogNode, mem);
        buildDriveImpact(attrs, cogNode);
        buildSubThoughts(attrs, cogNode);
        buildHabituation(attrs, cogNode, mem);
        buildCapsInputs(attrs, cogNode, mem);
        buildCapsExpectedOutputs(attrs, cogNode, mem);
        buildGoalImpacts(attrs, cogNode, mem);
        buildRelationship(attrs, cogNode, mem);
        buildGutFeeling(attrs, cogNode, mem);

        passUnknownFields(attrs, mem);

        return attrs;
    }

    private static void putIfPresent(Map<String, String> attrs, JsonNode node, String jsonKey, String attrKey) {
        if (node.has(jsonKey)) attrs.put(attrKey, node.get(jsonKey).asText());
    }

    private static void putJsonIfPresent(Map<String, String> attrs, JsonNode node, String jsonKey, String attrKey) {
        JsonNode val = node.get(jsonKey);
        if (val == null) return;
        if (val.isTextual()) {
            attrs.put(attrKey, val.asText());
        } else if (val.isObject() || val.isArray()) {
            attrs.put(attrKey, val.toString());
        }
    }

    private static void putArrayAsCommaList(Map<String, String> attrs, JsonNode node, String jsonKey, String attrKey) {
        JsonNode arr = node.get(jsonKey);
        if (arr != null && arr.isArray() && !arr.isEmpty()) {
            var sb = new StringBuilder();
            for (JsonNode item : arr) {
                if (!sb.isEmpty()) sb.append(",");
                sb.append(item.asText());
            }
            attrs.put(attrKey, sb.toString());
        }
    }

    private static void buildOccEmotions(Map<String, String> attrs, JsonNode cogNode) {
        JsonNode emotions = cogNode.get("occ_emotions");
        if (emotions == null || !emotions.isArray() || emotions.isEmpty()) return;
        var sb = new StringBuilder();
        for (JsonNode e : emotions) {
            if (!sb.isEmpty()) sb.append(",");
            String eName = e.has("type") ? e.get("type").asText() : e.has("emotion") ? e.get("emotion").asText() : "";
            double intensity = e.has("intensity") ? e.get("intensity").asDouble() : 0;
            sb.append(eName).append(":").append(String.format("%.2f", intensity));
            if (e.has("source")) sb.append(":").append(e.get("source").asText());
        }
        attrs.put("occ-emotions", sb.toString());
    }

    private static void buildActionTendencies(Map<String, String> attrs, JsonNode cogNode) {
        JsonNode tendencies = cogNode.get("action_tendencies");
        if (tendencies == null) return;
        if (tendencies.isObject() && tendencies.has("dominant")) {
            JsonNode dom = tendencies.get("dominant");
            var sb = new StringBuilder(dom.path("type").asText(""))
                    .append(":").append(String.format("%.2f", dom.path("intensity").asDouble(0)));
            JsonNode sec = tendencies.get("secondary");
            if (sec != null && sec.isArray()) {
                for (JsonNode s : sec) {
                    sb.append(",").append(s.path("type").asText(""))
                            .append(":").append(String.format("%.2f", s.path("intensity").asDouble(0)));
                }
            }
            attrs.put("action-tendencies", sb.toString());
        } else if (tendencies.isArray() && !tendencies.isEmpty()) {
            var sb = new StringBuilder();
            for (JsonNode at : tendencies) {
                if (!sb.isEmpty()) sb.append(",");
                if (at.isTextual()) {
                    sb.append(at.asText());
                } else {
                    sb.append(at.path("type").asText(""));
                    if (at.has("intensity")) sb.append(":").append(String.format("%.2f", at.get("intensity").asDouble()));
                }
            }
            attrs.put("action-tendencies", sb.toString());
        }
    }

    private static void buildCognitiveDistortions(Map<String, String> attrs, JsonNode cogNode) {
        JsonNode distortions = cogNode.get("cognitive_distortions");
        if (distortions == null || !distortions.isArray() || distortions.isEmpty()) return;
        var sb = new StringBuilder();
        for (JsonNode d : distortions) {
            if (!sb.isEmpty()) sb.append(",");
            if (d.isTextual()) {
                sb.append(d.asText());
            } else {
                sb.append(d.path("type").asText(""));
                if (d.has("strength")) sb.append(":").append(String.format("%.2f", d.get("strength").asDouble()));
            }
        }
        attrs.put("cognitive-distortions", sb.toString());
    }

    private static void buildSec(Map<String, String> attrs, JsonNode cogNode, JsonNode mem) {
        JsonNode secNode = cogNode.get("sec");
        if (secNode == null) secNode = cogNode.get("sec_appraisal");
        if (secNode == null) secNode = mem.get("sec");
        if (secNode == null) secNode = mem.get("sec_appraisal");
        if (secNode != null && secNode.isObject()) {
            var fields = secNode.fields();
            while (fields.hasNext()) {
                var f = fields.next();
                if (f.getValue().isNumber()) {
                    attrs.put("sec-" + f.getKey(), String.format("%.2f", f.getValue().asDouble()));
                }
            }
        }
    }

    private static void buildDriveImpact(Map<String, String> attrs, JsonNode cogNode) {
        JsonNode drives = cogNode.get("drive_impact");
        if (drives == null || !drives.isObject()) return;
        var sb = new StringBuilder();
        var fields = drives.fields();
        while (fields.hasNext()) {
            var f = fields.next();
            if (f.getValue().isNumber()) {
                if (!sb.isEmpty()) sb.append(",");
                sb.append(f.getKey()).append(":").append(String.format("%.2f", f.getValue().asDouble()));
            }
        }
        if (!sb.isEmpty()) attrs.put("drive-impact", sb.toString());
    }

    private static void buildSubThoughts(Map<String, String> attrs, JsonNode cogNode) {
        JsonNode subThoughts = cogNode.get("sub_thoughts");
        if (subThoughts == null || !subThoughts.isArray() || subThoughts.isEmpty()) return;
        attrs.put(SubThoughtAttributeKeys.COUNT, String.valueOf(subThoughts.size()));
        for (int i = 0; i < subThoughts.size(); i++) {
            JsonNode st = subThoughts.get(i);
            String stType = st.isTextual() ? st.asText() : st.path("type").asText("");
            String stText = st.path("text").asText(st.path("content").asText(""));
            String stEntity = st.path("entity").asText("");
            attrs.put(SubThoughtAttributeKeys.type(i), stType);
            if (!stText.isEmpty()) attrs.put(SubThoughtAttributeKeys.text(i), stText);
            if (!stEntity.isEmpty()) attrs.put(SubThoughtAttributeKeys.entity(i), stEntity);
        }
    }

    private static void buildHabituation(Map<String, String> attrs, JsonNode cogNode, JsonNode mem) {
        JsonNode hab = cogNode.get("habituation");
        if (hab == null) hab = mem.get("habituation");
        if (hab != null && hab.isObject()) {
            if (hab.has("novelty")) attrs.put("habituation-novelty", hab.get("novelty").asText());
            if (hab.has("score")) attrs.put("habituation-score", String.format("%.2f", hab.get("score").asDouble()));
            if (hab.has("echoes")) attrs.put("habituation-echoes", hab.get("echoes").asText());
        }
    }

    private static void buildCapsInputs(Map<String, String> attrs, JsonNode cogNode, JsonNode mem) {
        JsonNode caps = cogNode.get("caps_inputs");
        if (caps == null) caps = mem.get("caps_inputs");
        if (caps != null && caps.isObject()) {
            var sb = new StringBuilder();
            var fields = caps.fields();
            while (fields.hasNext()) {
                var f = fields.next();
                if (!sb.isEmpty()) sb.append(",");
                sb.append(f.getKey()).append(":").append(String.format("%.2f", f.getValue().asDouble()));
            }
            if (!sb.isEmpty()) attrs.put("caps-inputs", sb.toString());
        }
    }

    private static void buildCapsExpectedOutputs(Map<String, String> attrs, JsonNode cogNode, JsonNode mem) {
        JsonNode capsExpected = cogNode.get("caps_expected_outputs");
        if (capsExpected == null) capsExpected = mem.get("caps_expected_outputs");
        if (capsExpected != null && capsExpected.isObject()) {
            var sb = new StringBuilder();
            var fields = capsExpected.fields();
            while (fields.hasNext()) {
                var f = fields.next();
                if (f.getValue().isNumber()) {
                    if (!sb.isEmpty()) sb.append(",");
                    sb.append(f.getKey()).append(":").append(String.format("%.2f", f.getValue().asDouble()));
                }
            }
            if (!sb.isEmpty()) attrs.put("caps-expected-outputs", sb.toString());
        }
    }

    private static void buildGoalImpacts(Map<String, String> attrs, JsonNode cogNode, JsonNode mem) {
        JsonNode goalImpacts = cogNode.get("goal_impacts");
        if (goalImpacts == null) goalImpacts = mem.get("goal_impacts");
        if (goalImpacts != null && goalImpacts.isArray() && !goalImpacts.isEmpty()) {
            var sb = new StringBuilder();
            for (JsonNode g : goalImpacts) {
                if (!sb.isEmpty()) sb.append("|");
                sb.append(g.path("goal").asText()).append(":").append(g.path("relationship").asText());
            }
            attrs.put("goal-impacts", sb.toString());
        }
    }

    private static void buildRelationship(Map<String, String> attrs, JsonNode cogNode, JsonNode mem) {
        JsonNode rel = cogNode.get("relationship");
        if (rel == null) rel = mem.get("relationship");
        if (rel != null && rel.isObject()) {
            if (rel.has("quality_signal")) attrs.put("quality-signal", rel.get("quality_signal").asText());
            if (rel.has("other_agent")) attrs.put("other-agent", rel.get("other_agent").asText());
            if (rel.has("trust_trajectory")) attrs.put("trust-trajectory", rel.get("trust_trajectory").asText());
        }
    }

    private static void buildGutFeeling(Map<String, String> attrs, JsonNode cogNode, JsonNode mem) {
        JsonNode gutFeeling = mem.get("gut_feeling");
        if (gutFeeling == null) gutFeeling = cogNode.get("gut_feeling");
        if (gutFeeling != null && gutFeeling.isObject()) {
            if (gutFeeling.has("valence")) attrs.put("gut-feeling-valence", gutFeeling.get("valence").asText());
            if (gutFeeling.has("intensity"))
                attrs.put("gut-feeling-intensity", String.format("%.2f", gutFeeling.get("intensity").asDouble()));
            if (gutFeeling.has("resonance")) attrs.put("gut-feeling-resonance", gutFeeling.get("resonance").asText());
        }
    }

    private static final java.util.Set<String> STRUCTURAL_FIELDS = java.util.Set.of(
            "text", "domain", "pad", "confidence", "cognitive",
            "event_type", "period", "source_passage", "enrichment_version",
            "extraction_method", "extraction_pass", "extraction_phase",
            "enrichment_timestamp", "pad_justification", "drive_justification",
            "confidence_justification", "temporal_period", "contradicts",
            "developmental_period", "situation_types", "salience_multiplier",
            "reinforcement_schedule", "belief_extraction", "caps_training_labels",
            "defense_mechanisms", "moral_reasoning", "cultural_context",
            "mentioned_entities", "related_entities", "source_start", "source_end",
            "reflection_level", "source_memory_indices",
            "occ_emotions", "action_tendencies", "cognitive_distortions",
            "sec", "sec_appraisal", "drive_impact", "sub_thoughts",
            "habituation", "caps_inputs", "caps_expected_outputs",
            "goal_impacts", "relationship", "gut_feeling");

    private static void passUnknownFields(Map<String, String> attrs, JsonNode mem) {
        var fields = mem.fields();
        while (fields.hasNext()) {
            var f = fields.next();
            if (STRUCTURAL_FIELDS.contains(f.getKey())) continue;
            if (attrs.containsValue(f.getValue().asText(null))) continue;
            String key = f.getKey();
            if (!attrs.containsKey(key) && f.getValue().isValueNode()) {
                attrs.put(key, f.getValue().asText());
            }
        }
    }

    static List<String> detectMentionedEntities(String text, Map<String, String> attrs, List<String> nodeNames) {
        var searchable = new StringBuilder();
        if (text != null) searchable.append(text);
        for (var v : attrs.values()) {
            if (v != null) searchable.append(' ').append(v);
        }
        String corpus = searchable.toString().toLowerCase();

        var mentioned = new LinkedHashSet<String>();
        for (var name : nodeNames) {
            if (name.length() < 4) continue;
            if (containsWord(corpus, name)) {
                mentioned.add(name);
            }
            String[] parts = name.split("\\s+");
            if (parts.length > 1) {
                for (var part : parts) {
                    if (part.length() >= 5 && containsWord(corpus, part)) {
                        mentioned.add(name);
                        break;
                    }
                }
            }
        }
        return new ArrayList<>(mentioned);
    }

    private static boolean containsWord(String text, String word) {
        int idx = 0;
        while ((idx = text.indexOf(word, idx)) >= 0) {
            boolean startOk = idx == 0 || !Character.isLetterOrDigit(text.charAt(idx - 1));
            boolean endOk = idx + word.length() >= text.length() || !Character.isLetterOrDigit(text.charAt(idx + word.length()));
            if (startOk && endOk) return true;
            idx++;
        }
        return false;
    }
}
