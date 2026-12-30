package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.memory.MemoryScanRequest;

import java.util.ArrayList;
import java.util.List;

final class ScoringHelper {

    private ScoringHelper() {}

    static List<Memory> experienceMemories(ScoringContext ctx) {
        var all = new ArrayList<Memory>();
        String cursor = null;
        int pageSize = 500;
        while (true) {
            var request = new MemoryScanRequest(ctx.tenantId(), "experience",
                    null, null, pageSize, cursor);
            var page = ctx.memory().scan(request);
            if (page.isEmpty()) break;
            all.addAll(page);
            cursor = page.getLast().memoryId();
            if (page.size() < pageSize) break;
        }
        return all;
    }

    static RichnessGrade gradeOrNone(int evidenceCount, double pct,
                                      double richThresh, double adequateThresh) {
        if (evidenceCount == 0) return RichnessGrade.NONE;
        if (pct >= richThresh) return RichnessGrade.RICH;
        if (pct >= adequateThresh) return RichnessGrade.ADEQUATE;
        return RichnessGrade.THIN;
    }

    static int keywordCount(List<String> texts, List<String> keywords) {
        int count = 0;
        for (String text : texts) {
            String lower = text.toLowerCase();
            for (String kw : keywords) {
                if (lower.contains(kw)) {
                    count++;
                    break;
                }
            }
        }
        return count;
    }
}
