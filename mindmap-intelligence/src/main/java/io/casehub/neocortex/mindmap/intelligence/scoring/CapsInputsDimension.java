package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;

import java.util.HashSet;

final class CapsInputsDimension implements ConnectomeDimension {

    @Override
    public DimensionScore score(ScoringContext ctx) {
        var mems = ScoringHelper.experienceMemories(ctx);
        int total = mems.size();
        if (total == 0) {
            return new DimensionScore("caps_inputs", RichnessGrade.NONE, 0, 0, 0.0,
                    "No experience memories");
        }
        int count = 0;
        var allFields = new HashSet<String>();
        for (Memory m : mems) {
            String ci = m.attributes().get("caps-inputs");
            if (ci == null || ci.isBlank()) continue;
            var active = new java.util.ArrayList<String>();
            for (String entry : ci.split(",")) {
                String[] parts = entry.split(":");
                if (parts.length > 1) {
                    try {
                        if (Double.parseDouble(parts[1].strip()) > 0.3) {
                            active.add(parts[0].strip());
                        }
                    } catch (NumberFormatException ignored) {}
                }
            }
            if (active.size() >= 3) {
                count++;
                allFields.addAll(active);
            }
        }
        double pct = (double) count / total;
        int fieldCount = allFields.size();
        RichnessGrade grade;
        if (count == 0) {
            grade = RichnessGrade.NONE;
        } else if (pct >= 0.50 && fieldCount >= 5) {
            grade = RichnessGrade.RICH;
        } else if (pct >= 0.25 && fieldCount >= 3) {
            grade = RichnessGrade.ADEQUATE;
        } else {
            grade = RichnessGrade.THIN;
        }
        return new DimensionScore("caps_inputs", grade, count, total, pct,
                count + "/" + total + " memories with ≥3 active CAPS inputs, " + fieldCount + " distinct fields");
    }
}
