package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.mindmap.MindMapQuery;

import java.util.HashSet;

final class GoalSystemDimension implements ConnectomeDimension {

    @Override
    public DimensionScore score(ScoringContext ctx) {
        var goalNodes = ctx.mindMap().search(
                MindMapQuery.of(ctx.tenantId(), Integer.MAX_VALUE).withType("goal"));
        int goalCount = goalNodes.size();

        var mems = ScoringHelper.experienceMemories(ctx);
        int total = mems.size();

        int memsWithGoals = 0;
        for (Memory m : mems) {
            if (m.attributes().containsKey("goal-impacts")) memsWithGoals++;
        }
        double goalCoverage = total > 0 ? (double) memsWithGoals / total : 0;

        var statuses = new HashSet<String>();
        for (var n : goalNodes) {
            String s = n.properties().get("goal_status");
            if (s == null) s = n.properties().get("status");
            if (s != null && !s.isBlank()) statuses.add(s);
        }

        RichnessGrade grade;
        if (goalCount == 0) {
            grade = RichnessGrade.NONE;
        } else if (goalCount >= 15 && goalCoverage >= 0.50 && statuses.size() >= 2) {
            grade = RichnessGrade.RICH;
        } else if (goalCount >= 5 && goalCoverage >= 0.25) {
            grade = RichnessGrade.ADEQUATE;
        } else {
            grade = RichnessGrade.THIN;
        }
        return new DimensionScore("goal_system", grade, goalCount, total, goalCoverage,
                goalCount + " goal nodes, " + memsWithGoals + "/" + total + " memories with goal impacts, "
                        + statuses.size() + " distinct statuses");
    }
}
