package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;

final class AffectDimension implements ConnectomeDimension {

    @Override
    public DimensionScore score(ScoringContext ctx) {
        var mems = ScoringHelper.experienceMemories(ctx);
        int total = mems.size();
        if (total == 0) {
            return new DimensionScore("affect", RichnessGrade.NONE, 0, 0, 0.0,
                    "No experience memories");
        }
        int count = 0;
        for (Memory m : mems) {
            double p = m.pleasure() != null ? Math.abs(m.pleasure()) : 0;
            double a = m.arousal() != null ? Math.abs(m.arousal()) : 0;
            double d = m.dominance() != null ? Math.abs(m.dominance()) : 0;
            if (p > 0.1 || a > 0.1 || d > 0.1) count++;
        }
        double pct = (double) count / total;
        return new DimensionScore("affect", ScoringHelper.gradeOrNone(count, pct, 0.60, 0.30),
                count, total, pct,
                count + "/" + total + " experience memories have non-trivial PAD");
    }
}
