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

final class BeliefEvolutionExtractor implements TrajectoryExtractor {

    @Override
    public String type() {
        return "belief-evolution";
    }

    @Override
    public List<TrajectoryResult> extract(CaseMemoryStore memory, MindMapStore mindMap,
                                          String tenantId, TrajectorySynthesisConfig config) {
        List<Memory> memories = MemoryScanner.scanAll(memory, tenantId, "experience");
        Map<String, List<BeliefPoint>> byBelief = new TreeMap<>();

        for (Memory m : memories) {
            String beliefText = m.attributes().get("belief-text");
            if (beliefText != null) {
                double confidence = MemoryScanner.parseDouble(m.attributes().get("belief-confidence"), 0.5);
                String direction = m.attributes().getOrDefault("belief-direction", "stable");
                String period = m.attributes().get("period");
                byBelief.computeIfAbsent(beliefText, k -> new ArrayList<>())
                        .add(new BeliefPoint(period, confidence, direction));
            }
        }

        var results = new ArrayList<TrajectoryResult>();
        for (var entry : byBelief.entrySet()) {
            var points = entry.getValue();
            points.sort(Comparator.comparingInt(p -> TrajectoryUtils.extractYear(p.period)));
            if (points.size() < config.minPoints()) continue;

            var confidences = points.stream().map(p -> p.confidence).toList();
            var trend = TrajectoryUtils.trend(confidences, config.trendThreshold());

            String evolutionType = classifyEvolution(points);

            var attrs = new LinkedHashMap<String, String>();
            attrs.put("trajectory-type", "belief-evolution");
            attrs.put("belief", entry.getKey());
            attrs.put("trend", trend.name().toLowerCase());
            attrs.put("evolution-type", evolutionType);
            attrs.put("data-points", String.valueOf(points.size()));
            attrs.put("confidence-start", String.format("%.2f", confidences.getFirst()));
            attrs.put("confidence-end", String.format("%.2f", confidences.getLast()));
            attrs.putAll(config.toAttributes(config.groupingFor(type())));

            results.add(new TrajectoryResult(type(), entry.getKey(), trend, points.size(), attrs));
        }
        return results;
    }

    private String classifyEvolution(List<BeliefPoint> points) {
        long revised = points.stream().filter(p -> "revised".equals(p.direction)).count();
        long reinforced = points.stream().filter(p -> "reinforced".equals(p.direction)).count();
        if (revised > reinforced) return "revised";
        if (reinforced > revised) return "reinforced";
        return "stable";
    }

    private record BeliefPoint(String period, double confidence, String direction) {}
}
