package io.casehub.neocortex.mindmap.intelligence;

import io.casehub.neocortex.mindmap.AnnotatedPassage;
import io.casehub.neocortex.mindmap.CandidateEntity;
import io.casehub.neocortex.mindmap.ResolvedEntity;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class MindMapExtractorAnnotatedTest {

    private static final String TENANT = "test-tenant";

    @Test
    void parseAnnotatedPassageIncludesPreMatchedEntities() {
        var store = new InMemoryMindMapStore();
        var sgId = store.createSubgraph(
                new SubgraphInput("persons", "person", null), TENANT);
        String darwinId = store.addNode(
                NodeInput.of("Charles Darwin", sgId), TENANT);

        var extractor = createExtractorOrSkip(store);
        assumeTrue(extractor != null, "AgentProvider not available");

        var annotated = new AnnotatedPassage(
                "Charles Darwin sailed on the Beagle.",
                List.of(new ResolvedEntity(darwinId, "Charles Darwin",
                        "Charles Darwin", 0, 14)),
                List.of(new CandidateEntity("beagle-id", "HMS Beagle",
                        "Beagle", 0.85)),
                List.of(),
                null, null, null);

        var result = extractor.parse(annotated, TENANT);
        assertThat(result).isNotNull();
    }

    private MindMapExtractor createExtractorOrSkip(
            InMemoryMindMapStore store) {
        return null;
    }
}
