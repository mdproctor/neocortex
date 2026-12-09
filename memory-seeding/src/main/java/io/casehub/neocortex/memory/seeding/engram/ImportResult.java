package io.casehub.neocortex.memory.seeding.engram;

public record ImportResult(
        int nodes,
        int edges,
        int memories,
        int enrichments,
        int trajectories,
        boolean personalityDerived,
        String subjectName
) {}
