package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.neocortex.caps.CapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.mindmap.MindMapStore;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Objects;

public class EngramImporter {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final MindMapStore mindMapStore;
    private final CaseMemoryStore memoryStore;
    private final CapsEngine capsEngine;
    private final CognitiveDefaultsRegistry registry;

    public EngramImporter(MindMapStore mindMapStore, CaseMemoryStore memoryStore,
                          CapsEngine capsEngine, CognitiveDefaultsRegistry registry) {
        this.mindMapStore = Objects.requireNonNull(mindMapStore);
        this.memoryStore = Objects.requireNonNull(memoryStore);
        this.capsEngine = Objects.requireNonNull(capsEngine);
        this.registry = Objects.requireNonNull(registry);
    }

    public ImportResult importEngram(InputStream engram, ImportConfig config) {
        JsonNode root;
        try {
            root = MAPPER.readTree(engram);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to parse engram", e);
        }
        var ctx = new ImportContext();

        SubgraphCreationPhase.execute(mindMapStore, config.tenantId(), ctx);
        NodeImportPhase.execute(root.get("nodes"), mindMapStore, config.tenantId(), ctx);
        EdgeImportPhase.execute(root.get("edges"), mindMapStore, config.tenantId(), ctx);
        VocabularyRegistrationPhase.execute(mindMapStore, ctx.edgeTypes());

        var s = ctx.stats();
        return new ImportResult(s.nodeCount, s.edgeCount, s.memoryCount,
                s.enrichmentsApplied, s.trajectoriesImported,
                s.personalityDerived, config.subjectName());
    }

    MindMapStore mindMapStore() { return mindMapStore; }
    CaseMemoryStore memoryStore() { return memoryStore; }
    CapsEngine capsEngine() { return capsEngine; }
    CognitiveDefaultsRegistry registry() { return registry; }
}
