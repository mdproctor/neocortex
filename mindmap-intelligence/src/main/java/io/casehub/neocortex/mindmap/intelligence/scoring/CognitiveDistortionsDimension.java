package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;

import java.util.HashSet;

final class CognitiveDistortionsDimension implements ConnectomeDimension {

    @Override
    public DimensionScore score(ScoringContext ctx) {
        var mems = ScoringHelper.experienceMemories(ctx);
        int total = mems.size();
        if (total == 0) {
            return new DimensionScore("cognitive_distortions", RichnessGrade.NONE, 0, 0, 0.0,
                    "No experience memories");
        }
        var typesSeen = new HashSet<String>();
        int memsWith = 0;
        for (Memory m : mems) {
            String cd = m.attributes().get("cognitive-distortions");
            if (cd == null || cd.isBlank()) continue;
            boolean hasReal = false;
            for (String entry : cd.split(",")) {
                String type = entry.contains(":") ? entry.substring(0, entry.indexOf(':')) : entry;
                type = type.strip();
                if (!type.isEmpty() && !"none_present".equals(type)) {
                    typesSeen.add(type);
                    hasReal = true;
                }
            }
            if (hasReal) memsWith++;
        }
        int typeCount = typesSeen.size();
        double coverage = (double) memsWith / total;
        RichnessGrade grade;
        if (memsWith == 0) {
            grade = RichnessGrade.NONE;
        } else if (typeCount >= 5 && coverage >= 0.30) {
            grade = RichnessGrade.RICH;
        } else if (typeCount >= 3 && coverage >= 0.15) {
            grade = RichnessGrade.ADEQUATE;
        } else {
            grade = RichnessGrade.THIN;
        }
        return new DimensionScore("cognitive_distortions", grade, typeCount, total, coverage,
                typeCount + " distinct distortion types across " + memsWith + "/" + total + " memories");
    }
}
