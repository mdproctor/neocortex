package io.casehub.neocortex.generation;

import java.time.Instant;
import java.util.List;

public record AnnotatedPassage(
    String originalText,
    List<ResolvedEntity> trieMatches,
    List<CandidateEntity> jwCandidates,
    List<String> coOccurrenceEntityIds,
    String source,
    String category,
    Instant dateHint
) {
    public AnnotatedPassage {
        trieMatches = List.copyOf(trieMatches);
        jwCandidates = List.copyOf(jwCandidates);
        coOccurrenceEntityIds = List.copyOf(coOccurrenceEntityIds);
    }
}
