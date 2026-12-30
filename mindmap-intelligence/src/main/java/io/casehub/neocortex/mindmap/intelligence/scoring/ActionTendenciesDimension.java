package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;

import java.util.HashSet;

final class ActionTendenciesDimension implements ConnectomeDimension {

    @Override
    public DimensionScore score(ScoringContext ctx) {
        var mems = ScoringHelper.experienceMemories(ctx);
        int total = mems.size();
        if (total == 0) {
            return new DimensionScore("action_tendencies", RichnessGrade.NONE, 0, 0, 0.0,
                    "No experience memories");
        }
        int count = 0;
        var typesSeen = new HashSet<String>();
        for (Memory m : mems) {
            String at = m.attributes().get("action-tendencies");
            if (at == null || at.isBlank()) continue;
            boolean hasNontrivial = false;
            for (String entry : at.split(",")) {
                String[] parts = entry.split(":");
                String type = parts[0].strip();
                double intensity = parts.length > 1 ? parseDouble(parts[1].strip()) : 0;
                if (intensity > 0.2) {
                    hasNontrivial = true;
                    if (!type.isEmpty()) typesSeen.add(type);
                }
            }
            if (hasNontrivial) count++;
        }
        double pct = (double) count / total;
        int typeCount = typesSeen.size();
        RichnessGrade grade;
        if (count == 0) {
            grade = RichnessGrade.NONE;
        } else if (pct >= 0.60 && typeCount >= 4) {
            grade = RichnessGrade.RICH;
        } else if (pct >= 0.30 && typeCount >= 2) {
            grade = RichnessGrade.ADEQUATE;
        } else {
            grade = RichnessGrade.THIN;
        }
        return new DimensionScore("action_tendencies", grade, count, total, pct,
                count + "/" + total + " memories with non-trivial tendencies, " + typeCount + " distinct types");
    }

    private static double parseDouble(String s) {
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return 0; }
    }
}
