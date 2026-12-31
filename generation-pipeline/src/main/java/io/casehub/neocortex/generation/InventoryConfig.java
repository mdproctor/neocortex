package io.casehub.neocortex.generation;

import java.util.LinkedHashMap;
import java.util.Map;

public record InventoryConfig(boolean enabled, Map<String, Double> confidenceMappings) implements PipelineConfigNode {

    public static InventoryConfig defaults() {
        return new InventoryConfig(true, Map.of("stated", 1.0, "inferred", 0.7, "speculated", 0.4, "unknown", 0.5));
    }

    @Override
    public Map<String, Object> toMap() {
        var map = new LinkedHashMap<String, Object>();
        map.put("enabled", enabled);
        map.put("confidenceMapping", new LinkedHashMap<>(confidenceMappings));
        return map;
    }
}
