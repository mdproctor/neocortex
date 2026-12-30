package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.memory.experience.SubThoughtAttributeKeys;

import java.util.HashSet;

final class SubThoughtsDimension implements ConnectomeDimension {

    @Override
    public DimensionScore score(ScoringContext ctx) {
        var mems = ScoringHelper.experienceMemories(ctx);
        int total = mems.size();
        if (total == 0) {
            return new DimensionScore("sub_thoughts", RichnessGrade.NONE, 0, 0, 0.0,
                    "No experience memories");
        }
        int count = 0;
        var allTypes = new HashSet<String>();
        for (Memory m : mems) {
            String countStr = m.attributes().get(SubThoughtAttributeKeys.COUNT);
            if (countStr == null) continue;
            int stCount;
            try { stCount = Integer.parseInt(countStr); } catch (NumberFormatException e) { continue; }
            var typesInMem = new HashSet<String>();
            for (int i = 0; i < stCount; i++) {
                String type = m.attributes().get(SubThoughtAttributeKeys.type(i));
                if (type != null && !type.isBlank()) typesInMem.add(type);
            }
            if (typesInMem.size() >= 3) count++;
            allTypes.addAll(typesInMem);
        }
        double pct = (double) count / total;
        int typeCount = allTypes.size();
        RichnessGrade grade;
        if (count == 0 && allTypes.isEmpty()) {
            grade = RichnessGrade.NONE;
        } else if (pct >= 0.60 && typeCount >= 5) {
            grade = RichnessGrade.RICH;
        } else if (pct >= 0.30 && typeCount >= 3) {
            grade = RichnessGrade.ADEQUATE;
        } else {
            grade = RichnessGrade.THIN;
        }
        return new DimensionScore("sub_thoughts", grade, count, total, pct,
                count + "/" + total + " memories with ≥3 sub-thought types, " + typeCount + " distinct types");
    }
}
