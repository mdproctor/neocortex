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

final class DefensePatternsExtractor implements TrajectoryExtractor {

    static final List<String> KEYWORDS = List.of(
            "sublimation", "denial", "projection", "rationalization", "repression",
            "displacement", "reaction formation", "intellectualization", "regression",
            "suppression", "compartmentalization", "dissociation", "humor",
            "altruism", "anticipation", "undoing", "isolation", "splitting");

    @Override
    public String type() {
        return "defense-patterns";
    }

    @Override
    public List<TrajectoryResult> extract(CaseMemoryStore memory, MindMapStore mindMap,
                                          String tenantId, TrajectorySynthesisConfig config) {
        List<Memory> memories = MemoryScanner.scanAll(memory, tenantId, "experience");
        Map<String, List<DefensePoint>> byMechanism = new TreeMap<>();

        for (Memory m : memories) {
            String text = m.text().toLowerCase();
            String period = m.attributes().get("period");
            for (String keyword : KEYWORDS) {
                if (text.contains(keyword)) {
                    byMechanism.computeIfAbsent(keyword, k -> new ArrayList<>())
                            .add(new DefensePoint(period, 1.0));
                }
            }
        }

        var results = new ArrayList<TrajectoryResult>();
        for (var entry : byMechanism.entrySet()) {
            var points = entry.getValue();
            points.sort(Comparator.comparingInt(p -> TrajectoryUtils.extractYear(p.period)));
            if (points.size() < config.minPoints()) continue;

            var values = points.stream().map(p -> p.strength).toList();
            var trend = TrajectoryUtils.trend(values, config.trendThreshold());

            var attrs = new LinkedHashMap<String, String>();
            attrs.put("trajectory-type", "defense-patterns");
            attrs.put("mechanism", entry.getKey());
            attrs.put("trend", trend.name().toLowerCase());
            attrs.put("data-points", String.valueOf(points.size()));
            attrs.put("occurrence-count", String.valueOf(points.size()));
            attrs.putAll(config.toAttributes(config.groupingFor(type())));

            results.add(new TrajectoryResult(type(), entry.getKey(), trend, points.size(), attrs));
        }
        return results;
    }

    private record DefensePoint(String period, double strength) {}
}
