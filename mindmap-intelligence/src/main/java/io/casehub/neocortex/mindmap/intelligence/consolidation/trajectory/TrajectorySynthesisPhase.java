package io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory;

import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.MemoryInput;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.intelligence.consolidation.ConsolidationPhase;
import io.casehub.neocortex.mindmap.intelligence.consolidation.PhaseOutcome;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

public class TrajectorySynthesisPhase implements ConsolidationPhase {

    static final MemoryDomain TRAJECTORY_DOMAIN = new MemoryDomain("trajectory");

    private static final List<TrajectoryExtractor> EXTRACTORS = List.of(
            new HabituationExtractor(),
            new DefensePatternsExtractor(),
            new BeliefEvolutionExtractor(),
            new RelationshipExtractor(),
            new TheoryOfMindExtractor(),
            new AffectPadExtractor(),
            new DriveExtractor(),
            new GoalProgressExtractor());

    private final CaseMemoryStore memory;
    private final MindMapStore mindMap;
    private final TrajectorySynthesisConfig config;
    private final Subject subject;
    private int lastStoredCount;

    public TrajectorySynthesisPhase(CaseMemoryStore memory, MindMapStore mindMap,
                                    TrajectorySynthesisConfig config, Subject subject) {
        this.memory = memory;
        this.mindMap = mindMap;
        this.config = config;
        this.subject = subject;
    }

    @Override
    public String name() {
        return "trajectory-synthesis";
    }

    @Override
    public void beginTick() {
        lastStoredCount = 0;
    }

    @Override
    public PhaseOutcome runWithOutcome(String tenantId, List<String> subgraphPriority) {
        run(tenantId, subgraphPriority);
        return new PhaseOutcome(lastStoredCount, 0, 0, 0, 0);
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        lastStoredCount = 0;
        var allResults = new ArrayList<TrajectoryResult>();

        for (TrajectoryExtractor extractor : EXTRACTORS) {
            if (!config.isEnabled(extractor.type())) continue;
            List<TrajectoryResult> results = extractor.extract(memory, mindMap, tenantId, config);
            allResults.addAll(results);
        }

        var inputs = new ArrayList<MemoryInput>();
        for (TrajectoryResult result : allResults) {
            var attrs = new LinkedHashMap<>(result.attributes());
            attrs.put("trend", result.trend().name().toLowerCase());
            attrs.put("data-points", String.valueOf(result.dataPoints()));

            String text = formatText(result);
            inputs.add(MemoryInput.of(subject, TRAJECTORY_DOMAIN, tenantId, text)
                    .withAttributes(attrs));
        }

        if (!inputs.isEmpty()) {
            var storeResult = memory.storeAll(inputs);
            lastStoredCount = storeResult.stored().size();
        }
    }

    private String formatText(TrajectoryResult result) {
        return switch (result.type()) {
            case "affect-pad" -> "PAD trajectory for " + result.groupKey() + ": " + result.trend().name().toLowerCase();
            case "habituation" -> "Habituation trajectory for " + result.groupKey() + ": " + result.trend().name().toLowerCase();
            case "drive" -> "Drive trajectory for " + result.groupKey() + ": " + result.trend().name().toLowerCase();
            case "goal-progress" -> "Goal progress for " + result.groupKey() + ": " + result.trend().name().toLowerCase();
            case "defense-patterns" -> "Defense pattern: " + result.groupKey() + " (" + result.dataPoints() + " occurrences)";
            case "belief-evolution" -> "Belief evolution: " + result.groupKey();
            case "relationship-trajectories" -> "Relationship trajectory with " + result.groupKey() + ": " + result.trend().name().toLowerCase();
            case "theory-of-mind" -> "Theory of mind for " + result.groupKey() + ": " + result.trend().name().toLowerCase();
            default -> result.type() + " trajectory for " + result.groupKey();
        };
    }

    public int lastStoredCount() {
        return lastStoredCount;
    }
}
