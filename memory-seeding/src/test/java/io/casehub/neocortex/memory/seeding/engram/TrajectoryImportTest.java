package io.casehub.neocortex.memory.seeding.engram;

import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.MemoryQuery;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static io.casehub.neocortex.memory.seeding.engram.EngramImporterTest.PRINCIPAL;
import static org.assertj.core.api.Assertions.assertThat;

class TrajectoryImportTest {

    private static final String TENANT = "tenant-1";
    private static final Subject SUBJECT = new Subject("person", "darwin");
    private static final ImportConfig CONFIG = new ImportConfig(TENANT, "agent-1", "Darwin", "darwin");

    private static final String ENGRAM_WITH_TRAJECTORIES = """
            {
              "format": "v2", "subject": "darwin", "stats": {},
              "nodes": [], "edges": [], "memories": [],
              "entity_enrichments": {}, "personality_profile": {},
              "trajectories": {
                "habituation": [
                  {"stimulus": "public criticism", "response": "withdrawal", "period": "1860-1870", "repetition_count": 12}
                ],
                "defense_patterns": [
                  {"mechanism": "intellectualization", "trigger": "emotional conflict", "context": "family illness"}
                ],
                "belief_evolution": [
                  {"belief": "Species are immutable", "old_evidence": "Genesis", "new_evidence": "Galapagos finches", "period": "1831-1836"}
                ],
                "relationship_trajectories": [
                  {"person": "Alfred Wallace", "stage_from": "unknown", "stage_to": "colleague", "period": "1855-1858"}
                ],
                "theory_of_mind": [
                  {"person": "Richard Owen", "model_update": "Recognized adversarial intent", "accuracy": 0.8}
                ],
                "summary": {
                  "overall_pattern": "Progressive withdrawal from public life",
                  "key_theme": "Anxiety driving avoidance of confrontation"
                }
              }
            }
            """;

    @Test
    void habituation_storedWithAttributes() {
        var memory = new InMemoryMemoryStore(PRINCIPAL);
        var importer = new EngramImporter(new InMemoryMindMapStore(), memory,
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());

        var result = importer.importEngram(
                new ByteArrayInputStream(ENGRAM_WITH_TRAJECTORIES.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var trajectories = memory.query(
                MemoryQuery.forSubject(SUBJECT, new MemoryDomain("trajectory"), TENANT).withLimit(50));
        var habituation = trajectories.stream()
                .filter(m -> "habituation".equals(m.attributes().get("trajectory-type")))
                .toList();
        assertThat(habituation).hasSize(1);
        assertThat(habituation.getFirst().attributes()).containsEntry("stimulus", "public criticism");
        assertThat(habituation.getFirst().attributes()).containsEntry("period", "1860-1870");
    }

    @Test
    void beliefEvolution_storedWithPeriod() {
        var memory = new InMemoryMemoryStore(PRINCIPAL);
        var importer = new EngramImporter(new InMemoryMindMapStore(), memory,
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());

        importer.importEngram(
                new ByteArrayInputStream(ENGRAM_WITH_TRAJECTORIES.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var trajectories = memory.query(
                MemoryQuery.forSubject(SUBJECT, new MemoryDomain("trajectory"), TENANT).withLimit(50));
        var beliefs = trajectories.stream()
                .filter(m -> "belief-evolution".equals(m.attributes().get("trajectory-type")))
                .toList();
        assertThat(beliefs).hasSize(1);
        assertThat(beliefs.getFirst().attributes()).containsEntry("period", "1831-1836");
    }

    @Test
    void trajectorySummary_storedAsReflection() {
        var memory = new InMemoryMemoryStore(PRINCIPAL);
        var importer = new EngramImporter(new InMemoryMindMapStore(), memory,
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());

        importer.importEngram(
                new ByteArrayInputStream(ENGRAM_WITH_TRAJECTORIES.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var reflections = memory.query(
                MemoryQuery.forSubject(SUBJECT, new MemoryDomain("reflection"), TENANT).withLimit(50));
        var summaries = reflections.stream()
                .filter(m -> "summary".equals(m.attributes().get("trajectory-type")))
                .toList();
        assertThat(summaries).hasSize(1);
    }

    @Test
    void emptyTrajectories_producesZero() {
        var importer = new EngramImporter(new InMemoryMindMapStore(), new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());

        var result = importer.importEngram(
                new ByteArrayInputStream("""
                        {"format":"v2","subject":"test","nodes":[],"edges":[],
                         "memories":[],"entity_enrichments":{},"personality_profile":{},
                         "trajectories":{},"stats":{}}
                        """.getBytes(StandardCharsets.UTF_8)),
                new ImportConfig("t", "a", "s", "i"));

        assertThat(result.trajectories()).isZero();
    }

    @Test
    void allSixTypes_imported() {
        var memory = new InMemoryMemoryStore(PRINCIPAL);
        var importer = new EngramImporter(new InMemoryMindMapStore(), memory,
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());

        var result = importer.importEngram(
                new ByteArrayInputStream(ENGRAM_WITH_TRAJECTORIES.getBytes(StandardCharsets.UTF_8)), CONFIG);

        assertThat(result.trajectories()).isEqualTo(6);
    }
}
