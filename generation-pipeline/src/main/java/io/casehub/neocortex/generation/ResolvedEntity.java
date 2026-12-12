package io.casehub.neocortex.generation;

public record ResolvedEntity(
    String entityId,
    String entityName,
    String surfaceForm,
    int startOffset,
    int endOffset
) {}
