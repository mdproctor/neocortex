package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.memory.MemoryScanRequest;
import io.casehub.neocortex.mindmap.MindMapQuery;

final class RelationshipsDimension implements ConnectomeDimension {

    @Override
    public DimensionScore score(ScoringContext ctx) {
        var personNodes = ctx.mindMap().search(
                MindMapQuery.of(ctx.tenantId(), Integer.MAX_VALUE).withType("person"));
        int personCount = personNodes.size();

        var relMems = ctx.memory().scan(
                new MemoryScanRequest(ctx.tenantId(), "relationship", null, null, 10000, null));
        int relCount = relMems.size();

        var reflectionMems = ctx.memory().scan(
                new MemoryScanRequest(ctx.tenantId(), "reflection", null, null, 10000, null));
        int bdiCount = 0;
        for (Memory m : reflectionMems) {
            if (m.attributes().containsKey("relationship_bdi") || m.text().contains("believes") || m.text().contains("desires")) {
                bdiCount++;
            }
        }

        RichnessGrade grade;
        if (personCount == 0) {
            grade = RichnessGrade.NONE;
        } else if (personCount >= 5 && relCount >= 10 && bdiCount >= 3) {
            grade = RichnessGrade.RICH;
        } else if (personCount >= 3 && (relCount >= 5 || bdiCount >= 1)) {
            grade = RichnessGrade.ADEQUATE;
        } else {
            grade = RichnessGrade.THIN;
        }
        return new DimensionScore("relationships", grade, personCount, relCount, 0.0,
                personCount + " person nodes, " + relCount + " relationship memories, " + bdiCount + " BDI entries");
    }
}
