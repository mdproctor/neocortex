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

final class DriveExtractor implements TrajectoryExtractor {

    @Override
    public String type() {
        return "drive";
    }

    @Override
    public List<TrajectoryResult> extract(CaseMemoryStore memory, MindMapStore mindMap,
                                          String tenantId, TrajectorySynthesisConfig config) {
        List<Memory> memories = MemoryScanner.scanAll(memory, tenantId, "experience");
        Map<String, List<DrivePoint>> byDrive = new TreeMap<>();

        for (Memory m : memories) {
            String impact = m.attributes().get("drive-impact");
            if (impact == null) continue;
            String period = m.attributes().get("period");
            for (String pair : impact.split(",")) {
                pair = pair.trim();
                int colon = pair.lastIndexOf(':');
                if (colon < 1) continue;
                String driveName = pair.substring(0, colon).trim();
                double value = MemoryScanner.parseDouble(pair.substring(colon + 1).trim(), Double.NaN);
                if (Double.isNaN(value)) continue;
                byDrive.computeIfAbsent(driveName, k -> new ArrayList<>())
                        .add(new DrivePoint(period, value));
            }
        }

        var results = new ArrayList<TrajectoryResult>();
        for (var entry : byDrive.entrySet()) {
            var points = entry.getValue();
            points.sort(Comparator.comparingInt(p -> TrajectoryUtils.extractYear(p.period)));
            if (points.size() < config.minPoints()) continue;

            var values = points.stream().map(p -> p.intensity).toList();
            var trend = TrajectoryUtils.trend(values, config.trendThreshold());

            var attrs = new LinkedHashMap<String, String>();
            attrs.put("trajectory-type", "drive");
            attrs.put("drive-name", entry.getKey());
            attrs.put("trend", trend.name().toLowerCase());
            attrs.put("data-points", String.valueOf(points.size()));
            attrs.put("intensity-start", String.format("%.2f", values.getFirst()));
            attrs.put("intensity-end", String.format("%.2f", values.getLast()));
            attrs.putAll(config.toAttributes(config.groupingFor(type())));

            results.add(new TrajectoryResult(type(), entry.getKey(), trend, points.size(), attrs));
        }
        return results;
    }

    private record DrivePoint(String period, double intensity) {}
}
