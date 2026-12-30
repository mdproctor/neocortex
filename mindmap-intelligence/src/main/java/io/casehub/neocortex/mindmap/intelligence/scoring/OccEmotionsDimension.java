package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;

import java.util.HashSet;

final class OccEmotionsDimension implements ConnectomeDimension {

    @Override
    public DimensionScore score(ScoringContext ctx) {
        var mems = ScoringHelper.experienceMemories(ctx);
        int total = mems.size();
        if (total == 0) {
            return new DimensionScore("occ_emotions", RichnessGrade.NONE, 0, 0, 0.0,
                    "No experience memories");
        }
        var typesSeen = new HashSet<String>();
        int memsWithOcc = 0;
        for (Memory m : mems) {
            String occ = m.attributes().get("occ-emotions");
            if (occ != null && !occ.isBlank()) {
                memsWithOcc++;
                for (String entry : occ.split(",")) {
                    String type = entry.contains(":") ? entry.substring(0, entry.indexOf(':')) : entry;
                    type = type.strip();
                    if (!type.isEmpty()) typesSeen.add(type);
                }
            }
        }
        int typeCount = typesSeen.size();
        double coverage = (double) memsWithOcc / total;
        RichnessGrade grade;
        if (memsWithOcc == 0) {
            grade = RichnessGrade.NONE;
        } else if (typeCount >= 10 && coverage >= 0.50) {
            grade = RichnessGrade.RICH;
        } else if (typeCount >= 5 && coverage >= 0.25) {
            grade = RichnessGrade.ADEQUATE;
        } else {
            grade = RichnessGrade.THIN;
        }
        return new DimensionScore("occ_emotions", grade, typeCount, total, coverage,
                typeCount + " distinct emotion types across " + memsWithOcc + "/" + total + " memories");
    }
}
