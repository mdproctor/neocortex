package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

@ConfigMapping(prefix = "casehub.mindmap.consolidation.contradiction-resolution")
public interface ContradictionResolutionConfig {

    @WithDefault("20")
    int maxPerPass();
}
