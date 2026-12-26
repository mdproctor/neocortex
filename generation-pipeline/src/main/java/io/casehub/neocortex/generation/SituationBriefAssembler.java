package io.casehub.neocortex.generation;

import io.casehub.neocortex.generation.bioml.BiomlBlock;
import io.casehub.neocortex.generation.bioml.BiomlDocument;

import java.util.ArrayList;
import java.util.List;

/**
 * Assembles a {@link SituationBrief} from compiled BioML data for a specific event.
 *
 * <p>This is the "code-assembled brief" half of the mode-separation architecture:
 * the orchestrator uses compiled data (not LLM recall) to build a targeted brief,
 * which is then handed to a fresh LLM call with no prior context.
 */
public final class SituationBriefAssembler {

    private SituationBriefAssembler() {}

    public static SituationBrief assemble(BiomlDocument doc, String eventId) {
        var event = findEvent(doc, eventId);
        if (event == null) {
            throw new IllegalArgumentException("Event not found: " + eventId);
        }

        var participants = new ArrayList<SituationBrief.ParticipantBrief>();
        for (var p : event.participants()) {
            String name = resolveEntityName(doc, p.entityRef());
            String relationship = resolveRelationship(doc, p.entityRef());
            String priorContext = summarisePriorPsych(doc, p.entityRef());
            participants.add(new SituationBrief.ParticipantBrief(
                    name, p.role(), relationship, priorContext));
        }

        var relatedNames = new ArrayList<String>();
        for (String ref : event.relates()) {
            String name = resolveEntityName(doc, ref);
            if (name != null) relatedNames.add(name);
        }

        String contextNarrative = buildContextNarrative(doc, eventId);

        return new SituationBrief(
                doc.header().subjectName(),
                eventId,
                event.description(),
                event.when(),
                event.where(),
                List.copyOf(participants),
                List.copyOf(relatedNames),
                contextNarrative
        );
    }

    private static BiomlBlock.Event findEvent(BiomlDocument doc, String eventId) {
        for (var period : doc.periods()) {
            var found = findEventInPeriod(period, eventId);
            if (found != null) return found;
        }
        for (var entity : doc.entities()) {
            for (var period : entity.periods()) {
                var found = findEventInPeriod(period, eventId);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static BiomlBlock.Event findEventInPeriod(BiomlBlock.Period period, String eventId) {
        for (var event : period.events()) {
            if (event.id().equals(eventId)) return event;
        }
        for (var sub : period.subPeriods()) {
            var found = findEventInPeriod(sub, eventId);
            if (found != null) return found;
        }
        return null;
    }

    private static String resolveEntityName(BiomlDocument doc, String entityRef) {
        for (var entity : doc.entities()) {
            if (entity.id().equals(entityRef)) {
                return entity.canonical();
            }
        }
        return entityRef;
    }

    private static String resolveRelationship(BiomlDocument doc, String entityRef) {
        for (var entity : doc.entities()) {
            if (entity.id().equals(entityRef)) {
                var rels = entity.relationships();
                if (!rels.isEmpty()) {
                    return rels.getFirst().type() + " of " + doc.header().subjectName();
                }
            }
        }
        return null;
    }

    private static String summarisePriorPsych(BiomlDocument doc, String entityRef) {
        for (var entity : doc.entities()) {
            if (entity.id().equals(entityRef) && !entity.psychBlocks().isEmpty()) {
                var psych = entity.psychBlocks().getFirst();
                if (!psych.felt().isEmpty()) {
                    return "Previously felt: " + String.join(", ", psych.felt());
                }
            }
        }
        return null;
    }

    private static String buildContextNarrative(BiomlDocument doc, String eventId) {
        var relevant = new ArrayList<String>();
        for (var cognitive : doc.cognitiveEntries()) {
            if ("belief".equals(cognitive.kind()) || "reflection".equals(cognitive.kind())) {
                relevant.add(cognitive.kind() + ": " + cognitive.content());
            }
        }
        for (var theme : doc.themes()) {
            if (theme.description() != null && !theme.description().isBlank()) {
                relevant.add(theme.kind() + ": " + theme.description());
            }
        }
        if (relevant.isEmpty()) return null;
        return String.join("; ", relevant.subList(0, Math.min(5, relevant.size())));
    }
}
