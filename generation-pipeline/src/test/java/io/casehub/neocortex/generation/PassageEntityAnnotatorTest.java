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

    @Test
    void multipleTrieMatchesInSamePassage() {
        String darwin = store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);
        String beagle = store.addNode(NodeInput.of("HMS Beagle", sgId), TENANT);
        var trie = SurfaceFormTrie.build(List.of(
                new SurfaceForm("Charles Darwin", "canonical", darwin),
                new SurfaceForm("HMS Beagle", "canonical", beagle)));

        var passage = new Passage("Charles Darwin sailed on HMS Beagle in 1831.");
        var result = PassageEntityAnnotator.annotate(
                passage, trie, store, TENANT, new ArrayDeque<>());

        assertThat(result.trieMatches()).hasSize(2);
        assertThat(result.trieMatches()).extracting("entityName")
                                        .containsExactlyInAnyOrder("Charles Darwin", "HMS Beagle");
    }

    @Test
    void trieMatchedSpanExcludedFromJwCandidates() {
        String darwin = store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);
        var trie = SurfaceFormTrie.build(List.of(
                new SurfaceForm("Charles Darwin", "canonical", darwin)));

        var passage = new Passage("Charles Darwin was a naturalist.");
        var result = PassageEntityAnnotator.annotate(
                passage, trie, store, TENANT, new ArrayDeque<>());

        assertThat(result.trieMatches()).hasSize(1);
        assertThat(result.jwCandidates()).noneMatch(
                c -> c.unmatchedText().equals("Charles Darwin")
                     || c.unmatchedText().equals("Charles")
                     || c.unmatchedText().equals("Darwin"));
    }

    @Test
    void coOccurrenceWindowEvictsOldEntries() {
        String darwin = store.addNode(NodeInput.of("Charles Darwin", sgId), TENANT);
        String beagle = store.addNode(NodeInput.of("HMS Beagle", sgId), TENANT);
        var trie = SurfaceFormTrie.build(List.of(
                new SurfaceForm("Charles Darwin", "canonical", darwin),
                new SurfaceForm("HMS Beagle", "canonical", beagle)));

        var window = new ArrayDeque<Set<String>>();
        PassageEntityAnnotator.annotate(new Passage("Charles Darwin lived."), trie, store, TENANT, window);
        for (int i = 0; i < 5; i++) {
            PassageEntityAnnotator.annotate(new Passage("HMS Beagle sailed."), trie, store, TENANT, window);
        }

        var result = PassageEntityAnnotator.annotate(
                new Passage("He wrote about geology."), trie, store, TENANT, window);

        assertThat(result.coOccurrenceEntityIds())
                .contains("HMS Beagle")
                .doesNotContain("Charles Darwin");
    }

    @Test
    void jwCandidateBelowThresholdExcluded() {
        store.addNode(NodeInput.of("Zoonomia", sgId), TENANT);
        var trie = SurfaceFormTrie.build(List.of());

        var passage = new Passage("The Professor lectured today.");
        var result = PassageEntityAnnotator.annotate(
                passage, trie, store, TENANT, new ArrayDeque<>());

        assertThat(result.jwCandidates()).noneMatch(
                c -> c.entityName().equals("Zoonomia"));
    }

    @Test
    void passageMetadataPreservedInAnnotation() {
        var trie = SurfaceFormTrie.build(List.of());
        var passage = new Passage("Some text.", "chapter-1", "biography",
                                  java.time.Instant.parse("1809-02-12T00:00:00Z"));

        var result = PassageEntityAnnotator.annotate(
                passage, trie, store, TENANT, new ArrayDeque<>());

        assertThat(result.source()).isEqualTo("chapter-1");
        assertThat(result.category()).isEqualTo("biography");
        assertThat(result.dateHint()).isEqualTo(java.time.Instant.parse("1809-02-12T00:00:00Z"));
    }
}
