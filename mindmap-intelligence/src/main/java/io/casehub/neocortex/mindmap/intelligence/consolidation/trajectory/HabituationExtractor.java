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

final class HabituationExtractor implements TrajectoryExtractor {

    @Override
    public String type() {
        return "habituation";
    }

    @Override
    public List<TrajectoryResult> extract(CaseMemoryStore memory, MindMapStore mindMap,
                                          String tenantId, TrajectorySynthesisConfig config) {
        List<Memory> memories = MemoryScanner.scanAll(memory, tenantId, "experience");
        Map<String, List<HabPoint>> byEntity = new TreeMap<>();

        for (Memory m : memories) {
            String novelty = m.attributes().get("habituation-novelty");
            String score = m.attributes().get("habituation-score");
            if (novelty == null && score == null) continue;

            String entity = m.attributes().getOrDefault("subject", m.subject() != null ? m.subject().id() : "unknown");
            String period = m.attributes().get("period");
            double noveltyVal = MemoryScanner.parseDouble(novelty, 0.5);
            double scoreVal = MemoryScanner.parseDouble(score, 0.0);

            byEntity.computeIfAbsent(entity, k -> new ArrayList<>())
                    .add(new HabPoint(period, noveltyVal, scoreVal));
        }

        var results = new ArrayList<TrajectoryResult>();
        for (var entry : byEntity.entrySet()) {
            var points = entry.getValue();
            points.sort(Comparator.comparingInt(p -> TrajectoryUtils.extractYear(p.period)));
            if (points.size() < config.minPoints()) continue;

            var novelties = points.stream().map(p -> p.novelty).toList();
            var trend = TrajectoryUtils.trend(novelties, config.trendThreshold());

            var attrs = new LinkedHashMap<String, String>();
            attrs.put("trajectory-type", "habituation");
            attrs.put("entity", entry.getKey());
            attrs.put("trend", trend.name().toLowerCase());
            attrs.put("data-points", String.valueOf(points.size()));
            attrs.put("novelty-start", String.format("%.2f", novelties.getFirst()));
            attrs.put("novelty-end", String.format("%.2f", novelties.getLast()));
            attrs.put("habituation-score-start", String.format("%.2f", points.getFirst().score));
            attrs.put("habituation-score-end", String.format("%.2f", points.getLast().score));
            attrs.putAll(config.toAttributes(config.groupingFor(type())));

            results.add(new TrajectoryResult(type(), entry.getKey(), trend, points.size(), attrs));
        }
        return results;
    }

    private record HabPoint(String period, double novelty, double score) {}
}
