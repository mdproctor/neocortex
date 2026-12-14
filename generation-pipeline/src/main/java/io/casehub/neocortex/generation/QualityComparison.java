package io.casehub.neocortex.generation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

public record QualityComparison(
    List<GenerationBaseline> baselines,
    Map<String, Double> averageMetrics,
    Map<String, String> outlierNotes
) {

    public static QualityComparison compare(List<GenerationBaseline> baselines) {
        Map<String, Double> averages = new LinkedHashMap<>();
        averages.put("preGestation.nodes", avg(baselines, b -> b.preGestation().nodes()));
        averages.put("preGestation.edges", avg(baselines, b -> b.preGestation().edges()));
        averages.put("preGestation.orphanRatio", avg(baselines, b -> b.preGestation().orphanRatio()));
        averages.put("preGestation.entityReferenceCoverage", avg(baselines, b -> b.preGestation().entityReferenceCoverage()));
        averages.put("postGestation.nodes", avg(baselines, b -> b.postGestation().nodes()));
        averages.put("postGestation.edges", avg(baselines, b -> b.postGestation().edges()));
        averages.put("postGestation.orphanRatio", avg(baselines, b -> b.postGestation().orphanRatio()));

        Map<String, String> outliers = new LinkedHashMap<>();
        double avgOrphan = averages.get("preGestation.orphanRatio");
        for (var b : baselines) {
            double ratio = b.preGestation().orphanRatio();
            if (Math.abs(ratio - avgOrphan) >= 0.15) {
                outliers.put(b.subject(), "orphanRatio %.2f vs avg %.2f".formatted(ratio, avgOrphan));
            }
        }

        return new QualityComparison(baselines, averages, outliers);
    }

    private static double avg(List<GenerationBaseline> baselines,
                               ToDoubleFunction<GenerationBaseline> fn) {
        return baselines.stream().mapToDouble(fn).average().orElse(0);
    }
}
