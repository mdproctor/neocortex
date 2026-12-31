package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

@ConfigMapping(prefix = "casehub.mindmap.consolidation.contradiction-resolution")
public interface ContradictionResolutionCdiConfig {

    @WithDefault("20")
    int maxPerPass();

    default ContradictionResolutionConfig toRecord() {
        return new ContradictionResolutionConfig(maxPerPass());
    }
}
