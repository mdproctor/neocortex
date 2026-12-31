package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

@ConfigMapping(prefix = "casehub.mindmap.schema-discovery")
public interface SchemaDiscoveryCdiConfig {
    @WithDefault("0.8")
    double threshold();

    @WithDefault("5")
    int minSamples();

    @WithDefault("0.95")
    double requiredThreshold();

    default SchemaDiscoveryConfig toRecord() {
        return new SchemaDiscoveryConfig(threshold(), minSamples(), requiredThreshold());
    }
}
