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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TheoryOfMindExtractor implements TrajectoryExtractor {

    private static final Pattern TOM_PATTERN = Pattern.compile(
            "(?:understood|misunderstood|predicted|anticipated|empathized|misjudged|recognized|perceived)\\s+(?:that\\s+)?(.+?)(?:\\.|$)",
            Pattern.CASE_INSENSITIVE);

    @Override
    public String type() {
        return "theory-of-mind";
    }

    @Override
    public List<TrajectoryResult> extract(CaseMemoryStore memory, MindMapStore mindMap,
                                          String tenantId, TrajectorySynthesisConfig config) {
        List<Memory> memories = MemoryScanner.scanAll(memory, tenantId, "experience");
        Map<String, List<TomPoint>> byTarget = new TreeMap<>();

        for (Memory m : memories) {
            String tomAttr = m.attributes().get("theory-of-mind");
            String period = m.attributes().get("period");

            if (tomAttr != null) {
                String target = extractTarget(tomAttr);
                double accuracy = tomAttr.toLowerCase().contains("accurate") || tomAttr.toLowerCase().contains("correct") ? 1.0 : 0.0;
                byTarget.computeIfAbsent(target, k -> new ArrayList<>())
                        .add(new TomPoint(period, accuracy));
            } else {
                Matcher matcher = TOM_PATTERN.matcher(m.text());
                if (matcher.find()) {
                    String entity = m.attributes().getOrDefault("subject",
                            m.subject() != null ? m.subject().id() : "unknown");
                    boolean accurate = m.text().toLowerCase().contains("correctly") || m.text().toLowerCase().contains("accurately");
                    byTarget.computeIfAbsent(entity, k -> new ArrayList<>())
                            .add(new TomPoint(period, accurate ? 1.0 : 0.0));
                }
            }
        }

        var results = new ArrayList<TrajectoryResult>();
        for (var entry : byTarget.entrySet()) {
            var points = entry.getValue();
            points.sort(Comparator.comparingInt(p -> TrajectoryUtils.extractYear(p.period)));
            if (points.size() < config.minPoints()) continue;

            var accuracies = points.stream().map(p -> p.accuracy).toList();
            var trend = TrajectoryUtils.trend(accuracies, config.trendThreshold());

            var attrs = new LinkedHashMap<String, String>();
            attrs.put("trajectory-type", "theory-of-mind");
            attrs.put("target-person", entry.getKey());
            attrs.put("trend", trend.name().toLowerCase());
            attrs.put("data-points", String.valueOf(points.size()));
            attrs.put("accuracy-start", String.format("%.2f", accuracies.getFirst()));
            attrs.put("accuracy-end", String.format("%.2f", accuracies.getLast()));
            attrs.putAll(config.toAttributes(config.groupingFor(type())));

            results.add(new TrajectoryResult(type(), entry.getKey(), trend, points.size(), attrs));
        }
        return results;
    }

    private String extractTarget(String tomText) {
        int colon = tomText.indexOf(':');
        if (colon > 0) return tomText.substring(0, colon).trim();
        return tomText.length() > 50 ? tomText.substring(0, 50) : tomText;
    }

    private record TomPoint(String period, double accuracy) {}
}
