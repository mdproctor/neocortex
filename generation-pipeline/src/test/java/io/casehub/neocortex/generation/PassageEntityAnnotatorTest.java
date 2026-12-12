package io.casehub.neocortex.generation;

import io.casehub.neocortex.entity.token.SurfaceForm;
import io.casehub.neocortex.entity.token.SurfaceFormTrie;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PassageEntityAnnotatorTest {

    private static final String TENANT = "test-tenant";
    private InMemoryMindMapStore store;
    private String sgId;

    @BeforeEach
    void setUp() {
        store = new InMemoryMindMapStore();
        sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
    }

    @Test
    void trieMatchesBecomeResolvedEntities() {
        String nodeId = store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);
        var trie = SurfaceFormTrie.build(List.of(
                new SurfaceForm("Charles Darwin", "canonical", nodeId)));

        var passage = new Passage("Charles Darwin sailed on the Beagle.");
        var result = PassageEntityAnnotator.annotate(
                passage, trie, store, TENANT, new ArrayDeque<>());

        assertThat(result.trieMatches()).hasSize(1);
        assertThat(result.trieMatches().getFirst().entityId()).isEqualTo(nodeId);
        assertThat(result.trieMatches().getFirst().surfaceForm()).isEqualTo("Charles Darwin");
        assertThat(result.trieMatches().getFirst().startOffset()).isEqualTo(0);
        assertThat(result.trieMatches().getFirst().endOffset()).isEqualTo(14);
    }

    @Test
    void unmatchedProperNounsGetJwCandidates() {
        String nodeId = store.addNode(NodeInput.of("HMS Beagle", sgId), TENANT);
        var trie = SurfaceFormTrie.build(List.of());

        var passage = new Passage("He sailed on the Beagle to explore.");
        var result = PassageEntityAnnotator.annotate(
                passage, trie, store, TENANT, new ArrayDeque<>());

        assertThat(result.jwCandidates()).anySatisfy(c -> {
            assertThat(c.entityId()).isEqualTo(nodeId);
            assertThat(c.unmatchedText()).isEqualTo("Beagle");
            assertThat(c.jwSimilarity()).isGreaterThan(0.80);
        });
    }

    @Test
    void coOccurrenceWindowTracksRecentEntities() {
        String darwin = store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);
        var trie = SurfaceFormTrie.build(List.of(
                new SurfaceForm("Charles Darwin", "canonical", darwin)));

        var window = new ArrayDeque<Set<String>>();
        var passage1 = new Passage("Charles Darwin was born in Shrewsbury.");
        PassageEntityAnnotator.annotate(passage1, trie, store, TENANT, window);

        var passage2 = new Passage("He studied geology at Cambridge.");
        var result2 = PassageEntityAnnotator.annotate(
                passage2, trie, store, TENANT, window);

        assertThat(result2.coOccurrenceEntityIds()).contains("Charles Darwin");
    }

    @Test
    void noMatchesProducesEmptyAnnotation() {
        var trie = SurfaceFormTrie.build(List.of());
        var passage = new Passage("some plain text without proper nouns.");
        var result = PassageEntityAnnotator.annotate(
                passage, trie, store, TENANT, new ArrayDeque<>());

        assertThat(result.trieMatches()).isEmpty();
        assertThat(result.jwCandidates()).isEmpty();
        assertThat(result.originalText()).isEqualTo("some plain text without proper nouns.");
    }
}
