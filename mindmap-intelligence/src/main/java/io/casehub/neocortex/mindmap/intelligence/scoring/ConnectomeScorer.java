package io.casehub.neocortex.mindmap.intelligence.scoring;

import io.casehub.neocortex.memory.MemoryScanRequest;
import io.casehub.neocortex.mindmap.MindMapQuery;

import java.util.List;

public final class ConnectomeScorer {

    private static final List<ConnectomeDimension> DIMENSIONS = List.of(
            new AffectDimension(),
            new OccEmotionsDimension(),
            new SecAppraisalDimension(),
            new ActionTendenciesDimension(),
            new DriveImpactDimension(),
            new CapsInputsDimension(),
            new GoalSystemDimension(),
            new RelationshipsDimension(),
            new CognitiveDistortionsDimension(),
            new MoralReasoningDimension(),
            new DefenseMechanismsDimension(),
            new TheoryOfMindDimension(),
            new CulturalContextDimension(),
            new SubThoughtsDimension(),
            new HabituationDimension()
    );

    public ConnectomeReport score(ScoringContext ctx, String subject) {
        var allMems = ctx.memory().scan(
                new MemoryScanRequest(ctx.tenantId(), null, null, null, Integer.MAX_VALUE, null));
        int totalMemories = allMems.size();

        var allNodes = ctx.mindMap().search(MindMapQuery.of(ctx.tenantId(), Integer.MAX_VALUE));
        int totalNodes = allNodes.size();

        int totalEdges = 0;
        for (var node : allNodes) {
            totalEdges += ctx.mindMap().neighbors(node.id(), ctx.tenantId()).size();
        }
        totalEdges /= 2;

        var scores = DIMENSIONS.stream().map(d -> d.score(ctx)).toList();

        int rich = 0, adequate = 0, thin = 0, none = 0;
        for (var s : scores) {
            switch (s.grade()) {
                case RICH -> rich++;
                case ADEQUATE -> adequate++;
                case THIN -> thin++;
                case NONE -> none++;
            }
        }

        return new ConnectomeReport(subject, totalMemories, totalNodes, totalEdges,
                scores, new ReportSummary(rich, adequate, thin, none, scores.size()));
    }
}
