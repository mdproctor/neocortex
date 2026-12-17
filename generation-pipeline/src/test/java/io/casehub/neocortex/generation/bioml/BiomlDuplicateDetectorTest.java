package io.casehub.neocortex.generation.bioml;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BiomlDuplicateDetectorTest {

    @Test
    void eventsWithSameDateAndParticipantsAreCandidates() {
        var event1 = event("slavery-argument", "1833", List.of("darwin", "fitzroy"));
        var event2 = event("slavery-dispute", "1833", List.of("darwin", "fitzroy"));

        var candidates = BiomlDuplicateDetector.findEventCandidates(List.of(event1, event2));

        assertEquals(1, candidates.size());
        assertEquals(event1, candidates.getFirst().a());
        assertEquals(event2, candidates.getFirst().b());
    }

    @Test
    void eventsWithDifferentDatesNotCandidates() {
        var event1 = event("early-event", "1831", List.of("darwin"));
        var event2 = event("late-event", "1836", List.of("darwin"));

        var candidates = BiomlDuplicateDetector.findEventCandidates(List.of(event1, event2));

        assertTrue(candidates.isEmpty());
    }

    @Test
    void eventsWithNoParticipantOverlapNotCandidates() {
        var event1 = event("event-a", "1833", List.of("darwin"));
        var event2 = event("event-b", "1833", List.of("fitzroy"));

        var candidates = BiomlDuplicateDetector.findEventCandidates(List.of(event1, event2));

        assertTrue(candidates.isEmpty());
    }

    @Test
    void eventsWithOverlappingDateRangesAreCandidates() {
        var event1 = event("beagle-arrival", "1832-1833", List.of("darwin"));
        var event2 = event("bahia-landing", "1833", List.of("darwin"));

        var candidates = BiomlDuplicateDetector.findEventCandidates(List.of(event1, event2));

        assertEquals(1, candidates.size());
    }

    @Test
    void eventsWithSimilarIdsAreCandidates() {
        var event1 = event("slavery-argument", "1833", List.of("darwin"));
        var event2 = event("slavery-argument-bahia", "1833", List.of("darwin"));

        var candidates = BiomlDuplicateDetector.findEventCandidates(List.of(event1, event2));

        assertEquals(1, candidates.size());
    }

    @Test
    void entitiesWithSameCanonicalNameAreCandidates() {
        var entity1 = entity("darwin", "Charles Darwin", List.of());
        var entity2 = entity("charles-darwin", "Charles Darwin", List.of());

        var candidates = BiomlDuplicateDetector.findEntityCandidates(List.of(entity1, entity2));

        assertEquals(1, candidates.size());
    }

    @Test
    void entitiesWithAliasMatchAreCandidates() {
        var entity1 = entity("darwin", "Charles Robert Darwin", List.of("Darwin", "C. Darwin"));
        var entity2 = entity("c-darwin", "C. Darwin", List.of());

        var candidates = BiomlDuplicateDetector.findEntityCandidates(List.of(entity1, entity2));

        assertEquals(1, candidates.size());
    }

    @Test
    void entitiesWithDifferentNamesNotCandidates() {
        var entity1 = entity("darwin", "Charles Darwin", List.of());
        var entity2 = entity("fitzroy", "Robert FitzRoy", List.of());

        var candidates = BiomlDuplicateDetector.findEntityCandidates(List.of(entity1, entity2));

        assertTrue(candidates.isEmpty());
    }

    @Test
    void cognitiveBlocksWithSameKindAndSimilarContentAreCandidates() {
        var belief1 = cognitive("belief", "natural-selection", "Species evolve through natural selection");
        var belief2 = cognitive("belief", "evolution-by-selection", "Species evolve via natural selection");

        var candidates = BiomlDuplicateDetector.findCognitiveCandidates(List.of(belief1, belief2));

        assertEquals(1, candidates.size());
    }

    @Test
    void cognitiveBlocksOfDifferentKindsNotCandidates() {
        var belief = cognitive("belief", "natural-selection", "Species evolve through natural selection");
        var goal = cognitive("goal", "natural-selection", "Prove natural selection theory");

        var candidates = BiomlDuplicateDetector.findCognitiveCandidates(List.of(belief, goal));

        assertTrue(candidates.isEmpty());
    }

    @Test
    void themesWithSameKindAndSimilarDescriptionAreCandidates() {
        var theme1 = theme("wound", "self-doubt", "Persistent questioning of own abilities and worth");
        var theme2 = theme("wound", "self-questioning", "Persistent questioning of own abilities and competence");

        var candidates = BiomlDuplicateDetector.findThemeCandidates(List.of(theme1, theme2));

        assertEquals(1, candidates.size());
    }

    @Test
    void themesOfDifferentKindsNotCandidates() {
        var theme = theme("wound", "self-doubt", "Persistent questioning");
        var drive = theme("drive", "self-doubt", "Persistent questioning");

        var candidates = BiomlDuplicateDetector.findThemeCandidates(List.of(theme, drive));

        assertTrue(candidates.isEmpty());
    }

    @Test
    void supersededBlocksExcludedFromDetection() {
        var event1 = eventWithMeta("slavery-argument", "1833", List.of("darwin"),
                new BiomlBlock.BlockMeta(0, "event:slavery-canonical", List.of()));
        var event2 = event("slavery-dispute", "1833", List.of("darwin"));

        var candidates = BiomlDuplicateDetector.findEventCandidates(List.of(event1, event2));

        assertTrue(candidates.isEmpty());
    }

    @Test
    void multipleEventsProduceCorrectPairCount() {
        var e1 = event("event-a", "1833", List.of("darwin", "fitzroy"));
        var e2 = event("event-b", "1833", List.of("darwin", "fitzroy"));
        var e3 = event("event-c", "1833", List.of("darwin", "fitzroy"));

        var candidates = BiomlDuplicateDetector.findEventCandidates(List.of(e1, e2, e3));

        assertEquals(3, candidates.size());
    }

    @Test
    void dateRangeOverlapDetectsInclusion() {
        assertTrue(BiomlDuplicateDetector.datesOverlap("1831-1836", "1833"));
        assertTrue(BiomlDuplicateDetector.datesOverlap("1833", "1831-1836"));
    }

    @Test
    void dateRangeOverlapDetectsPartialOverlap() {
        assertTrue(BiomlDuplicateDetector.datesOverlap("1831-1834", "1833-1836"));
    }

    @Test
    void dateRangeOverlapRejectsDisjoint() {
        assertFalse(BiomlDuplicateDetector.datesOverlap("1831-1832", "1834-1836"));
    }

    @Test
    void dateRangeOverlapHandlesExactMatch() {
        assertTrue(BiomlDuplicateDetector.datesOverlap("1833", "1833"));
    }

    @Test
    void dateRangeOverlapHandlesEmptyStrings() {
        assertFalse(BiomlDuplicateDetector.datesOverlap("", "1833"));
        assertFalse(BiomlDuplicateDetector.datesOverlap("1833", ""));
        assertFalse(BiomlDuplicateDetector.datesOverlap("", ""));
    }

    @Test
    void textSimilarityHighForSimilarStrings() {
        double sim = BiomlDuplicateDetector.textSimilarity(
                "slavery argument at bahia",
                "slavery argument in bahia");
        assertTrue(sim > 0.5);
    }

    @Test
    void textSimilarityLowForDifferentStrings() {
        double sim = BiomlDuplicateDetector.textSimilarity(
                "arrival at bahia",
                "departure from england");
        assertTrue(sim < 0.3);
    }

    @Test
    void textSimilarityHandlesEmptyStrings() {
        assertEquals(0.0, BiomlDuplicateDetector.textSimilarity("", "something"));
        assertEquals(0.0, BiomlDuplicateDetector.textSimilarity("something", ""));
        assertEquals(1.0, BiomlDuplicateDetector.textSimilarity("", ""));
    }

    @Test
    void findAllCandidatesAcrossDocument() {
        String bioml = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @entity darwin
                  type: person
                  canonical: "Charles Darwin"

                @entity charles-darwin
                  type: person
                  canonical: "Charles Darwin"

                @period p1 (1800-1900)
                  @event slavery-argument
                    when: 1833
                    @participant darwin
                      role: challenger
                  @event slavery-dispute
                    when: 1833
                    @participant darwin
                      role: disputant
                """;
        var doc = BiomlParser.parse(bioml);
        var allCandidates = BiomlDuplicateDetector.findAllCandidates(doc);

        assertFalse(allCandidates.isEmpty());
    }

    @Test
    void deduplicateWithMergeAllReviewerProducesMergeResults() {
        var entity1 = entity("darwin", "Charles Darwin", List.of());
        var entity2 = entity("charles-darwin", "Charles Darwin", List.of());
        var doc = new BiomlDocument(
                new BiomlDocument.Header(1, "test", "Test", List.of(), null),
                List.of(entity1, entity2), List.of(), List.of(), List.of(), null);

        LlmMergeReviewer mergeAll = (a, b) -> {
            String id = switch (a) {
                case BiomlBlock.Entity e -> e.id();
                case BiomlBlock.Event e -> e.id();
                case BiomlBlock.Cognitive c -> c.id();
                case BiomlBlock.Theme t -> t.id();
                default -> "";
            };
            return new LlmMergeReviewer.MergeDecision.Merge(id);
        };

        var result = BiomlDuplicateDetector.deduplicate(doc, mergeAll);

        assertEquals(1, result.merges().size());
        assertTrue(result.keptPairs().isEmpty());
    }

    @Test
    void deduplicateWithKeepAllReviewerProducesNoMerges() {
        var entity1 = entity("darwin", "Charles Darwin", List.of());
        var entity2 = entity("charles-darwin", "Charles Darwin", List.of());
        var doc = new BiomlDocument(
                new BiomlDocument.Header(1, "test", "Test", List.of(), null),
                List.of(entity1, entity2), List.of(), List.of(), List.of(), null);

        LlmMergeReviewer keepAll = (a, b) -> new LlmMergeReviewer.MergeDecision.KeepBoth();

        var result = BiomlDuplicateDetector.deduplicate(doc, keepAll);

        assertTrue(result.merges().isEmpty());
        assertEquals(1, result.keptPairs().size());
    }

    @Test
    void deduplicateDocumentAppliesSupersessionAnchors() {
        var entity1 = entity("darwin", "Charles Darwin", List.of());
        var entity2 = entity("charles-darwin", "Charles Darwin", List.of());
        var doc = new BiomlDocument(
                new BiomlDocument.Header(1, "test", "Test", List.of(), null),
                List.of(entity1, entity2), List.of(), List.of(), List.of(), null);

        LlmMergeReviewer mergeAll = (a, b) -> {
            String id = switch (a) {
                case BiomlBlock.Entity e -> e.id();
                default -> "";
            };
            return new LlmMergeReviewer.MergeDecision.Merge(id);
        };

        var result = BiomlDuplicateDetector.deduplicateDocument(doc, mergeAll);

        assertEquals(List.of("entity:charles-darwin"), result.entities().get(0).meta().replaces());
        assertEquals("entity:darwin", result.entities().get(1).meta().supersededBy());
    }

    @Test
    void checkEventDuplicateFindsMatch() {
        var existing = event("slavery-argument", "1833", List.of("darwin", "fitzroy"));
        var newEvent = event("slavery-dispute", "1833", List.of("darwin", "fitzroy"));

        LlmMergeReviewer mergeAll = (a, b) -> {
            String id = switch (a) {
                case BiomlBlock.Event e -> e.id();
                default -> "";
            };
            return new LlmMergeReviewer.MergeDecision.Merge(id);
        };

        var result = BiomlDuplicateDetector.checkEventDuplicate(
                newEvent, List.of(existing), mergeAll);

        assertTrue(result.isPresent());
    }

    @Test
    void checkEventDuplicateReturnsEmptyWhenNoMatch() {
        var existing = event("beagle-departure", "1831", List.of("darwin"));
        var newEvent = event("slavery-argument", "1833", List.of("darwin", "fitzroy"));

        LlmMergeReviewer mergeAll = (a, b) -> new LlmMergeReviewer.MergeDecision.Merge("");

        var result = BiomlDuplicateDetector.checkEventDuplicate(
                newEvent, List.of(existing), mergeAll);

        assertTrue(result.isEmpty());
    }

    @Test
    void checkEventDuplicateSkipsSupersededEvents() {
        var superseded = eventWithMeta("slavery-argument", "1833", List.of("darwin", "fitzroy"),
                new BiomlBlock.BlockMeta(0, "event:slavery-canonical", List.of()));
        var newEvent = event("slavery-dispute", "1833", List.of("darwin", "fitzroy"));

        LlmMergeReviewer mergeAll = (a, b) -> new LlmMergeReviewer.MergeDecision.Merge("");

        var result = BiomlDuplicateDetector.checkEventDuplicate(
                newEvent, List.of(superseded), mergeAll);

        assertTrue(result.isEmpty());
    }

    // --- helpers ---

    private static BiomlBlock.Event event(String id, String when, List<String> participantRefs) {
        return eventWithMeta(id, when, participantRefs, BiomlBlock.BlockMeta.NONE);
    }

    private static BiomlBlock.Event eventWithMeta(String id, String when, List<String> participantRefs,
                                                   BiomlBlock.BlockMeta meta) {
        var participants = participantRefs.stream()
                .map(ref -> new BiomlBlock.Participant(ref, "", List.of()))
                .toList();
        return new BiomlBlock.Event(id, when, "", "", "", "", List.of(), participants,
                List.of(), null, meta);
    }

    private static BiomlBlock.Entity entity(String id, String canonical, List<String> aliases) {
        return new BiomlBlock.Entity(id, "", canonical, aliases, "", List.of(),
                List.of(), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
    }

    private static BiomlBlock.Cognitive cognitive(String kind, String id, String content) {
        return new BiomlBlock.Cognitive(kind, id, content, "", "", "", List.of(),
                List.of(), BiomlBlock.BlockMeta.NONE);
    }

    private static BiomlBlock.Theme theme(String kind, String id, String description) {
        return new BiomlBlock.Theme(kind, id, "", description, List.of(), List.of(),
                "", List.of(), BiomlBlock.BlockMeta.NONE);
    }
}
