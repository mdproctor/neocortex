package io.casehub.neocortex.mindmap;

public record ResolvedEntity(
    String entityId,
    String entityName,
    String surfaceForm,
    int startOffset,
    int endOffset
) {}
