package io.casehub.neocortex.memory.seeding.engram;

import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.MindMapVocabulary;
import io.casehub.neocortex.mindmap.VocabularyConflictException;

import java.util.Set;

final class VocabularyRegistrationPhase {

    private VocabularyRegistrationPhase() {}

    static void execute(MindMapStore store, Set<String> edgeTypes) {
        if (edgeTypes.isEmpty()) return;
        var builder = MindMapVocabulary.builder();
        for (String type : edgeTypes) {
            builder.edgeType(type);
        }
        try {
            store.registerVocabulary(builder.build());
        } catch (VocabularyConflictException ignored) {}
    }
}
