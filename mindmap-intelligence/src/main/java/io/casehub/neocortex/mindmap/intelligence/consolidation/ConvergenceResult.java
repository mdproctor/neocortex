package io.casehub.neocortex.mindmap.intelligence.consolidation;

import java.util.List;

public record ConvergenceResult(
        List<PassResult> passes,
        boolean converged,
        int totalPasses,
        String reason
) {}
