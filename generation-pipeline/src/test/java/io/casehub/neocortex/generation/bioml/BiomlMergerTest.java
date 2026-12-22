package io.casehub.neocortex.generation.bioml;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BiomlMergerTest {

    @Nested
    class EventMerge {

        @Test
        void canonicalGetsUnionOfParticipants() {
            var a = event("slavery-argument", "1833", List.of("darwin", "fitzroy"));
            var b = event("slavery-dispute", "1833", List.of("darwin", "covington"));

            var result = BiomlMerger.mergeEvents(a, b, "slavery-argument");

            var refs = result.canonical().participants().stream()
                    .map(BiomlBlock.Participant::entityRef).toList();
            assertEquals(3, refs.size());
            assertTrue(refs.contains("darwin"));
            assertTrue(refs.contains("fitzroy"));
            assertTrue(refs.contains("covington"));
        }

        @Test
        void canonicalGetsUnionOfRelates() {
            var a = new BiomlBlock.Event("event-a", "1833", "", "", "", "",
                    List.of("theme:isolation"), List.of(), List.of(), null, BiomlBlock.BlockMeta.NONE);
            var b = new BiomlBlock.Event("event-b", "1833", "", "", "", "",
                    List.of("theme:conflict", "theme:isolation"), List.of(), List.of(), null, BiomlBlock.BlockMeta.NONE);

            var result = BiomlMerger.mergeEvents(a, b, "event-a");

            assertEquals(2, result.canonical().relates().size());
            assertTrue(result.canonical().relates().contains("theme:isolation"));
            assertTrue(result.canonical().relates().contains("theme:conflict"));
        }

        @Test
        void canonicalGetsUnionOfGrounds() {
            var a = new BiomlBlock.Event("event-a", "1833", "", "", "", "",
                    List.of(), List.of(), List.of("source-1"), null, BiomlBlock.BlockMeta.NONE);
            var b = new BiomlBlock.Event("event-b", "1833", "", "", "", "",
                    List.of(), List.of(), List.of("source-2"), null, BiomlBlock.BlockMeta.NONE);

            var result = BiomlMerger.mergeEvents(a, b, "event-a");

            assertEquals(2, result.canonical().grounds().size());
            assertTrue(result.canonical().grounds().contains("source-1"));
            assertTrue(result.canonical().grounds().contains("source-2"));
        }

        @Test
        void canonicalScalarFieldsPreferred() {
            var a = new BiomlBlock.Event("event-a", "1833", "Bahia", "diary", "high",
                    "The argument about slavery", List.of(), List.of(), List.of(), null, BiomlBlock.BlockMeta.NONE);
            var b = new BiomlBlock.Event("event-b", "1833", "Salvador", "letter", "medium",
                    "A dispute over slavery", List.of(), List.of(), List.of(), null, BiomlBlock.BlockMeta.NONE);

            var result = BiomlMerger.mergeEvents(a, b, "event-a");

            assertEquals("1833", result.canonical().when());
            assertEquals("Bahia", result.canonical().where());
            assertEquals("diary", result.canonical().source());
            assertEquals("high", result.canonical().confidence());
            assertEquals("The argument about slavery", result.canonical().description());
        }

        @Test
        void emptyCanonicalScalarsFallBackToOther() {
            var a = new BiomlBlock.Event("event-a", "1833", "", "", "",
                    "", List.of(), List.of(), List.of(), null, BiomlBlock.BlockMeta.NONE);
            var b = new BiomlBlock.Event("event-b", "1833", "Bahia", "diary", "high",
                    "A description", List.of(), List.of(), List.of(), null, BiomlBlock.BlockMeta.NONE);

            var result = BiomlMerger.mergeEvents(a, b, "event-a");

            assertEquals("Bahia", result.canonical().where());
            assertEquals("diary", result.canonical().source());
            assertEquals("high", result.canonical().confidence());
            assertEquals("A description", result.canonical().description());
        }

        @Test
        void canonicalGetsReplacesMetadata() {
            var a = event("slavery-argument", "1833", List.of("darwin"));
            var b = event("slavery-dispute", "1833", List.of("darwin"));

            var result = BiomlMerger.mergeEvents(a, b, "slavery-argument");

            assertNull(result.canonical().meta().supersededBy());
            assertEquals(List.of("event:slavery-dispute"), result.canonical().meta().replaces());
        }

        @Test
        void supersededGetsSupersededByMetadata() {
            var a = event("slavery-argument", "1833", List.of("darwin"));
            var b = event("slavery-dispute", "1833", List.of("darwin"));

            var result = BiomlMerger.mergeEvents(a, b, "slavery-argument");

            assertEquals("event:slavery-argument", result.superseded().meta().supersededBy());
        }

        @Test
        void canonicalKeepsItsId() {
            var a = event("slavery-argument", "1833", List.of("darwin"));
            var b = event("slavery-dispute", "1833", List.of("darwin"));

            var result = BiomlMerger.mergeEvents(a, b, "slavery-argument");

            assertEquals("slavery-argument", result.canonical().id());
            assertEquals("slavery-dispute", result.superseded().id());
        }

        @Test
        void secondBlockCanBeCanonical() {
            var a = event("slavery-argument", "1833", List.of("darwin"));
            var b = event("slavery-dispute", "1833", List.of("darwin"));

            var result = BiomlMerger.mergeEvents(a, b, "slavery-dispute");

            assertEquals("slavery-dispute", result.canonical().id());
            assertEquals("slavery-argument", result.superseded().id());
            assertEquals(List.of("event:slavery-argument"), result.canonical().meta().replaces());
            assertEquals("event:slavery-dispute", result.superseded().meta().supersededBy());
        }

        @Test
        void existingReplacesEntriesPreserved() {
            var meta = new BiomlBlock.BlockMeta(null, null, List.of("event:earlier-version"));
            var a = new BiomlBlock.Event("slavery-argument", "1833", "", "", "", "",
                    List.of(), List.of(participant("darwin")), List.of(), null, meta);
            var b = event("slavery-dispute", "1833", List.of("darwin"));

            var result = BiomlMerger.mergeEvents(a, b, "slavery-argument");

            assertEquals(2, result.canonical().meta().replaces().size());
            assertTrue(result.canonical().meta().replaces().contains("event:earlier-version"));
            assertTrue(result.canonical().meta().replaces().contains("event:slavery-dispute"));
        }

        @Test
        void invalidCanonicalIdThrows() {
            var a = event("event-a", "1833", List.of("darwin"));
            var b = event("event-b", "1833", List.of("darwin"));

            assertThrows(IllegalArgumentException.class,
                    () -> BiomlMerger.mergeEvents(a, b, "event-c"));
        }
    }

    @Nested
    class EntityMerge {

        @Test
        void canonicalGetsUnionOfAliases() {
            var a = entity("darwin", "Charles Darwin", List.of("Darwin"));
            var b = entity("charles-darwin", "Charles Robert Darwin", List.of("C. Darwin", "Darwin"));

            var result = BiomlMerger.mergeEntities(a, b, "darwin");

            assertTrue(result.canonical().aliases().contains("Darwin"));
            assertTrue(result.canonical().aliases().contains("C. Darwin"));
            assertEquals(2, result.canonical().aliases().size());
        }

        @Test
        void canonicalKeepsItsCanonicalName() {
            var a = entity("darwin", "Charles Darwin", List.of());
            var b = entity("charles-darwin", "Charles Robert Darwin", List.of());

            var result = BiomlMerger.mergeEntities(a, b, "darwin");

            assertEquals("Charles Darwin", result.canonical().canonical());
        }

        @Test
        void periodsFromBothAreCombined() {
            var periodA = new BiomlBlock.Period("childhood", "1809-1825", null, "", List.of(),
                    List.of(), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
            var periodB = new BiomlBlock.Period("beagle", "1831-1836", null, "", List.of(),
                    List.of(), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
            var a = new BiomlBlock.Entity("darwin", "", "Charles Darwin", List.of(), "", List.of(),
                    List.of(periodA), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
            var b = new BiomlBlock.Entity("charles-darwin", "", "Charles Darwin", List.of(), "", List.of(),
                    List.of(periodB), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);

            var result = BiomlMerger.mergeEntities(a, b, "darwin");

            assertEquals(2, result.canonical().periods().size());
        }

        @Test
        void supersessionAnchorsUseEntityPrefix() {
            var a = entity("darwin", "Charles Darwin", List.of());
            var b = entity("charles-darwin", "Charles Darwin", List.of());

            var result = BiomlMerger.mergeEntities(a, b, "darwin");

            assertEquals(List.of("entity:charles-darwin"), result.canonical().meta().replaces());
            assertEquals("entity:darwin", result.superseded().meta().supersededBy());
        }
    }

    @Nested
    class CognitiveMerge {

        @Test
        void canonicalGetsUnionOfSources() {
            var a = new BiomlBlock.Cognitive("belief", "natural-selection",
                    "Species evolve through natural selection", "", "", "", List.of("origin"),
                    List.of(), BiomlBlock.BlockMeta.NONE);
            var b = new BiomlBlock.Cognitive("belief", "evolution-by-selection",
                    "Species evolve via natural selection", "", "", "", List.of("notebook-b"),
                    List.of(), BiomlBlock.BlockMeta.NONE);

            var result = BiomlMerger.mergeCognitives(a, b, "natural-selection");

            assertEquals(2, result.canonical().sources().size());
            assertTrue(result.canonical().sources().contains("origin"));
            assertTrue(result.canonical().sources().contains("notebook-b"));
        }

        @Test
        void supersessionAnchorsUseKindPrefix() {
            var a = cognitive("belief", "natural-selection", "content a");
            var b = cognitive("belief", "evolution-by-selection", "content b");

            var result = BiomlMerger.mergeCognitives(a, b, "natural-selection");

            assertEquals(List.of("belief:evolution-by-selection"), result.canonical().meta().replaces());
            assertEquals("belief:natural-selection", result.superseded().meta().supersededBy());
        }

        @Test
        void canonicalContentPreferred() {
            var a = cognitive("belief", "natural-selection", "Species evolve through natural selection");
            var b = cognitive("belief", "evolution-by-selection", "Species evolve via natural selection");

            var result = BiomlMerger.mergeCognitives(a, b, "natural-selection");

            assertEquals("Species evolve through natural selection", result.canonical().content());
        }

        @Test
        void emptyCanonicalContentFallsBackToOther() {
            var a = cognitive("belief", "natural-selection", "");
            var b = cognitive("belief", "evolution-by-selection", "Species evolve via natural selection");

            var result = BiomlMerger.mergeCognitives(a, b, "natural-selection");

            assertEquals("Species evolve via natural selection", result.canonical().content());
        }
    }

    @Nested
    class ThemeMerge {

        @Test
        void canonicalGetsUnionOfManifestsIn() {
            var a = new BiomlBlock.Theme("wound", "self-doubt", "", "Persistent questioning",
                    List.of("event:argument"), List.of(), "", List.of(), BiomlBlock.BlockMeta.NONE);
            var b = new BiomlBlock.Theme("wound", "self-questioning", "", "Persistent self-questioning",
                    List.of("event:criticism"), List.of(), "", List.of(), BiomlBlock.BlockMeta.NONE);

            var result = BiomlMerger.mergeThemes(a, b, "self-doubt");

            assertEquals(2, result.canonical().manifestsIn().size());
            assertTrue(result.canonical().manifestsIn().contains("event:argument"));
            assertTrue(result.canonical().manifestsIn().contains("event:criticism"));
        }

        @Test
        void canonicalGetsUnionOfRelates() {
            var a = new BiomlBlock.Theme("wound", "self-doubt", "", "",
                    List.of(), List.of("theme:isolation"), "", List.of(), BiomlBlock.BlockMeta.NONE);
            var b = new BiomlBlock.Theme("wound", "self-questioning", "", "",
                    List.of(), List.of("theme:anxiety"), "", List.of(), BiomlBlock.BlockMeta.NONE);

            var result = BiomlMerger.mergeThemes(a, b, "self-doubt");

            assertEquals(2, result.canonical().relates().size());
            assertTrue(result.canonical().relates().contains("theme:isolation"));
            assertTrue(result.canonical().relates().contains("theme:anxiety"));
        }

        @Test
        void supersessionAnchorsUseKindPrefix() {
            var a = theme("wound", "self-doubt", "Persistent questioning");
            var b = theme("wound", "self-questioning", "Persistent self-questioning");

            var result = BiomlMerger.mergeThemes(a, b, "self-doubt");

            assertEquals(List.of("wound:self-questioning"), result.canonical().meta().replaces());
            assertEquals("wound:self-doubt", result.superseded().meta().supersededBy());
        }

        @Test
        void psychBlocksFromBothAreCombined() {
            var psychA = new BiomlBlock.Psych(List.of("inadequacy"), List.of(), List.of(),
                    List.of(), List.of(), List.of(), null);
            var psychB = new BiomlBlock.Psych(List.of("anxiety"), List.of(), List.of(),
                    List.of(), List.of(), List.of(), null);
            var a = new BiomlBlock.Theme("wound", "self-doubt", "", "desc",
                    List.of(), List.of(), "", List.of(psychA), BiomlBlock.BlockMeta.NONE);
            var b = new BiomlBlock.Theme("wound", "self-questioning", "", "desc",
                    List.of(), List.of(), "", List.of(psychB), BiomlBlock.BlockMeta.NONE);

            var result = BiomlMerger.mergeThemes(a, b, "self-doubt");

            assertEquals(2, result.canonical().psychBlocks().size());
        }
    }

    @Nested
    class BlockRef {

        @Test
        void eventRef() {
            assertEquals("event:slavery-argument",
                    BiomlMerger.blockRef(event("slavery-argument", "1833", List.of())));
        }

        @Test
        void entityRef() {
            assertEquals("entity:darwin",
                    BiomlMerger.blockRef(entity("darwin", "Charles Darwin", List.of())));
        }

        @Test
        void cognitiveRefUsesKind() {
            assertEquals("belief:natural-selection",
                    BiomlMerger.blockRef(cognitive("belief", "natural-selection", "content")));
        }

        @Test
        void themeRefUsesKind() {
            assertEquals("wound:self-doubt",
                    BiomlMerger.blockRef(theme("wound", "self-doubt", "desc")));
        }
    }

    @Nested
    class ApplyMerges {

        @Test
        void entityMergeUpdatesDocumentEntities() {
            var a = entity("darwin", "Charles Darwin", List.of());
            var b = entity("charles-darwin", "Charles Darwin", List.of());
            var doc = docWith(List.of(a, b), List.of(), List.of(), List.of());

            var merge = BiomlMerger.mergeEntities(a, b, "darwin");
            var result = BiomlMerger.applyMerges(doc, List.of(merge));

            assertEquals(2, result.entities().size());
            assertNull(result.entities().get(0).meta().supersededBy());
            assertEquals(List.of("entity:charles-darwin"), result.entities().get(0).meta().replaces());
            assertEquals("entity:darwin", result.entities().get(1).meta().supersededBy());
        }

        @Test
        void eventMergeUpdatesNestedEventsInPeriods() {
            var e1 = event("slavery-argument", "1833", List.of("darwin", "fitzroy"));
            var e2 = event("slavery-dispute", "1833", List.of("darwin"));
            var period = new BiomlBlock.Period("bahia", "1833", null, "", List.of(),
                    List.of(e1, e2), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
            var doc = docWith(List.of(), List.of(period), List.of(), List.of());

            var merge = BiomlMerger.mergeEvents(e1, e2, "slavery-argument");
            var result = BiomlMerger.applyMerges(doc, List.of(merge));

            var events = result.periods().getFirst().events();
            assertEquals(2, events.size());
            assertEquals(List.of("event:slavery-dispute"), events.get(0).meta().replaces());
            assertEquals("event:slavery-argument", events.get(1).meta().supersededBy());
        }

        @Test
        void eventMergeUpdatesEventsInEntityPeriods() {
            var e1 = event("slavery-argument", "1833", List.of("darwin"));
            var e2 = event("slavery-dispute", "1833", List.of("darwin"));
            var period = new BiomlBlock.Period("bahia", "1833", null, "", List.of(),
                    List.of(e1, e2), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
            var entity = new BiomlBlock.Entity("darwin", "", "Charles Darwin", List.of(), "", List.of(),
                    List.of(period), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
            var doc = docWith(List.of(entity), List.of(), List.of(), List.of());

            var merge = BiomlMerger.mergeEvents(e1, e2, "slavery-argument");
            var result = BiomlMerger.applyMerges(doc, List.of(merge));

            var events = result.entities().getFirst().periods().getFirst().events();
            assertEquals("event:slavery-argument", events.get(1).meta().supersededBy());
        }

        @Test
        void cognitiveMergeUpdatesDocument() {
            var a = cognitive("belief", "natural-selection", "Species evolve through natural selection");
            var b = cognitive("belief", "evolution-by-selection", "Species evolve via natural selection");
            var doc = docWith(List.of(), List.of(), List.of(a, b), List.of());

            var merge = BiomlMerger.mergeCognitives(a, b, "natural-selection");
            var result = BiomlMerger.applyMerges(doc, List.of(merge));

            assertEquals(2, result.cognitiveEntries().size());
            assertEquals(List.of("belief:evolution-by-selection"),
                    result.cognitiveEntries().get(0).meta().replaces());
            assertEquals("belief:natural-selection",
                    result.cognitiveEntries().get(1).meta().supersededBy());
        }

        @Test
        void themeMergeUpdatesDocument() {
            var a = theme("wound", "self-doubt", "Persistent questioning");
            var b = theme("wound", "self-questioning", "Persistent self-questioning");
            var doc = docWith(List.of(), List.of(), List.of(), List.of(a, b));

            var merge = BiomlMerger.mergeThemes(a, b, "self-doubt");
            var result = BiomlMerger.applyMerges(doc, List.of(merge));

            assertEquals(2, result.themes().size());
            assertEquals(List.of("wound:self-questioning"),
                    result.themes().get(0).meta().replaces());
            assertEquals("wound:self-doubt",
                    result.themes().get(1).meta().supersededBy());
        }

        @Test
        void noMergesReturnsOriginalDocument() {
            var entity = entity("darwin", "Charles Darwin", List.of());
            var doc = docWith(List.of(entity), List.of(), List.of(), List.of());

            var result = BiomlMerger.applyMerges(doc, List.of());

            assertEquals(doc, result);
        }

        @Test
        void eventMergeInSubPeriodUpdates() {
            var e1 = event("slavery-argument", "1833", List.of("darwin"));
            var e2 = event("slavery-dispute", "1833", List.of("darwin"));
            var subPeriod = new BiomlBlock.Period("bahia-stay", "1833", null, "", List.of(),
                    List.of(e1, e2), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
            var period = new BiomlBlock.Period("bahia", "1832-1834", null, "", List.of(subPeriod),
                    List.of(), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
            var doc = docWith(List.of(), List.of(period), List.of(), List.of());

            var merge = BiomlMerger.mergeEvents(e1, e2, "slavery-argument");
            var result = BiomlMerger.applyMerges(doc, List.of(merge));

            var events = result.periods().getFirst().subPeriods().getFirst().events();
            assertEquals("event:slavery-argument", events.get(1).meta().supersededBy());
        }

        private BiomlDocument docWith(List<BiomlBlock.Entity> entities, List<BiomlBlock.Period> periods,
                                       List<BiomlBlock.Cognitive> cognitives, List<BiomlBlock.Theme> themes) {
            return new BiomlDocument(
                    new BiomlDocument.Header(1, "test", "Test", List.of("test-source"), null),
                    entities, periods, cognitives, themes, null);
        }
    }

    // --- helpers ---

    private static BiomlBlock.Event event(String id, String when, List<String> participantRefs) {
        var participants = participantRefs.stream()
                .map(ref -> new BiomlBlock.Participant(ref, "", List.of()))
                .toList();
        return new BiomlBlock.Event(id, when, "", "", "", "", List.of(), participants,
                List.of(), null, BiomlBlock.BlockMeta.NONE);
    }

    private static BiomlBlock.Participant participant(String entityRef) {
        return new BiomlBlock.Participant(entityRef, "", List.of());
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
