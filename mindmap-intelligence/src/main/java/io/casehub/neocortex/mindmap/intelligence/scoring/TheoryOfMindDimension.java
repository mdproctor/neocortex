package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.memory.MemoryScanRequest;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

final class TheoryOfMindDimension implements ConnectomeDimension {

    static final List<String> KEYWORDS = List.of(
            "believed that he", "believed that she", "believed they",
            "thought he was", "thought she was", "thought they were",
            "assumed his", "assumed her", "assumed their",
            "suspected that", "read as", "misread", "perceived his",
            "perceived her", "perceived their", "interpreted his",
            "interpreted her", "attributed to", "saw him as", "saw her as",
            "understood that", "misjudged", "intuited");

    @Override
    public DimensionScore score(ScoringContext ctx) {
        var mems = ScoringHelper.experienceMemories(ctx);
        int total = mems.size();

        int structuredCount = 0;
        var targets = new HashSet<String>();
        for (Memory m : mems) {
            String tom = m.attributes().get("theory-of-mind");
            if (tom != null && !tom.isBlank()) {
                structuredCount++;
                if (tom.contains("target")) {
                    for (String part : tom.split("[,}]")) {
                        if (part.contains("target")) {
                            int idx = part.indexOf(':');
                            if (idx >= 0) {
                                String t = part.substring(idx + 1).replace("\"", "").strip();
                                if (!t.isEmpty()) targets.add(t);
                            }
                        }
                    }
                }
            }
        }

        var reflectionMems = ctx.memory().scan(
                new MemoryScanRequest(ctx.tenantId(), "reflection", null, null, 10000, null));
        int bdiEntries = 0;
        int tomEntities = 0;
        for (Memory m : reflectionMems) {
            if (m.attributes().containsKey("relationship_bdi")) bdiEntries++;
            if (m.attributes().containsKey("theory-of-mind")) tomEntities++;
        }

        var texts = new ArrayList<String>();
        for (Memory m : mems) texts.add(m.text());
        int keywordHits = ScoringHelper.keywordCount(texts, KEYWORDS);

        RichnessGrade grade;
        if (structuredCount == 0 && tomEntities == 0 && bdiEntries == 0 && keywordHits == 0) {
            grade = RichnessGrade.NONE;
        } else if ((structuredCount >= 8 && targets.size() >= 3) || (tomEntities >= 5 && bdiEntries >= 5)) {
            grade = RichnessGrade.RICH;
        } else if (structuredCount >= 3 || tomEntities >= 2 || bdiEntries >= 3 || keywordHits >= 5) {
            grade = RichnessGrade.ADEQUATE;
        } else {
            grade = RichnessGrade.THIN;
        }
        return new DimensionScore("theory_of_mind", grade,
                Math.max(structuredCount, tomEntities), total, 0.0,
                structuredCount + " structured (" + targets.size() + " targets), "
                        + tomEntities + " entity enrichments, " + bdiEntries + " BDI entries, "
                        + keywordHits + " keyword hits");
    }
}
