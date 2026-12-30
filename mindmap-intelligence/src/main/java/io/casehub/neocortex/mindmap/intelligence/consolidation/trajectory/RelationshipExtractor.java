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

final class RelationshipExtractor implements TrajectoryExtractor {

    @Override
    public String type() {
        return "relationship-trajectories";
    }

    @Override
    public List<TrajectoryResult> extract(CaseMemoryStore memory, MindMapStore mindMap,
                                          String tenantId, TrajectorySynthesisConfig config) {
        List<Memory> memories = MemoryScanner.scanAll(memory, tenantId, "experience");
        Map<String, List<RelPoint>> byPerson = new TreeMap<>();

        for (Memory m : memories) {
            String qualitySignal = m.attributes().get("quality-signal");
            String trustTrajectory = m.attributes().get("trust-trajectory");
            if (qualitySignal == null && trustTrajectory == null) continue;

            String entity = m.attributes().getOrDefault("subject",
                    m.subject() != null ? m.subject().id() : "unknown");
            String period = m.attributes().get("period");
            double quality = MemoryScanner.parseDouble(qualitySignal, 0.0);
            double trust = MemoryScanner.parseDouble(trustTrajectory, 0.0);

            byPerson.computeIfAbsent(entity, k -> new ArrayList<>())
                    .add(new RelPoint(period, quality, trust));
        }

        var results = new ArrayList<TrajectoryResult>();
        for (var entry : byPerson.entrySet()) {
            var points = entry.getValue();
            points.sort(Comparator.comparingInt(p -> TrajectoryUtils.extractYear(p.period)));
            if (points.size() < config.minPoints()) continue;

            var qualities = points.stream().map(p -> p.quality).toList();
            var trusts = points.stream().map(p -> p.trust).toList();
            var qualityTrend = TrajectoryUtils.trend(qualities, config.trendThreshold());
            var trustTrend = TrajectoryUtils.trend(trusts, config.trendThreshold());

            var attrs = new LinkedHashMap<String, String>();
            attrs.put("trajectory-type", "relationship-trajectories");
            attrs.put("other-agent", entry.getKey());
            attrs.put("quality-trend", qualityTrend.name().toLowerCase());
            attrs.put("trust-trend", trustTrend.name().toLowerCase());
            attrs.put("data-points", String.valueOf(points.size()));
            attrs.put("interaction-count", String.valueOf(points.size()));
            attrs.putAll(config.toAttributes(config.groupingFor(type())));

            var overallTrend = qualityTrend == TrendDirection.INCREASING || trustTrend == TrendDirection.INCREASING
                    ? TrendDirection.INCREASING
                    : qualityTrend == TrendDirection.DECREASING || trustTrend == TrendDirection.DECREASING
                    ? TrendDirection.DECREASING : TrendDirection.STABLE;
            results.add(new TrajectoryResult(type(), entry.getKey(), overallTrend, points.size(), attrs));
        }
        return results;
    }

    private record RelPoint(String period, double quality, double trust) {}
}
