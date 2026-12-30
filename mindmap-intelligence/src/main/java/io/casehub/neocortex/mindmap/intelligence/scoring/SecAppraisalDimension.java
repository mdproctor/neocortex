package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;

final class SecAppraisalDimension implements ConnectomeDimension {

    @Override
    public DimensionScore score(ScoringContext ctx) {
        var mems = ScoringHelper.experienceMemories(ctx);
        int total = mems.size();
        if (total == 0) {
            return new DimensionScore("sec_appraisal", RichnessGrade.NONE, 0, 0, 0.0,
                    "No experience memories");
        }
        int count = 0;
        for (Memory m : mems) {
            int secFields = 0;
            for (String key : m.attributes().keySet()) {
                if (key.startsWith("sec-")) secFields++;
            }
            if (secFields >= 3) count++;
        }
        double pct = (double) count / total;
        return new DimensionScore("sec_appraisal", ScoringHelper.gradeOrNone(count, pct, 0.60, 0.30),
                count, total, pct,
                count + "/" + total + " experience memories have appraisal dimensions");
    }
}
