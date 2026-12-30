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

final class AffectPadExtractor implements TrajectoryExtractor {

    @Override
    public String type() {
        return "affect-pad";
    }

    @Override
    public List<TrajectoryResult> extract(CaseMemoryStore memory, MindMapStore mindMap,
                                          String tenantId, TrajectorySynthesisConfig config) {
        List<Memory> memories = MemoryScanner.scanAll(memory, tenantId, "experience");
        Map<String, List<PadPoint>> byEntity = groupByEntity(memories);

        var results = new ArrayList<TrajectoryResult>();
        for (var entry : byEntity.entrySet()) {
            var points = entry.getValue();
            points.sort(Comparator.comparingInt(p -> TrajectoryUtils.extractYear(p.period)));

            if (points.size() < config.minPoints()) continue;

            var pleasures = points.stream().map(p -> p.pleasure).toList();
            var arousals = points.stream().map(p -> p.arousal).toList();
            var dominances = points.stream().map(p -> p.dominance).toList();

            var pTrend = TrajectoryUtils.trend(pleasures, config.trendThreshold());
            var aTrend = TrajectoryUtils.trend(arousals, config.trendThreshold());
            var dTrend = TrajectoryUtils.trend(dominances, config.trendThreshold());

            var attrs = new LinkedHashMap<String, String>();
            attrs.put("trajectory-type", "affect-pad");
            attrs.put("entity", entry.getKey());
            attrs.put("pleasure-trend", pTrend.name().toLowerCase());
            attrs.put("arousal-trend", aTrend.name().toLowerCase());
            attrs.put("dominance-trend", dTrend.name().toLowerCase());
            attrs.put("data-points", String.valueOf(points.size()));
            attrs.put("pleasure-start", String.format("%.2f", pleasures.getFirst()));
            attrs.put("pleasure-end", String.format("%.2f", pleasures.getLast()));
            attrs.put("arousal-start", String.format("%.2f", arousals.getFirst()));
            attrs.put("arousal-end", String.format("%.2f", arousals.getLast()));
            attrs.put("dominance-start", String.format("%.2f", dominances.getFirst()));
            attrs.put("dominance-end", String.format("%.2f", dominances.getLast()));
            attrs.putAll(config.toAttributes(config.groupingFor(type())));

            var overallTrend = dominantTrend(pTrend, aTrend, dTrend);
            results.add(new TrajectoryResult(type(), entry.getKey(), overallTrend, points.size(), attrs));
        }
        return results;
    }

    private Map<String, List<PadPoint>> groupByEntity(List<Memory> memories) {
        var grouped = new TreeMap<String, List<PadPoint>>();
        for (Memory m : memories) {
            if (m.pleasure() == null && m.arousal() == null && m.dominance() == null) continue;
            String entity = m.attributes().getOrDefault("subject", m.subject() != null ? m.subject().id() : "unknown");
            String period = m.attributes().get("period");
            grouped.computeIfAbsent(entity, k -> new ArrayList<>())
                    .add(new PadPoint(
                            period,
                            m.pleasure() != null ? m.pleasure() : 0.0,
                            m.arousal() != null ? m.arousal() : 0.0,
                            m.dominance() != null ? m.dominance() : 0.0));
        }
        return grouped;
    }

    private TrendDirection dominantTrend(TrendDirection... trends) {
        int inc = 0, dec = 0;
        for (var t : trends) {
            if (t == TrendDirection.INCREASING) inc++;
            if (t == TrendDirection.DECREASING) dec++;
        }
        if (inc > dec) return TrendDirection.INCREASING;
        if (dec > inc) return TrendDirection.DECREASING;
        return TrendDirection.STABLE;
    }

    private record PadPoint(String period, double pleasure, double arousal, double dominance) {}
}
