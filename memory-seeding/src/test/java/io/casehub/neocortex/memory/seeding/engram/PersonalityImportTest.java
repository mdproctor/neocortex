package io.casehub.neocortex.memory.seeding.engram;

import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static io.casehub.neocortex.memory.seeding.engram.EngramImporterTest.PRINCIPAL;
import static org.assertj.core.api.Assertions.assertThat;

class PersonalityImportTest {

    private static final String TENANT = "tenant-1";
    private static final ImportConfig CONFIG = new ImportConfig(TENANT, "agent-1", "Charles Darwin", "darwin");

    private static final String ENGRAM_WITH_PERSONALITY = """
            {
              "format": "v2", "subject": "darwin", "stats": {},
              "nodes": [
                {"name": "Charles Darwin", "subgraph_type": "person", "properties": {}}
              ],
              "edges": [], "memories": [], "entity_enrichments": {},
              "personality_profile": {
                "disposition": {
                  "socialOrient": 0.3,
                  "ruleFollowing": 0.7,
                  "riskAppetite": 0.4,
                  "autonomy": 0.8,
                  "conflictMode": 0.2
                },
                "frameworks": {
                  "ampd": {
                    "anxiousness": 65,
                    "withdrawal": 55,
                    "rigid_perfectionism": 70,
                    "risk_taking": 25,
                    "impulsivity": 20,
                    "hostility": 15
                  },
                  "mbti": {"type": "INTJ", "confidence": 0.8},
                  "enneagram": {"type": "5w6", "confidence": 0.7},
                  "ocean": {
                    "openness": 0.95,
                    "conscientiousness": 0.85,
                    "extraversion": 0.3,
                    "agreeableness": 0.6,
                    "neuroticism": 0.65
                  },
                  "attachment": {"style": "secure-anxious"}
                },
                "archetypes": ["Scholar", "Explorer"],
                "situational_profiles": []
              },
              "trajectories": {}
            }
            """;

    @Test
    void disposition_derivesToCognitiveDefaults() {
        var registry = new CognitiveDefaultsRegistry();
        var importer = new EngramImporter(new InMemoryMindMapStore(), new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), registry);

        var result = importer.importEngram(
                new ByteArrayInputStream(ENGRAM_WITH_PERSONALITY.getBytes(StandardCharsets.UTF_8)), CONFIG);

        assertThat(result.personalityDerived()).isTrue();
        var defaults = registry.forAgent("agent-1");
        assertThat(defaults).isPresent();
    }

    @Test
    void ampdFacets_bridgedToPersonalityFacets() {
        var registry = new CognitiveDefaultsRegistry();
        var importer = new EngramImporter(new InMemoryMindMapStore(), new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), registry);

        importer.importEngram(
                new ByteArrayInputStream(ENGRAM_WITH_PERSONALITY.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var defaults = registry.forAgent("agent-1").orElseThrow();
        assertThat(defaults.descriptor().personalityFacets()).isNotEmpty();
        var anxiousness = defaults.descriptor().personalityFacets().stream()
                .filter(f -> f.facet().equals("Anxiousness")).findFirst();
        assertThat(anxiousness).isPresent();
        assertThat(anxiousness.get().score()).isEqualTo(0.65);
    }

    @Test
    void frameworksStoredAsNodeProperties() {
        var mindMap = new InMemoryMindMapStore();
        var importer = new EngramImporter(mindMap, new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());

        importer.importEngram(
                new ByteArrayInputStream(ENGRAM_WITH_PERSONALITY.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var darwin = mindMap.search(MindMapQuery.of(TENANT, 10).withText("Charles Darwin"));
        assertThat(darwin).hasSize(1);
        assertThat(darwin.getFirst().properties()).containsEntry("personality.mbti", "INTJ");
        assertThat(darwin.getFirst().properties()).containsEntry("personality.enneagram", "5w6");
        assertThat(darwin.getFirst().properties()).containsEntry("personality.attachment", "secure-anxious");
        assertThat(darwin.getFirst().properties()).containsKey("personality.ocean.openness");
    }

    @Test
    void missingPersonalityProfile_skipped() {
        var registry = new CognitiveDefaultsRegistry();
        var importer = new EngramImporter(new InMemoryMindMapStore(), new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), registry);

        var result = importer.importEngram(
                new ByteArrayInputStream("""
                        {"format":"v2","subject":"test","nodes":[],"edges":[],
                         "memories":[],"entity_enrichments":{},"personality_profile":{},
                         "trajectories":{},"stats":{}}
                        """.getBytes(StandardCharsets.UTF_8)),
                new ImportConfig("t", "a", "s", "i"));

        assertThat(result.personalityDerived()).isFalse();
    }
}
