package io.casehub.neocortex.generation;

import io.casehub.neocortex.generation.bioml.BiomlParser;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SituationBriefAssemblerTest {

    @Test
    void assemblesBriefFromDarwinBioml() throws Exception {
        Path biomlPath = Path.of("").toAbsolutePath().getParent()
                .resolve("biographies/darwin/darwin-cognitive.bioml");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.exists(biomlPath),
                "Darwin BioML fixture not found");

        var doc = BiomlParser.parse(Files.readString(biomlPath));
        var brief = SituationBriefAssembler.assemble(doc, "slavery-confrontation-with-fitzroy");

        assertEquals("slavery-confrontation-with-fitzroy", brief.eventId());
        assertNotNull(brief.eventDescription());
        assertTrue(brief.eventDescription().contains("explosive argument"),
                   "Event description should contain first-line content");
        assertEquals("1832-03", brief.when());
        assertFalse(brief.participants().isEmpty(),
                    "Should have at least one participant");

        var darwinParticipant = brief.participants().stream()
                .filter(p -> p.entityName().toLowerCase().contains("darwin"))
                .findFirst();
        assertTrue(darwinParticipant.isPresent(), "Darwin should be a participant");
        assertNotNull(darwinParticipant.get().role());
    }

    @Test
    void renderedBriefContainsGoldenPattern() throws Exception {
        Path biomlPath = Path.of("").toAbsolutePath().getParent()
                .resolve("biographies/darwin/darwin-cognitive.bioml");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.exists(biomlPath),
                "Darwin BioML fixture not found");

        var doc = BiomlParser.parse(Files.readString(biomlPath));
        var brief = SituationBriefAssembler.assemble(doc, "slavery-confrontation-with-fitzroy");
        String rendered = brief.render();

        assertTrue(rendered.contains("## Situation:"), "Should have situation header");
        assertTrue(rendered.contains("**What happened:**"), "Should have what happened");
        assertTrue(rendered.contains("**Participants:**"), "Should have participants");
        assertTrue(rendered.toLowerCase().contains("darwin"), "Should mention Darwin");
    }

    @Test
    void throwsOnUnknownEvent() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: darwin
                         subject-name: "Charles Darwin"
                         sources: test

                       @period voyage (1831-1836)
                         @event beagle-departure
                           when: 1831-12-27
                           confidence: stated
                           description: HMS Beagle departed Plymouth.
                       """;
        var doc = BiomlParser.parse(bioml);
        assertThrows(IllegalArgumentException.class,
                () -> SituationBriefAssembler.assemble(doc, "nonexistent-event"));
    }

    @Test
    void assemblesMinimalBriefFromInlineBioml() {
        String bioml = """
                       @bioml
                         version: 1
                         subject: darwin
                         subject-name: "Charles Darwin"
                         sources: test

                       @entity fitzroy
                         type: person
                         canonical: "Robert FitzRoy"
                         confidence: stated

                       @period voyage (1831-1836)
                         @event test-event
                           when: 1832
                           where: bahia-brazil
                           confidence: stated
                           description: A test event involving Darwin and FitzRoy.
                           relates: fitzroy

                           @participant fitzroy
                             role: captain
                       """;
        var doc = BiomlParser.parse(bioml);
        var brief = SituationBriefAssembler.assemble(doc, "test-event");

        assertEquals("Charles Darwin", brief.subjectName());
        assertEquals("test-event", brief.eventId());
        assertEquals("1832", brief.when());
        assertEquals("bahia-brazil", brief.where());
        assertEquals(1, brief.participants().size());
        assertEquals("Robert FitzRoy", brief.participants().getFirst().entityName());
        assertEquals("captain", brief.participants().getFirst().role());
        assertEquals(1, brief.relatedEntityNames().size());
        assertEquals("Robert FitzRoy", brief.relatedEntityNames().getFirst());
    }
}
