package io.casehub.neocortex.generation.bioml;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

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
        String bioml = loadFixture("sulivan-minimal.bioml");
        BiomlDocument doc = BiomlParser.parse(bioml);

        assertEquals(1, doc.entities().size());
        var sulivan = doc.entities().getFirst();
        assertEquals("sulivan", sulivan.id());
        assertEquals("person", sulivan.type());
        assertEquals("Bartholomew James Sulivan", sulivan.canonical());
        assertEquals(2, sulivan.aliases().size());
        assertEquals("stated", sulivan.confidence());
    }

    @Test
    void parsesPeriodWithinEntity() throws Exception {
        String bioml = loadFixture("sulivan-minimal.bioml");
        BiomlDocument doc = BiomlParser.parse(bioml);

        var sulivan = doc.entities().getFirst();
        assertEquals(1, sulivan.periods().size());
        var period = sulivan.periods().getFirst();
        assertEquals("beagle-voyage", period.id());
        assertEquals("1831-1836", period.dateRange());
    }

    @Test
    void parsesRelationshipsInPeriod() throws Exception {
        String bioml = loadFixture("sulivan-minimal.bioml");
        BiomlDocument doc = BiomlParser.parse(bioml);

        var period = doc.entities().getFirst().periods().getFirst();
        assertEquals(2, period.relationships().size());
        assertEquals("friend-of", period.relationships().get(0).type());
        assertEquals("darwin", period.relationships().get(0).target());
    }

    @Test
    void parsesPsychWithComputed() throws Exception {
        String bioml = loadFixture("sulivan-minimal.bioml");
        BiomlDocument doc = BiomlParser.parse(bioml);

        var period = doc.entities().getFirst().periods().getFirst();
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

    private String loadFixture(String name) throws Exception {
        return Files.readString(Path.of("src/test/resources/bioml/" + name));
    }
}
