package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

final class MoralReasoningDimension implements ConnectomeDimension {

    static final List<String> KEYWORDS = List.of(
            "moral", "ethical", "justice", "fairness", "loyalty", "duty", "honor",
            "right and wrong", "conscience", "guilt", "shame", "righteous",
            "obligation", "principle", "virtue", "sin", "transgression",
            "sanctity", "sacred", "dignity", "compassion", "cruelty");

    @Override
    public DimensionScore score(ScoringContext ctx) {
        var mems = ScoringHelper.experienceMemories(ctx);
        int total = mems.size();
        if (total == 0) {
            return new DimensionScore("moral_reasoning", RichnessGrade.NONE, 0, 0, 0.0,
                    "No experience memories");
        }
        int structuredCount = 0;
        var foundations = new HashSet<String>();
        for (Memory m : mems) {
            String mr = m.attributes().get("moral-reasoning");
            if (mr != null && !mr.isBlank()) {
                structuredCount++;
                if (mr.contains("foundation")) {
                    for (String part : mr.split("[,}]")) {
                        if (part.contains("foundation")) {
                            int idx = part.indexOf(':');
                            if (idx >= 0) {
                                String f = part.substring(idx + 1).replace("\"", "").strip();
                                if (!f.isEmpty()) foundations.add(f);
                            }
                        }
                    }
                }
            }
        }
        var texts = new ArrayList<String>();
        for (Memory m : mems) texts.add(m.text());
        int keywordHits = ScoringHelper.keywordCount(texts, KEYWORDS);

        int count = Math.max(structuredCount, keywordHits);
        double pct = total > 0 ? (double) count / total : 0;

        RichnessGrade grade;
        if (count == 0) {
            grade = RichnessGrade.NONE;
        } else if ((structuredCount >= 8 && foundations.size() >= 3) || (count >= 10 && pct >= 0.15)) {
            grade = RichnessGrade.RICH;
        } else if ((structuredCount >= 3 && foundations.size() >= 2) || (count >= 4 && pct >= 0.05)) {
            grade = RichnessGrade.ADEQUATE;
        } else {
            grade = RichnessGrade.THIN;
        }
        return new DimensionScore("moral_reasoning", grade, count, total, pct,
                structuredCount + " structured + " + keywordHits + " keyword hits, "
                        + foundations.size() + " moral foundations");
    }
}
