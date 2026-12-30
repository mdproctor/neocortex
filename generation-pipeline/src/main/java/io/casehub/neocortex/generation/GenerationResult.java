package io.casehub.neocortex.generation;

import io.casehub.neocortex.mindmap.intelligence.scoring.ConnectomeReport;

public record GenerationResult(
    int passagesProcessed,
    int entitiesCreated,
    int edgesCreated,
    int memoriesCreated,
    int mergesPerformed,
    boolean personalityDerived,
    ConnectomeReport connectomeReport
) {}
