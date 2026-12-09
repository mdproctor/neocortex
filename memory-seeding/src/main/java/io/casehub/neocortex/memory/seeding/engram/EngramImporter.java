package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.neocortex.caps.CapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.mindmap.MindMapStore;

import io.casehub.neocortex.memory.Subject;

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

        var subject = resolveSubject(root, config);
        MemoryImportPhase.execute(root.get("memories"), memoryStore, config.tenantId(), ctx, subject);
        CooccurrenceEdgePhase.execute(root.get("memories"), mindMapStore, config.tenantId(), ctx);
        GoalLinkagePhase.execute(root.get("nodes"), mindMapStore, config.tenantId(), ctx, config.subjectName());
        MoodBaselinePhase.execute(root.get("memories"), memoryStore, config.tenantId(), config.agentId());
        EntityEnrichmentPhase.execute(root.get("entity_enrichments"), mindMapStore, memoryStore,
                capsEngine, config.tenantId(), config.agentId(), ctx, subject);
        PersonalityImportPhase.execute(root.get("personality_profile"), mindMapStore,
                registry, config.agentId(), ctx, config.tenantId(), config.subjectName());
        TrajectoryImportPhase.execute(root.get("trajectories"), memoryStore,
                config.tenantId(), ctx, subject);

        VocabularyRegistrationPhase.execute(mindMapStore, ctx.edgeTypes());

        var s = ctx.stats();
        return new ImportResult(s.nodeCount, s.edgeCount, s.memoryCount,
                s.enrichmentsApplied, s.trajectoriesImported,
                s.personalityDerived, config.subjectName());
    }

    private static Subject resolveSubject(JsonNode root, ImportConfig config) {
        String subjectId = root.has("subject") ? root.get("subject").asText() : config.subjectName().toLowerCase();
        return new Subject("person", subjectId);
    }

    MindMapStore mindMapStore() { return mindMapStore; }
    CaseMemoryStore memoryStore() { return memoryStore; }
    CapsEngine capsEngine() { return capsEngine; }
    CognitiveDefaultsRegistry registry() { return registry; }
}
