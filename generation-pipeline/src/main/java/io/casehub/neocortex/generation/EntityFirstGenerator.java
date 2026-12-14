package io.casehub.neocortex.generation;

import io.casehub.platform.agent.AgentEvent;
import io.casehub.platform.agent.AgentProvider;
import io.casehub.platform.agent.AgentSessionConfig;

import java.time.Duration;
import java.util.logging.Logger;
import java.util.stream.Collectors;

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

    private final AgentProvider agentProvider;

    public EntityFirstGenerator(AgentProvider agentProvider) {
        this.agentProvider = agentProvider;
    }

    public String generateInventory(String subjectName) {
        String userPrompt = "Produce a complete entity inventory for: " + subjectName
                + "\n\nBe exhaustive. Include every person, place, event, organisation, "
                + "concept, project, and goal from their entire life. This is a completeness "
                + "test — gaps are permanent.";
        return invokeLlm(INVENTORY_PROMPT, userPrompt);
    }

    private String invokeLlm(String systemPrompt, String userPrompt) {
        try {
            var events = agentProvider.invoke(AgentSessionConfig.of(systemPrompt, userPrompt))
                    .collect().asList()
                    .await().atMost(Duration.ofMinutes(10));

            boolean hasError = events.stream()
                    .filter(AgentEvent.InvocationComplete.class::isInstance)
                    .map(AgentEvent.InvocationComplete.class::cast)
                    .anyMatch(AgentEvent.InvocationComplete::isError);
            if (hasError) {
                LOG.warning("LLM invocation completed with error");
                return null;
            }

            String text = events.stream()
                    .filter(AgentEvent.TextDelta.class::isInstance)
                    .map(AgentEvent.TextDelta.class::cast)
                    .map(AgentEvent.TextDelta::text)
                    .collect(Collectors.joining());

            return text.isEmpty() ? null : text;
        } catch (Exception e) {
            LOG.warning("LLM invocation failed: " + e.getMessage());
            return null;
        }
    }
}
