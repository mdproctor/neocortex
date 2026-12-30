package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;

final class HabituationDimension implements ConnectomeDimension {

    @Override
    public DimensionScore score(ScoringContext ctx) {
        var mems = ScoringHelper.experienceMemories(ctx);
        int total = mems.size();
        if (total == 0) {
            return new DimensionScore("habituation", RichnessGrade.NONE, 0, 0, 0.0,
                    "No experience memories");
        }
        int memsWithHab = 0;
        int habituatedCount = 0;
        int familiarCount = 0;
        int novelCount = 0;
        for (Memory m : mems) {
            String novelty = m.attributes().get("habituation-novelty");
            if (novelty != null && !novelty.isBlank()) {
                memsWithHab++;
                switch (novelty.strip().toLowerCase()) {
                    case "habituated" -> habituatedCount++;
                    case "familiar" -> familiarCount++;
                    case "novel" -> novelCount++;
                }
            }
        }
        double coverage = (double) memsWithHab / total;
        boolean hasTrajectory = habituatedCount >= 3;
        boolean hasVariety = habituatedCount > 0 && familiarCount > 0 && novelCount > 0;

        RichnessGrade grade;
        if (memsWithHab == 0) {
            grade = RichnessGrade.NONE;
        } else if (hasTrajectory && hasVariety && coverage >= 0.50) {
            grade = RichnessGrade.RICH;
        } else if ((habituatedCount >= 1 || familiarCount >= 3) && coverage >= 0.30) {
            grade = RichnessGrade.ADEQUATE;
        } else {
            grade = RichnessGrade.THIN;
        }
        return new DimensionScore("habituation", grade, habituatedCount, total, coverage,
                memsWithHab + "/" + total + " with habituation data: "
                        + novelCount + " novel, " + familiarCount + " familiar, " + habituatedCount + " habituated");
    }
}
