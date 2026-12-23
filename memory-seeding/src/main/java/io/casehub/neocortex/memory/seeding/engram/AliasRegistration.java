package io.casehub.neocortex.memory.seeding.engram;

import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapStore;

final class AliasRegistration {

    private AliasRegistration() {}

    static void registerIfUnambiguous(String nodeId, String alias,
                                      MindMapStore store, String tenantId) {
        if (alias == null || alias.isBlank()) return;
        String trimmed = alias.trim();
        if (trimmed.length() < 2) return;
        MindMapNode existing = store.resolveNode(trimmed, null, tenantId);
        if (existing != null && !existing.id().equals(nodeId)) return;
        store.addAlias(nodeId, trimmed, tenantId);
    }
}
