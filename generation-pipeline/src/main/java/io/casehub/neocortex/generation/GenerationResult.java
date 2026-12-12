package io.casehub.neocortex.generation;

public record GenerationResult(
    int passagesProcessed,
    int entitiesCreated,
    int edgesCreated,
    int memoriesCreated,
    int mergesPerformed,
    boolean personalityDerived
) {}
