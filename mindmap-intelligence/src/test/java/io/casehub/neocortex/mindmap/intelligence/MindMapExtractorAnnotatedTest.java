package io.casehub.neocortex.mindmap.intelligence;

import io.casehub.neocortex.mindmap.AnnotatedPassage;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.ResolvedEntity;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MindMapExtractorAnnotatedTest {

    private static final String TENANT = "test-tenant";
    private InMemoryMindMapStore store;

    @BeforeEach
    void setUp() {
        store = new InMemoryMindMapStore();
    }

    @Test
    void parseStructureReturnsEntitiesAndRelationships() {
        String mockResponse = """
            {"entities": [
                {"name": "Darwin", "type": "PERSON", "confidence": "STATED"},
                {"name": "Henslow", "type": "PERSON", "confidence": "STATED"}
            ],
            "relationships": [
                {"source": "Darwin", "target": "Henslow", "type": "student-of", "confidence": "STATED"}
            ],
            "mentions": [
                {"entity": "Darwin", "surface": "Charles Darwin", "index": 0}
            ]}
            """;
        var extractor = createExtractor(mockResponse);

        var annotated = new AnnotatedPassage(
                "Charles Darwin studied under Henslow at Cambridge.",
                List.of(), List.of(), List.of(), null, null, null);
        var result = extractor.parseStructure(annotated, TENANT);

        assertThat(result).isNotNull();
        assertThat(result.entities()).hasSize(2);
        assertThat(result.entities()).extracting(ParsedEntity::name)
                .containsExactlyInAnyOrder("Darwin", "Henslow");
        assertThat(result.relationships()).hasSize(1);
        assertThat(result.relationships().get(0).type()).isEqualTo("student-of");
        assertThat(result.contradictions()).isEmpty();
    }

    @Test
    void parseStructureReturnsNullForBlankInput() {
        var extractor = createExtractor("{}");
        var annotated = new AnnotatedPassage("", List.of(), List.of(), List.of(), null, null, null);
        assertThat(extractor.parseStructure(annotated, TENANT)).isNull();
    }

    @Test
    void parseStructureUsesAnnotatedContext() {
        var sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        String darwinId = store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);

        String mockResponse = """
            {"entities": [{"name": "Henslow", "type": "PERSON", "confidence": "STATED"}],
             "relationships": [{"source": "Charles Darwin", "target": "Henslow", "type": "mentor", "confidence": "INFERRED"}],
             "mentions": []}
            """;
        var provider = new MindMapExtractorTest.TestAgentProvider(mockResponse);
        var extractor = new MindMapExtractor(store, MindMapExtractorTest.stubInstance(provider));

        var annotated = new AnnotatedPassage(
                "Darwin was mentored by Henslow.",
                List.of(new ResolvedEntity(darwinId, "Charles Darwin", "Darwin", 0, 6)),
                List.of(), List.of(), null, null, null);
        var result = extractor.parseStructure(annotated, TENANT);

        assertThat(result).isNotNull();
        assertThat(provider.lastUserPrompt).contains("KNOWN ENTITIES");
        assertThat(provider.lastUserPrompt).contains("Charles Darwin");
    }


    @Test
    void parseSynthesisReturnsInferredRelationships() {
        String mockResponse = """
                              {"entities": [],
                               "relationships": [{"source": "Darwin", "target": "Henslow", "type": "mentor", "confidence": "INFERRED"}],
                               "mentions": []}
                              """;
        var extractor = createExtractor(mockResponse);

        var entitiesByType = java.util.Map.of(
                "person", java.util.List.of("Darwin", "Henslow", "Hooker"),
                "concept", java.util.List.of("Natural Selection"));
        var result = extractor.parseSynthesis(entitiesByType, "Charles Darwin", TENANT);

        assertThat(result).isNotNull();
        assertThat(result.relationships()).hasSize(1);
        assertThat(result.relationships().get(0).type()).isEqualTo("mentor");
        assertThat(result.entities()).isEmpty();
    }

    @Test
    void parseSynthesisReturnsNullForEmptyInput() {
        var extractor = createExtractor("{}");
        assertThat(extractor.parseSynthesis(java.util.Map.of(), "Darwin", TENANT)).isNull();
    }

    private MindMapExtractor createExtractor(String cannedResponse) {
        return new MindMapExtractor(store,
                MindMapExtractorTest.stubInstance(
                        new MindMapExtractorTest.TestAgentProvider(cannedResponse)));
    }
}
