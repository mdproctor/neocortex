package io.casehub.neocortex.generation.bioml;

import io.casehub.platform.agent.AgentProvider;
import io.casehub.platform.agent.AgentSessionConfig;

import java.time.Duration;

public class BiomlGenerator {

    static final String BIOML_SYSTEM_PROMPT = """
            You are a cognitive model author. Given an entity inventory \
            (JSON) for a biographical subject, produce a BioML document \
            that captures entities, relationships, life events, and \
            psychological annotations.

            BioML format rules:
            - Indentation-based (2 spaces per level), no curly braces or XML
            - @bioml header with version, subject, subject-name, sources
            - @entity blocks with type, canonical, aliases, confidence, source
            - @period blocks (nested in entities or top-level) with id and (date-range)
            - @event blocks within periods
            - @participant blocks within events for per-entity perspectives
            - > for inline relationships (> friend-of target)
            - psych blocks with: felt, pattern, mechanism, behavioral, contrast, trigger
            - computed sub-blocks with: appraisal (key=value), emotion (name(value)), \
              caps-input, evidence-weight
            - Multi-line descriptions use continuation indentation under description:
            - confidence values: stated, inferred, speculated
            - grounds: entityRef(trait) for grounding claims

            Example structure:
            @bioml
              version: 1
              subject: subject-id
              subject-name: "Full Name"
              sources: source1, source2

            @entity entity-id
              type: person
              canonical: "Full Name"
              aliases: [Alias1, "Alias Two"]
              confidence: stated
              source: source1

              @period period-id (1831-1836)
                role: description of role

                > relationship-type target-entity

                psych
                  felt: emotion1, emotion2
                  pattern: pattern1
                  mechanism: cause → effect
                  trigger: triggering-context

            @period top-level-period (1832-1835)

              @event event-id
                when: 1833
                where: location
                source: source1
                confidence: stated
                relates: related-entity-or-concept

                description:
                  Multi-line description of the event.
                  Continuation lines at same indent.

                @participant entity-ref
                  role: role-in-event
                  psych
                    felt: emotion1, emotion2
                    mechanism: cause → effect

                grounds: entity1(trait), entity2(trait)

            Respond with valid BioML only — no markdown fences, no commentary, \
            no explanation. Output the BioML document directly.""";

    private final AgentProvider agentProvider;

    public BiomlGenerator(AgentProvider agentProvider) {
        this.agentProvider = agentProvider;
    }

    public String generateBioml(String inventoryJson, String period) {
        String userPrompt = "Generate a BioML document for the following entity "
                + "inventory, focusing on the " + period + " period. "
                + "Include all entities from the inventory as @entity blocks. "
                + "Create @period and @event blocks for significant events. "
                + "Add psych annotations with felt emotions, patterns, mechanisms, "
                + "and triggers for each entity interaction. "
                + "Use > relationships within periods to capture social bonds.\n\n"
                + "Entity inventory:\n" + inventoryJson;

        var result = agentProvider.invokeBlocking(BIOML_SYSTEM_PROMPT, userPrompt,
                Duration.ofMinutes(10));
        return result.text().isEmpty() ? null : result.text();
    }
}
