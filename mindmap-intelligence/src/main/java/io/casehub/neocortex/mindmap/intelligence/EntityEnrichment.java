package io.casehub.neocortex.mindmap.intelligence;

import java.util.Map;

public record EntityEnrichment(
    String entityName,
    Map<String, String> properties,
    Double pleasure,
    Double arousal,
    Double dominance,
    String cognitiveKind
) {}
