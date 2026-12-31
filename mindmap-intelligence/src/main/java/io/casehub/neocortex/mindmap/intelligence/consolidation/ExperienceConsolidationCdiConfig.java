package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

@ConfigMapping(prefix = "casehub.mindmap.consolidation.graduation")
public interface ExperienceConsolidationCdiConfig {
    @WithDefault("0.5")
    double threshold();

    @WithDefault("20")
    int maxPerPass();

    @WithDefault("2")
    int minCorroboration();

    /**
     * Name graduated nodes with the optional {@code ConsolidationSummariser} (an LLM call per
     * graduated memory). Off by default; names are then a deterministic shortening.
     */
    @WithDefault("false")
    boolean llmNaming();

    // Provenance: engineering choice — structural evidence weights for graduation scoring (F12).
    @WithDefault("0.5") double evidenceEdgeWeight();
    @WithDefault("0.5") double evidenceMentionWeight();
    @WithDefault("5")   int evidenceEdgeSaturation();
    @WithDefault("10")  int evidenceMentionSaturation();

    TextSimilarity textSimilarity();

    interface TextSimilarity {
        @WithDefault("false")
        boolean enabled();

        @WithDefault("0.8")
        double embeddingThreshold();

        @WithDefault("0.5")
        double keywordThreshold();
    }

    default ExperienceConsolidationConfig toRecord() {
        return new ExperienceConsolidationConfig(
            threshold(), maxPerPass(), minCorroboration(), llmNaming(),
            evidenceEdgeWeight(), evidenceMentionWeight(),
            evidenceEdgeSaturation(), evidenceMentionSaturation(),
            new ExperienceConsolidationConfig.TextSimilarityConfig(
                textSimilarity().enabled(), textSimilarity().embeddingThreshold(),
                textSimilarity().keywordThreshold()));
    }
}
