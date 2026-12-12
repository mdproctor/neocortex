package io.casehub.neocortex.generation;

public record CandidateEntity(
    String entityId,
    String entityName,
    String unmatchedText,
    double jwSimilarity
) {}
