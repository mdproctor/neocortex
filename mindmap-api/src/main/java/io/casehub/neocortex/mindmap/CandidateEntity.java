package io.casehub.neocortex.mindmap;

public record CandidateEntity(
    String entityId,
    String entityName,
    String unmatchedText,
    double jwSimilarity
) {}
