package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.mindmap.MindMapQuery;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

final class CulturalContextDimension implements ConnectomeDimension {

    static final List<String> KEYWORDS = List.of(
            "society", "cultural", "tradition", "convention", "norm",
            "expectation", "role", "class", "status", "gender role",
            "colonial", "revolution", "political", "movement", "era",
            "generation", "institution", "custom", "taboo", "forbidden",
            "acceptable", "community", "social pressure");

    @Override
    public DimensionScore score(ScoringContext ctx) {
        var mems = ScoringHelper.experienceMemories(ctx);
        int total = mems.size();

        int structuredCount = 0;
        var stances = new HashSet<String>();
        for (Memory m : mems) {
            String cc = m.attributes().get("cultural-context");
            if (cc != null && !cc.isBlank()) {
                structuredCount++;
                if (cc.contains("subject_stance")) {
                    for (String part : cc.split("[,}]")) {
                        if (part.contains("subject_stance")) {
                            int idx = part.indexOf(':');
                            if (idx >= 0) {
                                String s = part.substring(idx + 1).replace("\"", "").strip();
                                if (!s.isEmpty()) stances.add(s);
                            }
                        }
                    }
                }
            }
        }

        var conceptNodes = ctx.mindMap().search(
                MindMapQuery.of(ctx.tenantId(), Integer.MAX_VALUE).withType("concept"));
        var orgNodes = ctx.mindMap().search(
                MindMapQuery.of(ctx.tenantId(), Integer.MAX_VALUE).withType("organisation"));
        int nodeCount = conceptNodes.size() + orgNodes.size();

        var texts = new ArrayList<String>();
        for (Memory m : mems) texts.add(m.text());
        int keywordHits = ScoringHelper.keywordCount(texts, KEYWORDS);

        int count = Math.max(structuredCount, keywordHits);
        double pct = total > 0 ? (double) count / total : 0;

        RichnessGrade grade;
        if (count == 0 && nodeCount == 0) {
            grade = RichnessGrade.NONE;
        } else if ((structuredCount >= 10 && stances.size() >= 3) || (keywordHits >= 15 && nodeCount >= 5)) {
            grade = RichnessGrade.RICH;
        } else if ((structuredCount >= 4 && stances.size() >= 2) || (keywordHits >= 5 && nodeCount >= 2)) {
            grade = RichnessGrade.ADEQUATE;
        } else {
            grade = RichnessGrade.THIN;
        }
        return new DimensionScore("cultural_context", grade, count, total, pct,
                structuredCount + " structured (" + stances.size() + " stances), "
                        + keywordHits + " keyword hits, " + nodeCount + " concept/org nodes");
    }
}
