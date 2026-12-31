package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

@ConfigMapping(prefix = "casehub.mindmap.consolidation.edge-inference")
public interface EdgeInferenceCdiConfig {
    /**
     * Whether the edge-inference phase exists at all. Read at build time by {@code @IfBuildProperty} on
     * {@link EdgeInferencePhase}; declared here because the key sits under this mapping's prefix, and an
     * undeclared key there fails configuration validation, so the switch could not be turned on.
     */
    @WithDefault("false")
    boolean enabled();

    @WithDefault("1")
    int degreeThreshold();

    @WithDefault("30")
    int maxCandidates();

    @WithDefault("false")
    boolean embeddingCandidatesEnabled();

    @WithDefault("0.7")
    double embeddingSimilarityThreshold();

    default EdgeInferenceConfig toRecord() {
        return new EdgeInferenceConfig(
            enabled(), degreeThreshold(), maxCandidates(),
            embeddingCandidatesEnabled(), embeddingSimilarityThreshold());
    }
}
