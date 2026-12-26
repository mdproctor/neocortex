package io.casehub.neocortex.generation;

import java.util.List;

/**
 * A targeted brief for one situation, following the golden brief pattern:
 * who the person is to the subject, what happened, how they feel.
 *
 * <p>Used by the mode-separation architecture where an orchestrator assembles
 * briefs from compiled data, then hands each to a fresh LLM call with no
 * prior context.
 */
public record SituationBrief(
        String subjectName,
        String eventId,
        String eventDescription,
        String when,
        String where,
        List<ParticipantBrief> participants,
        List<String> relatedEntityNames,
        String contextNarrative
) {

    public record ParticipantBrief(
            String entityName,
            String role,
            String relationshipToSubject,
            String priorEmotionalContext
    ) {}

    public String render() {
        var sb = new StringBuilder();
        sb.append("## Situation: ").append(eventId).append("\n\n");
        sb.append("**When:** ").append(when != null ? when : "unspecified").append("\n");
        if (where != null) sb.append("**Where:** ").append(where).append("\n");
        sb.append("\n**What happened:** ").append(eventDescription).append("\n\n");

        if (contextNarrative != null && !contextNarrative.isBlank()) {
            sb.append("**Context:** ").append(contextNarrative).append("\n\n");
        }

        sb.append("**Participants:**\n");
        for (var p : participants) {
            sb.append("- **").append(p.entityName()).append("** (").append(p.role()).append(")");
            if (p.relationshipToSubject() != null) {
                sb.append(" — ").append(p.relationshipToSubject());
            }
            sb.append("\n");
            if (p.priorEmotionalContext() != null) {
                sb.append("  Prior emotional context: ").append(p.priorEmotionalContext()).append("\n");
            }
        }

        if (!relatedEntityNames.isEmpty()) {
            sb.append("\n**Related:** ").append(String.join(", ", relatedEntityNames)).append("\n");
        }

        return sb.toString();
    }
}
