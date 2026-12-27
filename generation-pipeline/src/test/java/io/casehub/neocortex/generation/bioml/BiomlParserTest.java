package io.casehub.neocortex.generation.bioml;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BiomlParserTest {

    @Test
    void parsesHeader() throws Exception {
        String bioml = loadFixture("sulivan-minimal.bioml");
        BiomlDocument doc = BiomlParser.parse(bioml);

        assertEquals(1, doc.header().version());
        assertEquals("charles-darwin", doc.header().subject());
        assertEquals("Charles Robert Darwin", doc.header().subjectName());
        assertEquals(2, doc.header().sources().size());
    }

    @Test
    void parsesEntity() throws Exception {
        String        bioml = loadFixture("sulivan-minimal.bioml");
        BiomlDocument doc   = BiomlParser.parse(bioml);

        assertEquals(2, doc.entities().size());
        var sulivan = doc.entities().get(1);
        assertEquals("sulivan", sulivan.id());
        assertEquals("person", sulivan.type());
        assertEquals("Bartholomew James Sulivan", sulivan.canonical());
        assertEquals(2, sulivan.aliases().size());
        assertEquals("stated", sulivan.confidence());
    }

    @Test
    void parsesPeriodWithinEntity() throws Exception {
        String        bioml = loadFixture("sulivan-minimal.bioml");
        BiomlDocument doc   = BiomlParser.parse(bioml);

        var sulivan = doc.entities().get(1);
        assertEquals(1, sulivan.periods().size());
        var period = sulivan.periods().getFirst();
        assertEquals("beagle-voyage", period.id());
        assertEquals("1831-1836", period.dateRange());
    }

    @Test
    void parsesRelationshipsInPeriod() throws Exception {
        String        bioml = loadFixture("sulivan-minimal.bioml");
        BiomlDocument doc   = BiomlParser.parse(bioml);

        var period = doc.entities().get(1).periods().getFirst();
        assertEquals(2, period.relationships().size());
        assertEquals("friend-of", period.relationships().get(0).type());
        assertEquals("darwin", period.relationships().get(0).target());
    }

    @Test
    void parsesPsychWithComputed() throws Exception {
        String        bioml = loadFixture("sulivan-minimal.bioml");
        BiomlDocument doc   = BiomlParser.parse(bioml);

        var period = doc.entities().get(1).periods().getFirst();
        assertEquals(1, period.psychBlocks().size());
        var psych = period.psychBlocks().getFirst();
        assertTrue(psych.felt().contains("respected"));
        assertTrue(psych.patterns().contains("secure-attachment"));
        assertNotNull(psych.computed());
        assertEquals(0.7, psych.computed().appraisal().get("conduciveness"));
        assertEquals("declared", psych.computed().evidenceWeight());
    }

    @Test
    void parsesTopLevelPeriodWithEvents() throws Exception {
        String bioml = loadFixture("sulivan-minimal.bioml");
        BiomlDocument doc = BiomlParser.parse(bioml);

        assertEquals(1, doc.periods().size());
        var period = doc.periods().getFirst();
        assertEquals("beagle-south-america", period.id());
        assertEquals(1, period.events().size());
    }

    @Test
    void parsesEventWithParticipants() throws Exception {
        String bioml = loadFixture("sulivan-minimal.bioml");
        BiomlDocument doc = BiomlParser.parse(bioml);

        var event = doc.periods().getFirst().events().getFirst();
        assertEquals("slavery-argument", event.id());
        assertEquals("1833", event.when());
        assertEquals("bahia", event.where());
        assertTrue(event.description().contains("FitzRoy"));
        assertEquals(2, event.participants().size());
        assertEquals("darwin", event.participants().get(0).entityRef());
        assertEquals("challenger", event.participants().get(0).role());
    }

    @Test
    void parsesMultiLineDescription() throws Exception {
        String bioml = loadFixture("sulivan-minimal.bioml");
        BiomlDocument doc = BiomlParser.parse(bioml);

        var event = doc.periods().getFirst().events().getFirst();
        assertTrue(event.description().contains("Darwin challenged"));
        assertTrue(event.description().contains("Apologised within hours"));
    }

    @Test
    void parsesComputedWithoutColons() {
        String bioml = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source
                
                @entity test-entity
                  type: person
                  canonical: "Test Entity"
                  confidence: stated
                  source: test-source
                
                  @period test-period (1800-1900)
                    psych
                      felt: awe, excitement
                      computed
                        appraisal valence=0.8 control=0.5
                        emotion awe(0.9) excitement(0.7)
                        caps-input openness=high
                        evidence-weight high
                """;
        BiomlDocument doc = BiomlParser.parse(bioml);
        var entity = doc.entities().getFirst();
        var psych = entity.periods().getFirst().psychBlocks().getFirst();
        assertNotNull(psych.computed());
        assertEquals(0.8, psych.computed().appraisal().get("valence"));
        assertEquals(0.9, psych.computed().emotions().get("awe"));
        assertTrue(psych.computed().capsInputs().contains("openness=high"));
        assertEquals("high", psych.computed().evidenceWeight());
    }

    @Test
    void parsesHeaderLayer() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                         layer: 2
                       
                       @entity test-entity
                         type: person
                         canonical: "Test Entity"
                         confidence: stated
                       """;
        BiomlDocument doc = BiomlParser.parse(bioml);
        assertEquals(2, doc.header().layer());
    }

    @Test
    void parsesHeaderWithoutLayerDefaultsToNull() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @entity test-entity
                         type: person
                         canonical: "Test Entity"
                         confidence: stated
                       """;
        BiomlDocument doc = BiomlParser.parse(bioml);
        assertNull(doc.header().layer());
    }

    @Test
    void parsesLayerOnEntity() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @entity darwin
                         type: person
                         canonical: "Charles Darwin"
                         confidence: stated
                         layer: 1
                       """;
        BiomlDocument doc = BiomlParser.parse(bioml);
        assertEquals(1, doc.entities().getFirst().meta().layer());
    }

    @Test
    void parsesSupersessionOnEntity() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @entity darwin
                         type: person
                         canonical: "Charles Darwin"
                         confidence: stated
                         layer: 0
                         superseded-by: entity:darwin-consolidated
                       
                       @entity darwin-consolidated
                         type: person
                         canonical: "Charles Darwin"
                         confidence: stated
                         layer: 1
                         replaces: entity:darwin
                       """;
        BiomlDocument doc = BiomlParser.parse(bioml);

        var original = doc.entities().get(0);
        assertEquals(0, original.meta().layer());
        assertEquals("entity:darwin-consolidated", original.meta().supersededBy());

        var consolidated = doc.entities().get(1);
        assertEquals(1, consolidated.meta().layer());
        assertEquals(List.of("entity:darwin"), consolidated.meta().replaces());
    }

    @Test
    void parsesLayerOnEvent() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @period p1 (1800-1900)
                         @event some-event
                           when: 1833
                           confidence: stated
                           layer: 2
                       """;
        BiomlDocument doc = BiomlParser.parse(bioml);
        assertEquals(2, doc.periods().getFirst().events().getFirst().meta().layer());
    }

    @Test
    void parsesLayerOnCognitive() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @belief natural-selection
                         content: "Species evolve through natural selection"
                         holder: darwin
                         layer: 1
                         superseded-by: belief:natural-selection-v2
                       """;
        BiomlDocument doc    = BiomlParser.parse(bioml);
        var           belief = doc.cognitiveEntries().getFirst();
        assertEquals(1, belief.meta().layer());
        assertEquals("belief:natural-selection-v2", belief.meta().supersededBy());
    }

    @Test
    void rejectsDuplicateBlockIdsWithinType() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @entity darwin
                         type: person
                         canonical: "Charles Darwin"
                       
                       @entity darwin
                         type: person
                         canonical: "Darwin duplicate"
                       """;
        var ex = assertThrows(BiomlParseException.class, () -> BiomlParser.parse(bioml));
        assertTrue(ex.getMessage().contains("darwin"));
    }

    @Test
    void allowsSameNameAcrossDifferentTypes() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @entity bahia-arrival
                         type: place
                         canonical: "Bahia"
                       
                       @period bahia-arrival (1832)
                       """;
        BiomlDocument doc = BiomlParser.parse(bioml);
        assertEquals(1, doc.entities().size());
        assertEquals(1, doc.periods().size());
    }

    @Test
    void blockWithoutMetaFieldsHasEmptyMeta() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @entity darwin
                         type: person
                         canonical: "Charles Darwin"
                         confidence: stated
                       """;
        BiomlDocument doc    = BiomlParser.parse(bioml);
        var           entity = doc.entities().getFirst();
        assertNull(entity.meta().layer());
        assertNull(entity.meta().supersededBy());
        assertTrue(entity.meta().replaces().isEmpty());
    }

    @Test
    void parsesThemeBlock() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @theme intellectual-courage
                         type: drive
                         description: Pattern of choosing truth over social comfort
                         manifests-in: event:slavery-argument, event:publication-delay
                         relates: entity:darwin, entity:fitzroy
                         evidence-weight: strong
                       """;
        BiomlDocument doc = BiomlParser.parse(bioml);
        assertEquals(1, doc.themes().size());
        var theme = doc.themes().getFirst();
        assertEquals("theme", theme.kind());
        assertEquals("intellectual-courage", theme.id());
        assertEquals("drive", theme.themeType());
        assertEquals("Pattern of choosing truth over social comfort", theme.description());
        assertEquals(List.of("event:slavery-argument", "event:publication-delay"), theme.manifestsIn());
        assertEquals(List.of("entity:darwin", "entity:fitzroy"), theme.relates());
        assertEquals("strong", theme.evidenceWeight());
    }

    @Test
    void parsesWoundBlock() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @wound self-doubt
                         description: Persistent questioning of own abilities
                         manifests-in: event:illness-period
                         evidence-weight: moderate
                       """;
        BiomlDocument doc = BiomlParser.parse(bioml);
        assertEquals(1, doc.themes().size());
        var wound = doc.themes().getFirst();
        assertEquals("wound", wound.kind());
        assertEquals("self-doubt", wound.id());
    }

    @Test
    void parsesTensionDriveMuseBlocks() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @tension faith-vs-science
                         description: Conflict between religious belief and scientific evidence
                       
                       @drive truth-seeking
                         description: Compulsion to follow evidence wherever it leads
                       
                       @muse natural-world
                         description: Endless fascination with natural phenomena
                       """;
        BiomlDocument doc = BiomlParser.parse(bioml);
        assertEquals(3, doc.themes().size());
        assertEquals("tension", doc.themes().get(0).kind());
        assertEquals("faith-vs-science", doc.themes().get(0).id());
        assertEquals("drive", doc.themes().get(1).kind());
        assertEquals("truth-seeking", doc.themes().get(1).id());
        assertEquals("muse", doc.themes().get(2).kind());
        assertEquals("natural-world", doc.themes().get(2).id());
    }

    @Test
    void parsesThemeWithPsychSubBlock() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @theme intellectual-courage
                         type: drive
                         description: Pattern of choosing truth over social comfort
                         psych
                           felt: determination, anxiety
                           pattern: conflict-override
                       """;
        BiomlDocument doc   = BiomlParser.parse(bioml);
        var           theme = doc.themes().getFirst();
        assertEquals(1, theme.psychBlocks().size());
        assertTrue(theme.psychBlocks().getFirst().felt().contains("determination"));
    }

    @Test
    void themeBlocksCarryBlockMeta() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @theme courage
                         type: drive
                         description: Courage pattern
                         layer: 1
                         superseded-by: theme:courage-v2
                       """;
        BiomlDocument doc   = BiomlParser.parse(bioml);
        var           theme = doc.themes().getFirst();
        assertEquals(1, theme.meta().layer());
        assertEquals("theme:courage-v2", theme.meta().supersededBy());
    }

    @Test
    void rejectsDuplicateThemeBlockIds() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @theme courage
                         type: drive
                         description: First
                       
                       @theme courage
                         type: drive
                         description: Duplicate
                       """;
        var ex = assertThrows(BiomlParseException.class, () -> BiomlParser.parse(bioml));
        assertTrue(ex.getMessage().contains("courage"));
    }

    @Test
    void multiLineDescriptionNotTruncatedByKnownKeyInProse() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @period p1 (1800-1900)
                         @event prose-test
                           when: 1833
                           confidence: stated
                           description:
                             source: the autobiography records his fury.
                             where: bahia is where it happened.
                           source: beagle-diary
                       """;
        BiomlDocument doc   = BiomlParser.parse(bioml);
        var           event = doc.periods().getFirst().events().getFirst();
        assertTrue(event.description().contains("source: the autobiography records his fury"),
                   "Prose line starting with known key at continuation depth should not truncate");
        assertTrue(event.description().contains("where: bahia is where it happened"),
                   "Second prose line with known key should also be preserved");
        assertEquals("beagle-diary", event.source());
    }

    @Test
    void multiLineTerminatesAtSiblingKey() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @period p1 (1800-1900)
                         @event sibling-test
                           description:
                             First line of description
                             Second line of description
                           when: 1833
                           confidence: stated
                       """;
        BiomlDocument doc   = BiomlParser.parse(bioml);
        var           event = doc.periods().getFirst().events().getFirst();
        assertTrue(event.description().contains("First line"));
        assertTrue(event.description().contains("Second line"));
        assertEquals("1833", event.when());
    }


    @Test
    void multiLineDescriptionWithInlineStart() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @period p1 (1800-1900)
                         @event slavery-confrontation-with-fitzroy
                           when: 1833
                           confidence: stated
                           description: Darwin and FitzRoy had their most explosive argument over
                             slavery. FitzRoy cited a slave-owner who had asked his slaves whether
                             they wished to be free.
                           source: beagle-diary
                       """;
        BiomlDocument doc   = BiomlParser.parse(bioml);
        var           event = doc.periods().getFirst().events().getFirst();
        assertTrue(event.description().contains("Darwin and FitzRoy"),
                   "First line after colon should be captured");
        assertTrue(event.description().contains("slavery"),
                   "Continuation lines should be captured");
        assertTrue(event.description().contains("wished to be free"),
                   "All continuation lines should be captured");
        assertEquals("beagle-diary", event.source(),
                     "Sibling key after multi-line block should still parse");
    }

    @Test
    void singleLineDescriptionStillWorks() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @period p1 (1800-1900)
                         @event simple-event
                           when: 1833
                           description: A simple one-line description
                           source: beagle-diary
                       """;
        BiomlDocument doc   = BiomlParser.parse(bioml);
        var           event = doc.periods().getFirst().events().getFirst();
        assertEquals("A simple one-line description", event.description());
        assertEquals("beagle-diary", event.source());
    }


    @Test
    void validateCompleteDocument() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @entity darwin
                         type: person
                         canonical: "Charles Darwin"
                       """;
        var result = BiomlParser.validate(bioml);
        assertTrue(result.valid());
        assertTrue(result.unclosedBlocks().isEmpty());
    }

    @Test
    void validateDetectsTruncationMidEvent() {
        // No trailing newline — simulates LLM output cut off mid-event
        String bioml  = "@bioml\n  version: 1\n  subject: test\n  subject-name: \"Test\"\n  sources: test-source\n\n@entity darwin\n  type: person\n  @period early-life\n    @event childhood\n      when: 1820\n      description:\n        Darwin showed early int";
        var    result = BiomlParser.validate(bioml);
        assertFalse(result.valid());
        assertTrue(result.unclosedBlocks().stream().anyMatch(b -> b.type().equals("event")));
        assertNotNull(result.truncatedAtLine());
    }

    @Test
    void validateDetectsTruncationMidParticipant() {
        String bioml  = "@bioml\n  version: 1\n  subject: test\n  subject-name: \"Test\"\n  sources: test-source\n\n@period p1 (1800-1900)\n  @event slavery-argument\n    when: 1833\n    @participant darwin\n      role: challenger\n      psych\n        felt: outraged";
        var    result = BiomlParser.validate(bioml);
        assertFalse(result.valid());
        var types = result.unclosedBlocks().stream().map(BiomlParser.UnclosedBlock::type).toList();
        assertTrue(types.contains("event"), "Should report unclosed event");
        assertTrue(types.contains("participant"), "Should report unclosed participant");
    }


    private String loadFixture(String name) throws Exception {
        return Files.readString(Path.of("src/test/resources/bioml/" + name));
    }
}
