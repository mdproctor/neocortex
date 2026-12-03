package io.casehub.neocortex.memory.seeding.biography;

import java.util.List;
import java.util.Map;

public record CognitiveSchemaEntry(
    String id,
    String schemaType,
    String text,
    double confidence,
    String origin,
    List<String> relatedSchemas,
    Map<String, String> properties
) {
    public CognitiveSchemaEntry {
        relatedSchemas = relatedSchemas != null ? List.copyOf(relatedSchemas) : List.of();
        properties = properties != null ? Map.copyOf(properties) : Map.of();
    }
}
