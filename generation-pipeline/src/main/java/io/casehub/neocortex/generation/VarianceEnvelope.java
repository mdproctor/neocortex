package io.casehub.neocortex.generation;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

public record VarianceEnvelope(
    String subject,
    String promptVersion,
    int sampleSize,
    Map<String, MetricRange> metrics,
    Instant measuredAt
) {

    public static VarianceEnvelope compute(String subject, String promptVersion,
                                            List<GenerationBaseline> baselines) {
        Map<String, MetricRange> metrics = new LinkedHashMap<>();
        addRange(metrics, "preGestation.nodes", baselines, b -> b.preGestation().nodes());
        addRange(metrics, "preGestation.edges", baselines, b -> b.preGestation().edges());
        addRange(metrics, "preGestation.orphanRatio", baselines, b -> b.preGestation().orphanRatio());
        addRange(metrics, "preGestation.entityReferenceCoverage", baselines, b -> b.preGestation().entityReferenceCoverage());
        addRange(metrics, "preGestation.contradictions", baselines, b -> b.preGestation().contradictions());
        addRange(metrics, "postGestation.nodes", baselines, b -> b.postGestation().nodes());
        addRange(metrics, "postGestation.edges", baselines, b -> b.postGestation().edges());
        addRange(metrics, "postGestation.orphanRatio", baselines, b -> b.postGestation().orphanRatio());
        addRange(metrics, "postGestation.entityReferenceCoverage", baselines, b -> b.postGestation().entityReferenceCoverage());
        addRange(metrics, "postGestation.contradictions", baselines, b -> b.postGestation().contradictions());
        return new VarianceEnvelope(subject, promptVersion, baselines.size(), metrics, Instant.now());
    }

    public static boolean isSignificant(MetricRange oldMetric, MetricRange newMetric, int n) {
        double combinedSE = Math.sqrt(
                (oldMetric.stdDev() * oldMetric.stdDev()) / n +
                (newMetric.stdDev() * newMetric.stdDev()) / n);
        return Math.abs(newMetric.mean() - oldMetric.mean()) > 2.0 * combinedSE;
    }

    private static void addRange(Map<String, MetricRange> metrics, String name,
                                  List<GenerationBaseline> baselines,
                                  ToDoubleFunction<GenerationBaseline> extractor) {
        double[] values = baselines.stream().mapToDouble(extractor).toArray();
        double sum = 0;
        double min = Double.MAX_VALUE;
        double max = -Double.MAX_VALUE;
        for (double v : values) {
            sum += v;
            if (v < min) min = v;
            if (v > max) max = v;
        }
        double mean = sum / values.length;
        double variance = 0;
        for (double v : values) {
            variance += (v - mean) * (v - mean);
        }
        double stdDev = values.length > 1 ? Math.sqrt(variance / (values.length - 1)) : 0;
        double cv = mean != 0 ? stdDev / Math.abs(mean) : 0;
        metrics.put(name, new MetricRange(mean, stdDev, min, max, cv));
    }
}
