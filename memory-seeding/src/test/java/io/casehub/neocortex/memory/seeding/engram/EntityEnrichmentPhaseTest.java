package io.casehub.neocortex.memory.seeding.engram;

import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.MemoryQuery;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static io.casehub.neocortex.memory.seeding.engram.EngramImporterTest.PRINCIPAL;
import static org.assertj.core.api.Assertions.assertThat;

class EntityEnrichmentPhaseTest {

    private static final String TENANT = "tenant-1";
    private static final ImportConfig CONFIG = new ImportConfig(TENANT, "agent-1", "Darwin", "darwin");

    private static final String ENGRAM_WITH_ENRICHMENTS = """
            {
              "format": "v2", "subject": "darwin", "stats": {},
              "nodes": [
                {"name": "Charles Darwin", "subgraph_type": "person", "properties": {}},
                {"name": "Alfred Wallace", "subgraph_type": "person", "properties": {}},
                {"name": "Scientific Truth", "subgraph_type": "goal", "properties": {}}
              ],
              "edges": [],
              "memories": [],
              "entity_enrichments": {
                "Alfred Wallace": {
                  "drive_baselines": {"curiosity": 0.9, "competence": 0.7, "affiliation": 0.5, "autonomy": 0.8},
                  "caps_patterns": [{"pattern": "threat_cue", "frequency": 3, "confidence": 0.7}],
                  "behavioural_attractors": [
                    {"name": "Intellectual Curiosity", "description": "Driven by discovery", "trigger": "new data", "response": "investigate", "strength": 0.85}
                  ],
                  "cognitive_schemas": [
                    {"text": "Knowledge comes from direct observation", "schema_type": "epistemological", "confidence": 0.8, "related_schemas": ["empiricism"]}
                  ],
                  "entity_identity": {"canonical_name": "Alfred Russel Wallace", "pronouns": "he/him", "aliases": ["Wallace", "A.R. Wallace"], "preferred_forms": ["Wallace"], "role_description": "naturalist"},
                  "goal_coherence": {
                    "summary": "Wallace pursued scientific truth",
                    "conflicts": [{"goals": ["Scientific Truth", "Financial Security"], "nature": "resource allocation"}],
                    "synergies": []
                  },
                  "relationship_stages": [
                    {"other_agent": "Charles Darwin", "transitions": [{"from_stage": "stranger", "to_stage": "colleague", "trigger": "letter exchange", "period": "1856-1858"}]}
                  ],
                  "relationship_bdi": [
                    {"other_agent": "Charles Darwin", "bdi_beliefs": ["Darwin is a rigorous scientist"], "bdi_desires": ["fair attribution"], "bdi_intentions": ["collaborate"]}
                  ],
                  "theory_of_mind": [
                    {"other_agent": "Charles Darwin", "tom_beliefs": ["Darwin respects my work"], "tom_knowledge": ["evolution theory"], "tom_accuracy": 0.75}
                  ],
                  "relationship_cognitive_state": [
                    {"other_agent": "Charles Darwin", "rel_trust": 0.7, "rel_pleasure": 0.5, "rel_dominance": -0.2}
                  ],
                  "motivation_taxonomy": [
                    {"goal_name": "Scientific Truth", "content_domain": "science", "content_subdomain": "natural history", "motivation_origin": "intrinsic", "cross_tier_links": ["knowledge", "discovery"]}
                  ],
                  "synthesis_pass": 1
                }
              },
              "personality_profile": {},
              "trajectories": {}
            }
            """;

    @Test
    void driveBaselines_storedAsNodeProperties() {
        var mindMap = new InMemoryMindMapStore();
        var importer = new EngramImporter(mindMap, new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());
        importer.importEngram(new ByteArrayInputStream(ENGRAM_WITH_ENRICHMENTS.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var wallace = mindMap.search(MindMapQuery.of(TENANT, 10).withText("Alfred Wallace"));
        assertThat(wallace).hasSize(1);
        assertThat(wallace.getFirst().properties()).containsEntry("drive.curiosity", "0.90");
        assertThat(wallace.getFirst().properties()).containsEntry("drive.autonomy", "0.80");
    }

    @Test
    void behaviouralAttractors_createNodes() {
        var mindMap = new InMemoryMindMapStore();
        var importer = new EngramImporter(mindMap, new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());
        importer.importEngram(new ByteArrayInputStream(ENGRAM_WITH_ENRICHMENTS.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var attractors = mindMap.search(MindMapQuery.of(TENANT, 10).withText("Intellectual Curiosity"));
        assertThat(attractors).hasSize(1);
        assertThat(attractors.getFirst().traits()).contains("CapsGenerated");
        assertThat(attractors.getFirst().properties()).containsEntry("attractor.strength", "0.85");
    }

    @Test
    void cognitiveSchemas_createNodes() {
        var mindMap = new InMemoryMindMapStore();
        var importer = new EngramImporter(mindMap, new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());
        importer.importEngram(new ByteArrayInputStream(ENGRAM_WITH_ENRICHMENTS.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var schemas = mindMap.search(MindMapQuery.of(TENANT, 10).withText("Knowledge comes from"));
        assertThat(schemas).hasSize(1);
        assertThat(schemas.getFirst().traits()).contains("Schemalike");
        assertThat(schemas.getFirst().properties()).containsEntry("schema.type", "epistemological");
    }

    @Test
    void entityIdentity_storedAsProperties() {
        var mindMap = new InMemoryMindMapStore();
        var importer = new EngramImporter(mindMap, new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());
        importer.importEngram(new ByteArrayInputStream(ENGRAM_WITH_ENRICHMENTS.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var wallace = mindMap.search(MindMapQuery.of(TENANT, 10).withText("Alfred Wallace"));
        assertThat(wallace).hasSize(1);
        assertThat(wallace.getFirst().properties()).containsEntry("entity.canonical-name", "Alfred Russel Wallace");
        assertThat(wallace.getFirst().properties()).containsEntry("entity.pronouns", "he/him");
        assertThat(wallace.getFirst().properties()).containsEntry("entity.role-description", "naturalist");
    }

    @Test
    void entityIdentity_registersAliasesInStore() {
        var mindMap = new InMemoryMindMapStore();
        var importer = new EngramImporter(mindMap, new InMemoryMemoryStore(PRINCIPAL),
                                          new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());
        importer.importEngram(new ByteArrayInputStream(ENGRAM_WITH_ENRICHMENTS.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var wallace = mindMap.search(MindMapQuery.of(TENANT, 10).withText("Alfred Wallace"));
        assertThat(wallace).hasSize(1);
        var aliases = mindMap.getAliases(wallace.getFirst().id(), TENANT);
        assertThat(aliases).contains("wallace", "a.r. wallace");
    }


    @Test
    void relationshipStages_storedAsMemories() {
        var memory = new InMemoryMemoryStore(PRINCIPAL);
        var importer = new EngramImporter(new InMemoryMindMapStore(), memory,
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());
        importer.importEngram(new ByteArrayInputStream(ENGRAM_WITH_ENRICHMENTS.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var memories = memory.query(MemoryQuery.forSubject(new Subject("person", "darwin"), new MemoryDomain("relationship"), TENANT).withLimit(50));
        var stageMemories = memories.stream()
                .filter(m -> "relationship-stage".equals(m.attributes().get("enrichment-type")))
                .toList();
        assertThat(stageMemories).isNotEmpty();
        assertThat(stageMemories.getFirst().attributes()).containsEntry("stage-from", "stranger");
        assertThat(stageMemories.getFirst().attributes()).containsEntry("stage-to", "colleague");
    }

    @Test
    void relationshipBdi_storedAsReflections() {
        var memory = new InMemoryMemoryStore(PRINCIPAL);
        var importer = new EngramImporter(new InMemoryMindMapStore(), memory,
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());
        importer.importEngram(new ByteArrayInputStream(ENGRAM_WITH_ENRICHMENTS.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var memories = memory.query(MemoryQuery.forSubject(new Subject("person", "darwin"), new MemoryDomain("reflection"), TENANT).withLimit(50));
        var bdiMemories = memories.stream()
                .filter(m -> "relationship-bdi".equals(m.attributes().get("enrichment-type")))
                .toList();
        assertThat(bdiMemories).isNotEmpty();
        assertThat(bdiMemories.getFirst().attributes()).containsKey("bdi-beliefs");
    }

    @Test
    void theoryOfMind_storedAsReflections() {
        var memory = new InMemoryMemoryStore(PRINCIPAL);
        var importer = new EngramImporter(new InMemoryMindMapStore(), memory,
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());
        importer.importEngram(new ByteArrayInputStream(ENGRAM_WITH_ENRICHMENTS.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var memories = memory.query(MemoryQuery.forSubject(new Subject("person", "darwin"), new MemoryDomain("reflection"), TENANT).withLimit(50));
        var tomMemories = memories.stream()
                .filter(m -> "theory-of-mind".equals(m.attributes().get("enrichment-type")))
                .toList();
        assertThat(tomMemories).isNotEmpty();
        assertThat(tomMemories.getFirst().attributes()).containsKey("tom-beliefs");
        assertThat(tomMemories.getFirst().attributes()).containsEntry("tom-accuracy", "0.75");
    }

    @Test
    void relationshipCognitiveState_storedAsMemories() {
        var memory = new InMemoryMemoryStore(PRINCIPAL);
        var importer = new EngramImporter(new InMemoryMindMapStore(), memory,
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());
        importer.importEngram(new ByteArrayInputStream(ENGRAM_WITH_ENRICHMENTS.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var memories = memory.query(MemoryQuery.forSubject(new Subject("person", "darwin"), new MemoryDomain("relationship"), TENANT).withLimit(50));
        var stateMemories = memories.stream()
                .filter(m -> "relationship-cognitive-state".equals(m.attributes().get("enrichment-type")))
                .toList();
        assertThat(stateMemories).isNotEmpty();
        assertThat(stateMemories.getFirst().attributes()).containsEntry("rel-trust", "0.70");
    }

    @Test
    void motivationTaxonomy_storedAsGoalProperties() {
        var mindMap = new InMemoryMindMapStore();
        var importer = new EngramImporter(mindMap, new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());
        importer.importEngram(new ByteArrayInputStream(ENGRAM_WITH_ENRICHMENTS.getBytes(StandardCharsets.UTF_8)), CONFIG);

        var goals = mindMap.search(MindMapQuery.of(TENANT, 10).withText("Scientific Truth"));
        assertThat(goals).hasSize(1);
        assertThat(goals.getFirst().properties()).containsEntry("motivation.content-domain", "science");
        assertThat(goals.getFirst().properties()).containsEntry("motivation.origin", "intrinsic");
    }

    @Test
    void enrichmentsApplied_countedInResult() {
        var importer = new EngramImporter(new InMemoryMindMapStore(), new InMemoryMemoryStore(PRINCIPAL),
                new InMemoryCapsEngine(), new CognitiveDefaultsRegistry());
        var result = importer.importEngram(
                new ByteArrayInputStream(ENGRAM_WITH_ENRICHMENTS.getBytes(StandardCharsets.UTF_8)), CONFIG);

        assertThat(result.enrichments()).isGreaterThan(0);
    }
}
