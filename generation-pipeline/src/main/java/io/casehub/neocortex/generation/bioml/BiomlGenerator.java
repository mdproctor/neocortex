package io.casehub.neocortex.generation.bioml;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.casehub.platform.agent.AgentProvider;

import java.time.Duration;

public class BiomlGenerator {

    static final String BIOML_SYSTEM_PROMPT = """
                                              You are a cognitive model author building a psychological \
                                              portrait of a biographical subject. You receive an entity \
                                              inventory (JSON) listing every person, place, concept, \
                                              activity, and organisation in the subject's life. Your task \
                                              is to produce a BioML document capturing the EVENTS, GOALS, \
                                              REFLECTIONS, and RELATIONSHIP DYNAMICS for a specified \
                                              life period.
                                              
                                              CRITICAL: Do NOT reproduce entity definitions from the \
                                              inventory. Entities are compiled separately. Your entire \
                                              output budget must go to cognitive richness: events with \
                                              per-participant psychological annotations, goals, beliefs, \
                                              fears, reflections, and relationship memories.
                                              
                                              What to produce:
                                              1. @period blocks for life phases with @event sub-blocks
                                              2. @event blocks with @participant perspectives and psych
                                              3. @goal blocks — what the subject pursued and why
                                              4. @belief blocks — settled convictions
                                              5. @fear blocks — anxieties and avoidances
                                              6. @reflection blocks — meta-observations and learned patterns
                                              7. @relationship blocks — interpersonal dynamics with psych
                                              
                                              BioML format rules:
                                              - @bioml header with version, subject, subject-name, sources
                                              - @period id (date-range) — life phases
                                              - @event id — significant events
                                                - when, where, source, confidence, relates, description
                                                - @participant entity-ref — per-entity perspective
                                                  - role, psych block
                                                - grounds: entity(trait) for grounding claims
                                              - @goal id — pursued objectives
                                                - content: "what the subject wants"
                                                - holder: entity-ref
                                                - confidence: stated/inferred/speculated
                                              - @belief id — settled convictions
                                                - content, holder, confidence, source
                                              - @fear id — anxieties
                                                - content, holder, confidence
                                              - @reflection id — meta-observations
                                                - content: "pattern or strategy the subject learned"
                                                - holder: entity-ref
                                              - @relationship entity-ref
                                                - target: other-entity
                                                - type: relationship-type
                                                - psych block with felt, pattern, mechanism, trigger
                                                - description: narrative of the dynamic
                                              - psych blocks: felt, pattern, mechanism, behavioral, \
                                                contrast, trigger
                                              - computed sub-blocks: appraisal (key=value), \
                                                emotion (name(value)), caps-input, evidence-weight
                                              - Indentation-based (2 spaces), no curly braces or XML
                                              - Multi-line text uses continuation indentation
                                              - Reference entities by their inventory id
                                              
                                              Be exhaustive. Include every event, goal, belief, fear, \
                                              reflection, and relationship you can derive from the \
                                              inventory and your knowledge of the subject. Do not \
                                              curate or filter for importance — downstream processing \
                                              handles relevance ranking and restructuring. Mundane \
                                              events are still events. Minor relationships still \
                                              matter. Capture everything.
                                              
                                              Respond with valid BioML only — no markdown fences, \
                                              no commentary. Output the BioML document directly.""";

    private final AgentProvider agentProvider;

    public BiomlGenerator(AgentProvider agentProvider) {
        this.agentProvider = agentProvider;
    }

    public String generateBioml(String inventoryJson, String period) {
        String condensed = condenseInventory(inventoryJson);
        String userPrompt = "Generate BioML cognitive content for the "
                            + period + " period of the subject's life.\n\n"
                            + "DO NOT list entity definitions — they are compiled "
                            + "separately from the inventory. Focus your entire output "
                            + "on events (with participants and psych), goals, beliefs, "
                            + "fears, reflections, and relationship dynamics.\n\n"
                            + "Reference entities by their id from this entity reference list:\n"
                            + condensed;

        String  lastResponse  = null;
        boolean lastTruncated = false;

        for (int attempt = 1; attempt <= 3; attempt++) {
            var result = agentProvider.invokeBlocking(BIOML_SYSTEM_PROMPT, userPrompt,
                                                      Duration.ofMinutes(15));
            String text = result.text();

            if (text == null || text.isEmpty()) {
                lastResponse  = text;
                lastTruncated = false;
                continue;
            }

            var validation = BiomlParser.validate(text);
            if (!validation.valid()) {
                lastResponse  = text;
                lastTruncated = true;
                continue;
            }

            return text;
        }

        throw new BiomlGenerationException(
                lastTruncated ? "BioML generation produced truncated output after 3 attempts"
                              : "BioML generation produced empty output after 3 attempts",
                lastResponse, lastTruncated, 3);
    }

    static String condenseInventory(String inventoryJson) {
        try {
            ObjectMapper mapper    = new ObjectMapper();
            JsonNode     root      = mapper.readTree(inventoryJson);
            ObjectNode   condensed = mapper.createObjectNode();
            condensed.put("subject", root.path("subject").asText());

            ArrayNode entities = mapper.createArrayNode();
            for (JsonNode entity : root.path("entities")) {
                ObjectNode e = mapper.createObjectNode();
                e.put("id", entity.get("id").asText());
                e.put("name", entity.get("name").asText());
                e.put("type", entity.get("type").asText());
                entities.add(e);
            }
            condensed.set("entities", entities);

            return mapper.writeValueAsString(condensed);
        } catch (Exception e) {
            return inventoryJson;
        }
    }

}
