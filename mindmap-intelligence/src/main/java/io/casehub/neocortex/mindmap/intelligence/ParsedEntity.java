package io.casehub.neocortex.mindmap.intelligence;

import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import org.jspecify.annotations.Nullable;

import java.util.Map;

public record ParsedEntity(
    String name,
    String type,
    Map<String, String> properties,
    ConfidenceOrigin origin,
    @Nullable Double pleasure,
    @Nullable Double arousal,
    @Nullable Double dominance
) {}
