package io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory;

import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.mindmap.MindMapStore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class GoalProgressExtractor implements TrajectoryExtractor {

    @Override
    public String type() {
        return "goal-progress";
    }

    @Override
    public List<TrajectoryResult> extract(CaseMemoryStore memory, MindMapStore mindMap,
                                          String tenantId, TrajectorySynthesisConfig config) {
        List<Memory> memories = MemoryScanner.scanAll(memory, tenantId, "experience");
        Map<String, List<GoalPoint>> byGoal = new TreeMap<>();

        for (Memory m : memories) {
            String goalImpacts = m.attributes().get("goal-impacts");
            if (goalImpacts == null) continue;
            String period = m.attributes().get("period");

            for (String pair : goalImpacts.split(",")) {
                pair = pair.trim();
                int colon = pair.lastIndexOf(':');
                if (colon < 1) continue;
                String goalName = pair.substring(0, colon).trim();
                double progress = MemoryScanner.parseDouble(pair.substring(colon + 1).trim(), Double.NaN);
                if (Double.isNaN(progress)) continue;
                byGoal.computeIfAbsent(goalName, k -> new ArrayList<>())
                        .add(new GoalPoint(period, progress));
            }
        }

        var results = new ArrayList<TrajectoryResult>();
        for (var entry : byGoal.entrySet()) {
            var points = entry.getValue();
            points.sort(Comparator.comparingInt(p -> TrajectoryUtils.extractYear(p.period)));
            if (points.size() < config.minPoints()) continue;

            var progresses = points.stream().map(p -> p.progress).toList();
            var trend = TrajectoryUtils.trend(progresses, config.trendThreshold());

            var attrs = new LinkedHashMap<String, String>();
            attrs.put("trajectory-type", "goal-progress");
            attrs.put("goal-name", entry.getKey());
            attrs.put("trend", trend.name().toLowerCase());
            attrs.put("data-points", String.valueOf(points.size()));
            attrs.put("progress-start", String.format("%.2f", progresses.getFirst()));
            attrs.put("progress-end", String.format("%.2f", progresses.getLast()));
            attrs.putAll(config.toAttributes(config.groupingFor(type())));

            results.add(new TrajectoryResult(type(), entry.getKey(), trend, points.size(), attrs));
        }
        return results;
    }

    private record GoalPoint(String period, double progress) {}
}
