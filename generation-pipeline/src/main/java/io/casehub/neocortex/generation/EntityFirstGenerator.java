package io.casehub.neocortex.generation;

import dev.langchain4j.model.chat.ChatModel;

import java.util.logging.Logger;

public class EntityFirstGenerator {

    private static final Logger LOG = Logger.getLogger(EntityFirstGenerator.class.getName());

    static final String INVENTORY_PROMPT = """
            You are a knowledge graph completeness agent. Your task is to produce an EXHAUSTIVE \
            inventory of every entity associated with the specified subject. This inventory will \
            be used as a coverage checklist — anything you miss here will never be discovered.

            Be laser-focused on COMPLETENESS. This is an enumeration task, not a narrative task. \
            Your goal is to recall every person, place, event, organisation, concept, work, and \
            relationship associated with this subject.

            Produce a JSON object with this structure:
            {
              "subject": "subject name",
              "entities": [
                {
                  "id": "kebab-case-canonical-id",
                  "name": "Display Name",
                  "type": "PERSON|PLACE|ORGANISATION|ACTIVITY|CONCEPT|PROJECT|GOAL",
                  "aliases": ["alternative names, nicknames, titles, shortened forms"],
                  "significance": "one-line description of relevance to the subject",
                  "confidence": "STATED|INFERRED|SPECULATED",
                  "confidence_reason": "why this confidence level"
                }
              ],
              "relationships": [
                {
                  "source": "entity-id",
                  "target": "entity-id",
                  "type": "relationship-type",
                  "confidence": "STATED|INFERRED|SPECULATED"
                }
              ],
              "omissions": [
                {
                  "name": "entity or topic deliberately excluded",
                  "reason": "why it was excluded",
                  "confidence_if_included": "SPECULATED",
                  "worth_verifying": true
                }
              ]
            }

            Relationship types to use: mentor-of, student-of, married-to, child-of, parent-of, \
            sibling-of, colleague-of, rival-of, friend-of, influenced-by, member-of, located-in, \
            created, contributed-to, participated-in, at, pursues, enables, blocks, inspired-by, \
            treated-by, championed, published.

            Confidence levels:
            - STATED: I am certain this entity is real and relevant — well-documented
            - INFERRED: I believe this is right based on what I know — likely correct
            - SPECULATED: I think this might be associated but I'm not fully sure of the details

            Rules:
            1. Include EVERY person the subject interacted with or was causally influenced by
            2. Include EVERY place with emotional or intellectual significance
            3. Include EVERY significant event, publication, discovery
            4. Include key concepts, theories, and intellectual contributions
            5. Include goals, ambitions, and projects
            6. For each entity, list all known aliases, nicknames, titles, and shortened forms
            7. For each entity, provide at least one relationship and a confidence level
            8. Err on the side of INCLUSION — a low-confidence entity is better than a gap
            9. Record what you deliberately EXCLUDED in the omissions section with reasons
            10. Do NOT include entities with no causal connection to the subject's inner life \
            (posthumous memorials, modern projects, entities they never knew about)
            11. Respond with valid JSON only — no markdown fences, no commentary""";

    private final ChatModel chatModel;

    public EntityFirstGenerator(ChatModel chatModel) {
        this.chatModel = chatModel;
    }

    public String generateInventory(String subjectName) {
        return generateInventory(subjectName, java.util.List.of());
    }

    public String generateInventory(String subjectName,
                                    java.util.List<Passage> sourcePassages) {
        var sb = new StringBuilder();
        sb.append("Produce a complete entity inventory for: ").append(subjectName)
          .append("\n\nBe exhaustive. Include every person, place, event, organisation, ")
          .append("concept, project, and goal from their entire life. This is a completeness ")
          .append("test — gaps are permanent.");

        if (sourcePassages != null && !sourcePassages.isEmpty()) {
            sb.append("\n\nSource material about the subject follows. Use it to identify ")
              .append("entities that LLM parametric recall may miss — especially ")
              .append("lesser-known associates, private relationships, abandoned ")
              .append("projects, internal conflicts, and relationships with non-famous ")
              .append("people.\n\n");
            for (var passage : sourcePassages) {
                sb.append("---\n").append(passage.text()).append("\n");
            }
            sb.append("---");
        }

        return invokeLlm(INVENTORY_PROMPT, sb.toString());
    }

    private String invokeLlm(String systemPrompt, String userPrompt) {
        try {
            var messages = new java.util.ArrayList<dev.langchain4j.data.message.ChatMessage>();
            messages.add(dev.langchain4j.data.message.SystemMessage.from(systemPrompt));
            messages.add(dev.langchain4j.data.message.UserMessage.from(userPrompt));
            var response = chatModel.chat(dev.langchain4j.model.chat.request.ChatRequest.builder()
                                                                                        .messages(messages).build());
            String text = response.aiMessage().text();
            return text == null || text.isEmpty() ? null : text;
        } catch (Exception e) {
            LOG.warning("LLM invocation failed: " + e.getMessage());
            return null;
        }
    }
}
