package io.casehub.neocortex.mindmap.intelligence;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

final class MemoryExtractionJsonParser {

    private static final Logger LOG = Logger.getLogger(MemoryExtractionJsonParser.class.getName());
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private MemoryExtractionJsonParser() {}

    static MemoryExtractionResult parse(String json) {
        try {
            String cleaned = json.strip();
            if (cleaned.startsWith("```json")) cleaned = cleaned.substring(7);
            else if (cleaned.startsWith("```")) cleaned = cleaned.substring(3);
            if (cleaned.endsWith("```")) cleaned = cleaned.substring(0, cleaned.length() - 3);
            cleaned = cleaned.strip();

            JsonNode root = MAPPER.readTree(cleaned);
            JsonNode memoriesNode = root.has("memories") ? root.get("memories") : root;
            if (!memoriesNode.isArray()) {
                LOG.warning("Memory extraction response is not an array");
                return new MemoryExtractionResult(List.of());
            }

            var memories = new ArrayList<ExtractedMemory>();
            for (JsonNode m : memoriesNode) {
                String text = textField(m, "text");
                if (text == null || text.isBlank()) continue;

                String domain = textField(m, "domain");
                if (domain == null) domain = "experience";

                String eventType = textField(m, "event_type");
                String subject = textField(m, "subject");
                String period = textField(m, "period");
                String devPeriod = textField(m, "developmental_period");

                List<String> relatedEntities = stringList(m, "related_entities");
                List<String> situationTypes = stringList(m, "situation_types");

                Double salience = m.has("salience_multiplier") && m.get("salience_multiplier").isNumber()
                        ? m.get("salience_multiplier").asDouble() : null;

                Map<String, String> extra = new HashMap<>();
                if (m.has("quality_signal")) extra.put("quality_signal", m.get("quality_signal").asText());
                if (m.has("other_agent")) extra.put("other_agent", m.get("other_agent").asText());
                if (m.has("trust_trajectory")) extra.put("trust_trajectory", m.get("trust_trajectory").asText());
                if (m.has("reinforcement_schedule")) extra.put("reinforcement_schedule", m.get("reinforcement_schedule").asText());

                memories.add(new ExtractedMemory(text, domain, eventType, subject, period,
                        relatedEntities, devPeriod, situationTypes, salience, extra));
            }
            return new MemoryExtractionResult(memories);
        } catch (Exception e) {
            LOG.warning("Failed to parse memory extraction JSON: " + e.getMessage());
            return new MemoryExtractionResult(List.of());
        }
    }

    private static String textField(JsonNode node, String field) {
        return node.has(field) && node.get(field).isTextual() ? node.get(field).asText() : null;
    }

    private static List<String> stringList(JsonNode node, String field) {
        if (!node.has(field)) return List.of();
        JsonNode arr = node.get(field);
        if (arr.isTextual()) return List.of(arr.asText().split(",\\s*"));
        if (!arr.isArray()) return List.of();
        var result = new ArrayList<String>();
        for (JsonNode item : arr) {
            if (item.isTextual()) result.add(item.asText());
        }
        return result;
    }
}
