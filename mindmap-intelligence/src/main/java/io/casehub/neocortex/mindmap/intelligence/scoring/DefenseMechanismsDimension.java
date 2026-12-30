package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

final class DefenseMechanismsDimension implements ConnectomeDimension {

    static final List<String> KEYWORDS = List.of(
            "sublimation", "denial", "projection", "rationalization", "repression",
            "displacement", "intellectualization", "reaction formation",
            "compartmentalization", "regression", "humor as defense",
            "channeled", "redirected anger", "refused to acknowledge",
            "transformed pain into", "suppressed", "avoided confronting",
            "pretended", "masked", "converted suffering");

    @Override
    public DimensionScore score(ScoringContext ctx) {
        var mems = ScoringHelper.experienceMemories(ctx);
        int total = mems.size();
        if (total == 0) {
            return new DimensionScore("defense_mechanisms", RichnessGrade.NONE, 0, 0, 0.0,
                    "No experience memories");
        }
        int structuredCount = 0;
        var typesSeen = new HashSet<String>();
        for (Memory m : mems) {
            String dm = m.attributes().get("defense-mechanisms");
            if (dm != null && !dm.isBlank()) {
                structuredCount++;
                if (dm.contains("type")) {
                    for (String part : dm.split("[,}]")) {
                        if (part.contains("type")) {
                            int idx = part.indexOf(':');
                            if (idx >= 0) {
                                String t = part.substring(idx + 1).replace("\"", "").strip();
                                if (!t.isEmpty()) typesSeen.add(t);
                            }
                        }
                    }
                }
            }
        }
        var texts = new ArrayList<String>();
        for (Memory m : mems) {
            texts.add(m.text());
        }
        int keywordHits = ScoringHelper.keywordCount(texts, KEYWORDS);

        int count = Math.max(structuredCount, keywordHits);
        double pct = total > 0 ? (double) count / total : 0;

        RichnessGrade grade;
        if (count == 0) {
            grade = RichnessGrade.NONE;
        } else if ((structuredCount >= 5 && typesSeen.size() >= 3) || count >= 8) {
            grade = RichnessGrade.RICH;
        } else if ((structuredCount >= 2 && typesSeen.size() >= 2) || count >= 3) {
            grade = RichnessGrade.ADEQUATE;
        } else {
            grade = RichnessGrade.THIN;
        }
        return new DimensionScore("defense_mechanisms", grade, count, total, pct,
                structuredCount + " structured (" + typesSeen.size() + " types) + " + keywordHits + " keyword hits");
    }
}
