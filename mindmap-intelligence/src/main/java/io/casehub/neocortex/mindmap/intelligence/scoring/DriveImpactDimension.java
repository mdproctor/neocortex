package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;

final class DriveImpactDimension implements ConnectomeDimension {

    @Override
    public DimensionScore score(ScoringContext ctx) {
        var mems = ScoringHelper.experienceMemories(ctx);
        int total = mems.size();
        if (total == 0) {
            return new DimensionScore("drive_impact", RichnessGrade.NONE, 0, 0, 0.0,
                    "No experience memories");
        }
        int count = 0;
        for (Memory m : mems) {
            String di = m.attributes().get("drive-impact");
            if (di == null || di.isBlank()) continue;
            int axes = 0;
            for (String entry : di.split(",")) {
                String[] parts = entry.split(":");
                if (parts.length > 1) {
                    try {
                        if (Math.abs(Double.parseDouble(parts[1].strip())) > 0.1) axes++;
                    } catch (NumberFormatException ignored) {}
                }
            }
            if (axes >= 3) count++;
        }
        double pct = (double) count / total;
        return new DimensionScore("drive_impact", ScoringHelper.gradeOrNone(count, pct, 0.60, 0.30),
                count, total, pct,
                count + "/" + total + " experience memories have ≥3-axis drive impact");
    }
}
