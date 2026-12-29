package io.casehub.neocortex.generation.bioml;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeedRestructurePhaseTest {

    private static final LlmMergeReviewer MERGE_ALL = (a, b) -> {
        String id = switch (a) {
            case BiomlBlock.Event e -> e.id();
            case BiomlBlock.Entity e -> e.id();
            case BiomlBlock.Cognitive c -> c.id();
            case BiomlBlock.Theme t -> t.id();
            default -> "";
        };
        return new LlmMergeReviewer.MergeDecision.Merge(id);
    };

    private static final LlmMergeReviewer KEEP_ALL = (a, b) ->
            new LlmMergeReviewer.MergeDecision.KeepBoth();

    @Nested
    class DocumentAssembly {

        @Test
        void singleFragmentPassesThroughUnchanged() {
            var doc = minimalDoc(List.of(entity("darwin", "Charles Darwin")));
            var result = SeedRestructurePhase.assembleDocuments(List.of(doc));
            assertEquals(doc, result);
        }

        @Test
        void entitiesFromMultipleScopesCollected() {
            var doc1 = minimalDoc(List.of(entity("darwin", "Charles Darwin")));
            var doc2 = minimalDoc(List.of(entity("fitzroy", "Robert FitzRoy")));

            var result = SeedRestructurePhase.assembleDocuments(List.of(doc1, doc2));

            assertEquals(2, result.entities().size());
        }

        @Test
        void sameIdEntitiesMergedWithCombinedPeriods() {
            var period1 = period("childhood", "1809-1825");
            var period2 = period("beagle", "1831-1836");
            var e1 = entityWithPeriods("darwin", "Charles Darwin", List.of(period1));
            var e2 = entityWithPeriods("darwin", "Charles Darwin", List.of(period2));
            var doc1 = minimalDoc(List.of(e1));
            var doc2 = minimalDoc(List.of(e2));

            var result = SeedRestructurePhase.assembleDocuments(List.of(doc1, doc2));

            assertEquals(1, result.entities().size());
            assertEquals(2, result.entities().getFirst().periods().size());
        }

        @Test
        void sameIdEntitiesMergeAliases() {
            var e1 = new BiomlBlock.Entity("darwin", "person", "Charles Darwin",
                    List.of("Darwin"), "", List.of(), List.of(), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
            var e2 = new BiomlBlock.Entity("darwin", "person", "Charles Darwin",
                    List.of("C. Darwin"), "", List.of(), List.of(), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
            var doc1 = minimalDoc(List.of(e1));
            var doc2 = minimalDoc(List.of(e2));

            var result = SeedRestructurePhase.assembleDocuments(List.of(doc1, doc2));

            var aliases = result.entities().getFirst().aliases();
            assertTrue(aliases.contains("Darwin"));
            assertTrue(aliases.contains("C. Darwin"));
        }

        @Test
        void periodsFromMultipleScopesCollected() {
            var p1 = period("childhood", "1809-1825");
            var p2 = period("beagle", "1831-1836");
            var doc1 = new BiomlDocument(header(), List.of(), List.of(p1), List.of(), List.of(), List.of(), null);
            var doc2 = new BiomlDocument(header(), List.of(), List.of(p2), List.of(), List.of(), List.of(), null);

            var result = SeedRestructurePhase.assembleDocuments(List.of(doc1, doc2));

            assertEquals(2, result.periods().size());
        }

        @Test
        void sameIdPeriodsMergedWithCombinedEvents() {
            var event1 = event("slavery-argument", "1833");
            var event2 = event("bahia-landing", "1833");
            var p1 = new BiomlBlock.Period("bahia", "1832-1834", null, "", List.of(),
                    List.of(event1), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
            var p2 = new BiomlBlock.Period("bahia", "1832-1834", null, "", List.of(),
                    List.of(event2), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
            var doc1 = new BiomlDocument(header(), List.of(), List.of(p1), List.of(), List.of(), List.of(), null);
            var doc2 = new BiomlDocument(header(), List.of(), List.of(p2), List.of(), List.of(), List.of(), null);

            var result = SeedRestructurePhase.assembleDocuments(List.of(doc1, doc2));

            assertEquals(1, result.periods().size());
            assertEquals(2, result.periods().getFirst().events().size());
        }

        @Test
        void cognitivesFromMultipleScopesCollected() {
            var c1 = cognitive("belief", "natural-selection", "Species evolve");
            var c2 = cognitive("goal", "prove-theory", "Prove natural selection");
            var doc1 = new BiomlDocument(header(), List.of(), List.of(), List.of(c1), List.of(), List.of(), null);
            var doc2 = new BiomlDocument(header(), List.of(), List.of(), List.of(c2), List.of(), List.of(), null);

            var result = SeedRestructurePhase.assembleDocuments(List.of(doc1, doc2));

            assertEquals(2, result.cognitiveEntries().size());
        }

        @Test
        void sameKindAndIdCognitivesMerged() {
            var c1 = new BiomlBlock.Cognitive("belief", "natural-selection",
                    "Species evolve through natural selection", "", "", "",
                    List.of("origin"), List.of(), BiomlBlock.BlockMeta.NONE);
            var c2 = new BiomlBlock.Cognitive("belief", "natural-selection",
                    "Species evolve through natural selection", "", "", "",
                    List.of("notebook-b"), List.of(), BiomlBlock.BlockMeta.NONE);
            var doc1 = new BiomlDocument(header(), List.of(), List.of(), List.of(c1), List.of(), List.of(), null);
            var doc2 = new BiomlDocument(header(), List.of(), List.of(), List.of(c2), List.of(), List.of(), null);

            var result = SeedRestructurePhase.assembleDocuments(List.of(doc1, doc2));

            assertEquals(1, result.cognitiveEntries().size());
            assertEquals(2, result.cognitiveEntries().getFirst().sources().size());
        }

        @Test
        void themesFromMultipleScopesCollected() {
            var t1 = theme("wound", "self-doubt", "Persistent questioning");
            var t2 = theme("drive", "curiosity", "Intellectual drive");
            var doc1 = new BiomlDocument(header(), List.of(), List.of(), List.of(), List.of(t1), List.of(), null);
            var doc2 = new BiomlDocument(header(), List.of(), List.of(), List.of(), List.of(t2), List.of(), null);

            var result = SeedRestructurePhase.assembleDocuments(List.of(doc1, doc2));

            assertEquals(2, result.themes().size());
        }

        @Test
        void sameKindAndIdThemesMerged() {
            var t1 = new BiomlBlock.Theme("wound", "self-doubt", "", "Persistent questioning",
                    List.of("event:argument"), List.of(), "", List.of(), BiomlBlock.BlockMeta.NONE);
            var t2 = new BiomlBlock.Theme("wound", "self-doubt", "", "Persistent questioning",
                    List.of("event:criticism"), List.of(), "", List.of(), BiomlBlock.BlockMeta.NONE);
            var doc1 = new BiomlDocument(header(), List.of(), List.of(), List.of(), List.of(t1), List.of(), null);
            var doc2 = new BiomlDocument(header(), List.of(), List.of(), List.of(), List.of(t2), List.of(), null);

            var result = SeedRestructurePhase.assembleDocuments(List.of(doc1, doc2));

            assertEquals(1, result.themes().size());
            assertEquals(2, result.themes().getFirst().manifestsIn().size());
        }

        @Test
        void headerSourcesMergedFromAllDocs() {
            var h1 = new BiomlDocument.Header(1, "darwin", "Charles Darwin", List.of("diary"), null);
            var h2 = new BiomlDocument.Header(1, "darwin", "Charles Darwin", List.of("letters"), null);
            var doc1 = new BiomlDocument(h1, List.of(), List.of(), List.of(), List.of(), List.of(), null);
            var doc2 = new BiomlDocument(h2, List.of(), List.of(), List.of(), List.of(), List.of(), null);

            var result = SeedRestructurePhase.assembleDocuments(List.of(doc1, doc2));

            assertTrue(result.header().sources().contains("diary"));
            assertTrue(result.header().sources().contains("letters"));
        }

        @Test
        void personalityTakenFromFirstDocThatHasOne() {
            var personality = new BiomlBlock.Personality("darwin", java.util.Map.of(), java.util.Map.of(),
                    java.util.Map.of(), BiomlBlock.BlockMeta.NONE);
            var doc1 = new BiomlDocument(header(), List.of(), List.of(), List.of(), List.of(), List.of(), null);
            var doc2 = new BiomlDocument(header(), List.of(), List.of(), List.of(), List.of(), List.of(), personality);

            var result = SeedRestructurePhase.assembleDocuments(List.of(doc1, doc2));

            assertNotNull(result.personality());
            assertEquals("darwin", result.personality().entityRef());
        }
    }

    @Nested
    class FullPhase {

        @Test
        void singleFragmentProducesCleanDocument() {
            String fragment = """
                    @bioml
                      version: 1
                      subject: darwin
                      subject-name: "Charles Darwin"
                      sources: diary

                    @entity darwin
                      type: person
                      canonical: "Charles Darwin"
                    """;

            var result = SeedRestructurePhase.execute(List.of(fragment), KEEP_ALL);

            assertEquals(1, result.document().entities().size());
            assertEquals("Charles Darwin", result.document().entities().getFirst().canonical());
        }

        @Test
        void duplicateEntitiesAcrossScopesDeduplicated() {
            String scope1 = """
                    @bioml
                      version: 1
                      subject: darwin
                      subject-name: "Charles Darwin"
                      sources: diary

                    @entity darwin
                      type: person
                      canonical: "Charles Darwin"
                    """;
            String scope2 = """
                    @bioml
                      version: 1
                      subject: darwin
                      subject-name: "Charles Darwin"
                      sources: letters

                    @entity charles-darwin
                      type: person
                      canonical: "Charles Darwin"
                    """;

            var result = SeedRestructurePhase.execute(List.of(scope1, scope2), MERGE_ALL);

            assertEquals(2, result.document().entities().size());
            var canonical = result.document().entities().stream()
                    .filter(e -> e.meta().supersededBy() == null)
                    .toList();
            assertEquals(1, canonical.size());
        }

        @Test
        void unknownFieldsStrippedBeforeParsing() {
            String fragment = """
                    @bioml
                      version: 1
                      subject: darwin
                      subject-name: "Charles Darwin"
                      sources: diary

                    @entity darwin
                      type: person
                      canonical: "Charles Darwin"
                      unknown-field: should be stripped
                    """;

            var result = SeedRestructurePhase.execute(List.of(fragment), KEEP_ALL);

            assertEquals(1, result.document().entities().size());
        }

        @Test
        void deduplicationResultIncluded() {
            String scope1 = """
                    @bioml
                      version: 1
                      subject: darwin
                      subject-name: "Charles Darwin"
                      sources: diary

                    @entity darwin
                      type: person
                      canonical: "Charles Darwin"
                    """;
            String scope2 = """
                    @bioml
                      version: 1
                      subject: darwin
                      subject-name: "Charles Darwin"
                      sources: letters

                    @entity charles-darwin
                      type: person
                      canonical: "Charles Darwin"
                    """;

            var result = SeedRestructurePhase.execute(List.of(scope1, scope2), MERGE_ALL);

            assertFalse(result.deduplicationResult().merges().isEmpty());
        }

        @Test
        void sameIdEntitiesMergedBeforeDedup() {
            String scope1 = """
                    @bioml
                      version: 1
                      subject: darwin
                      subject-name: "Charles Darwin"
                      sources: diary

                    @entity darwin
                      type: person
                      canonical: "Charles Darwin"
                      aliases: [Darwin]

                    @period childhood (1809-1825)
                      @event school
                        when: 1818
                    """;
            String scope2 = """
                    @bioml
                      version: 1
                      subject: darwin
                      subject-name: "Charles Darwin"
                      sources: letters

                    @entity darwin
                      type: person
                      canonical: "Charles Darwin"
                      aliases: ["C. Darwin"]

                    @period beagle (1831-1836)
                      @event departure
                        when: 1831
                    """;

            var result = SeedRestructurePhase.execute(List.of(scope1, scope2), KEEP_ALL);

            assertEquals(1, result.document().entities().size());
            var darwin = result.document().entities().getFirst();
            assertTrue(darwin.aliases().contains("Darwin"));
            assertTrue(darwin.aliases().contains("C. Darwin"));
        }

        @Test
        void emptyFragmentListThrows() {
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                    () -> SeedRestructurePhase.execute(List.of(), KEEP_ALL));
        }
    }

    // --- helpers ---


    @Nested
    class AmbivalentTensionMerge {

        @Test
        void sameIdTensionsDeduplicated() {
            var t1 = tension("faith-vs-science", "faith",
                             new BiomlBlock.AmbivalentTension.Pole("Approach v1", 0.5, 0.5, 0.5),
                             null);
            var t2 = tension("faith-vs-science", "faith",
                             new BiomlBlock.AmbivalentTension.Pole("Approach v2", 0.8, 0.7, 0.6),
                             new BiomlBlock.AmbivalentTension.Pole("Avoidance v2", -0.3, 0.6, -0.2));
            var doc1 = docWithTensions(List.of(t1));
            var doc2 = docWithTensions(List.of(t2));

            var result = SeedRestructurePhase.assembleDocuments(List.of(doc1, doc2));

            assertEquals(1, result.ambivalentTensions().size(),
                         "Same-id tensions should be deduplicated");
        }

        @Test
        void laterTensionOverridesEarlier() {
            var t1 = tension("faith-vs-science", "faith",
                             new BiomlBlock.AmbivalentTension.Pole("Original approach", 0.5, 0.5, 0.5),
                             null);
            var t2 = tension("faith-vs-science", "faith",
                             new BiomlBlock.AmbivalentTension.Pole("Updated approach", 0.8, 0.7, 0.6),
                             new BiomlBlock.AmbivalentTension.Pole("New avoidance", -0.3, 0.6, -0.2));
            var doc1 = docWithTensions(List.of(t1));
            var doc2 = docWithTensions(List.of(t2));

            var result = SeedRestructurePhase.assembleDocuments(List.of(doc1, doc2));
            var merged = result.ambivalentTensions().getFirst();

            assertNotNull(merged.approach());
            assertEquals("Updated approach", merged.approach().description());
            assertNotNull(merged.avoidance());
            assertEquals("New avoidance", merged.avoidance().description());
        }

        @Test
        void distinctTensionsPreserved() {
            var t1 = tension("faith-vs-science", "faith",
                             new BiomlBlock.AmbivalentTension.Pole("Approach", 0.5, 0.5, 0.5), null);
            var t2 = tension("career-pull", "career",
                             new BiomlBlock.AmbivalentTension.Pole("Ambition", 0.8, 0.7, 0.6), null);
            var doc1 = docWithTensions(List.of(t1));
            var doc2 = docWithTensions(List.of(t2));

            var result = SeedRestructurePhase.assembleDocuments(List.of(doc1, doc2));

            assertEquals(2, result.ambivalentTensions().size());
        }
    }

    private static BiomlDocument.Header header() {
        return new BiomlDocument.Header(1, "darwin", "Charles Darwin", List.of("test"), null);
    }

    private static BiomlDocument minimalDoc(List<BiomlBlock.Entity> entities) {
        return new BiomlDocument(header(), entities, List.of(), List.of(), List.of(), List.of(), null);
    }

    private static BiomlBlock.Entity entity(String id, String canonical) {
        return new BiomlBlock.Entity(id, "person", canonical, List.of(), "", List.of(),
                List.of(), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
    }

    private static BiomlBlock.Entity entityWithPeriods(String id, String canonical,
                                                        List<BiomlBlock.Period> periods) {
        return new BiomlBlock.Entity(id, "person", canonical, List.of(), "", List.of(),
                periods, List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
    }

    private static BiomlBlock.Period period(String id, String dateRange) {
        return new BiomlBlock.Period(id, dateRange, null, "", List.of(), List.of(), List.of(), List.of(),
                BiomlBlock.BlockMeta.NONE);
    }

    private static BiomlBlock.Event event(String id, String when) {
        return new BiomlBlock.Event(id, when, "", "", "", "", List.of(), List.of(), List.of(),
                null, BiomlBlock.BlockMeta.NONE);
    }

    private static BiomlBlock.Cognitive cognitive(String kind, String id, String content) {
        return new BiomlBlock.Cognitive(kind, id, content, "", "", "", List.of(), List.of(),
                BiomlBlock.BlockMeta.NONE);
    }

    private static BiomlBlock.Theme theme(String kind, String id, String description) {
        return new BiomlBlock.Theme(kind, id, "", description, List.of(), List.of(), "", List.of(),
                BiomlBlock.BlockMeta.NONE);
    }

    private static BiomlBlock.AmbivalentTension tension(String id, String subject,
                                                        BiomlBlock.AmbivalentTension.Pole approach,
                                                        BiomlBlock.AmbivalentTension.Pole avoidance) {
        return new BiomlBlock.AmbivalentTension(id, subject, approach, avoidance, BiomlBlock.BlockMeta.NONE);
    }

    private static BiomlDocument docWithTensions(List<BiomlBlock.AmbivalentTension> tensions) {
        return new BiomlDocument(header(), List.of(), List.of(), List.of(), List.of(), tensions, null);
    }
}
