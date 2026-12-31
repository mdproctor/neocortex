package io.casehub.neocortex.generation;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public record PipelineConfig(
    InventoryConfig inventory,
    AuthoringConfig authoring,
    ExtractionConfig extraction,
    GestationConfig gestation,
    AssemblyConfig assembly
) implements PipelineConfigNode {

    public static PipelineConfig defaults() {
        return new PipelineConfig(
            InventoryConfig.defaults(),
            AuthoringConfig.defaults(),
            ExtractionConfig.defaults(),
            GestationConfig.defaults(),
            AssemblyConfig.defaults());
    }

    @Override
    public Map<String, Object> toMap() {
        var map = new LinkedHashMap<String, Object>();
        map.put("inventory", inventory.toMap());
        map.put("authoring", authoring.toMap());
        map.put("extraction", extraction.toMap());
        map.put("gestation", gestation.toMap());
        map.put("assembly", assembly.toMap());
        return Collections.unmodifiableMap(map);
    }
}
