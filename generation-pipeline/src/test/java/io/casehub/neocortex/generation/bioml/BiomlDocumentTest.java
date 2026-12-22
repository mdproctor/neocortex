package io.casehub.neocortex.generation.bioml;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BiomlDocumentTest {

    @Test
    void documentHoldsHeaderAndEntities() {
        var header = new BiomlDocument.Header(1, "charles-darwin",
                                              "Charles Robert Darwin", List.of("darwin-autobiography"), null);
        var entity = new BiomlBlock.Entity("sulivan", "person",
                                           "Bartholomew James Sulivan",
                                           List.of("Sulivan", "B.J. Sulivan"),
                                           "stated", List.of("beagle-diary"),
                                           List.of(), List.of(), List.of(), BiomlBlock.BlockMeta.NONE);
        var doc = new BiomlDocument(header, List.of(entity),
                                    List.of(), List.of(), List.of(), null);

        assertEquals("charles-darwin", doc.header().subject());
        assertEquals(1, doc.entities().size());
        assertEquals("sulivan", doc.entities().getFirst().id());
        assertEquals("person", doc.entities().getFirst().type());
    }

    @Test
    void entityHoldsPeriodsAndRelationships() {
        var rel = new BiomlBlock.Relationship("friend-of", "darwin", Map.of());
        var psych = new BiomlBlock.Psych(
                List.of("respected", "relaxed"),
                List.of("secure-attachment"),
                List.of("practical-competence → mutual-respect"),
                List.of("candid", "unguarded"),
                List.of(), List.of("shared-physical-work"),
                null);
        var period = new BiomlBlock.Period("beagle-voyage", "1831-1836", null,
                                           "Five-year circumnavigation",
                                           List.of(), List.of(), List.of(rel), List.of(psych),
                                           BiomlBlock.BlockMeta.NONE);
        var entity = new BiomlBlock.Entity("sulivan", "person",
                                           "Bartholomew James Sulivan",
                                           List.of("Sulivan"), "stated", List.of("beagle-diary"),
                                           List.of(period), List.of(), List.of(),
                                           BiomlBlock.BlockMeta.NONE);

        assertEquals(1, entity.periods().size());
        assertEquals("beagle-voyage", entity.periods().getFirst().id());
        assertEquals(1, entity.periods().getFirst().relationships().size());
        assertEquals("friend-of",
                     entity.periods().getFirst().relationships().getFirst().type());
    }

    @Test
    void eventHoldsParticipantsWithPsych() {
        var psych = new BiomlBlock.Psych(
                List.of("outraged", "morally-certain"),
                List.of("conflict-avoidance-override"),
                List.of("moral-conviction → rare-confrontation"),
                List.of(), List.of(), List.of("witnessing-human-cruelty"),
                null);
        var participant = new BiomlBlock.Participant("darwin",
                                                     "challenger", List.of(psych));
        var event = new BiomlBlock.Event("slavery-argument", "1833",
                                         "bahia", "darwin-autobiography", "stated",
                                         "Darwin challenged FitzRoy's defence of slavery.",
                                         List.of("wedgwood-abolitionism"),
                                         List.of(participant), List.of("darwin(conflict-avoidant)"),
                                         null, BiomlBlock.BlockMeta.NONE);

        assertEquals("slavery-argument", event.id());
        assertEquals(1, event.participants().size());
        assertEquals("darwin", event.participants().getFirst().entityRef());
        assertEquals("challenger", event.participants().getFirst().role());
    }

    @Test
    void psychHoldsComputedOverlay() {
        var computed = new BiomlBlock.Computed(
                Map.of("conduciveness", 0.7, "control", 0.6),
                Map.of("admiration", 0.6, "liking", 0.7),
                List.of("low-threat", "social-reward"),
                "declared");
        var psych = new BiomlBlock.Psych(
                List.of("respected"), List.of("secure-attachment"),
                List.of(), List.of(), List.of(), List.of(),
                computed);

        assertNotNull(psych.computed());
        assertEquals(0.7, psych.computed().appraisal().get("conduciveness"));
        assertEquals("declared", psych.computed().evidenceWeight());
    }

    @Test
    void headerHoldsLayer() {
        var header = new BiomlDocument.Header(1, "charles-darwin",
                                              "Charles Robert Darwin", List.of("darwin-autobiography"), 2);
        assertEquals(2, header.layer());
    }

    @Test
    void entityHoldsBlockMeta() {
        var meta = new BiomlBlock.BlockMeta(1, "entity:darwin-v2", List.of("entity:darwin-seed"));
        var entity = new BiomlBlock.Entity("darwin", "person", "Charles Darwin",
                                           List.of(), "stated", List.of(), List.of(), List.of(), List.of(), meta);
        assertEquals(1, entity.meta().layer());
        assertEquals("entity:darwin-v2", entity.meta().supersededBy());
        assertEquals(List.of("entity:darwin-seed"), entity.meta().replaces());
    }

    @Test
    void subBlocksReturnEmptyMeta() {
        var psych = new BiomlBlock.Psych(List.of(), List.of(), List.of(),
                                         List.of(), List.of(), List.of(), null);
        assertNull(psych.meta().layer());
        assertNull(psych.meta().supersededBy());
        assertTrue(psych.meta().replaces().isEmpty());
    }
}
