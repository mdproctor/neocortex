package io.casehub.neocortex.generation.bioml;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BiomlSchemaValidatorTest {

    @Test
    void knownKeysPassThroughUnchanged() {
        String input = """
                @bioml
                  version: 1
                  subject: charles-darwin
                  subject-name: "Charles Robert Darwin"
                  sources: beagle-diary

                @entity darwin
                  type: person
                  canonical: "Charles Darwin"
                  confidence: stated
                  source: beagle-diary
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertEquals(input, result.cleanedText());
        assertTrue(result.deviations().isEmpty());
    }

    @Test
    void unknownKeysStrippedAndRecorded() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @entity darwin
                  type: person
                  canonical: "Charles Darwin"
                  significance: very important
                  confidence: stated
                """;
        var result = BiomlSchemaValidator.validate(input);

        assertLineAbsent(result.cleanedText(), "significance");
        assertLinePresent(result.cleanedText(), "type: person");
        assertLinePresent(result.cleanedText(), "canonical: \"Charles Darwin\"");
        assertLinePresent(result.cleanedText(), "confidence: stated");

        assertEquals(1, result.deviations().size());
        var dev = result.deviations().getFirst();
        assertEquals("entity", dev.blockType());
        assertEquals("significance", dev.fieldName());
        assertEquals("very important", dev.value());
    }

    @Test
    void multipleUnknownKeysAllStripped() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @entity darwin
                  type: person
                  importance: high
                  canonical: "Charles Darwin"
                  emotional_weight: 0.9
                  confidence: stated
                """;
        var result = BiomlSchemaValidator.validate(input);

        assertLineAbsent(result.cleanedText(), "importance");
        assertLineAbsent(result.cleanedText(), "emotional_weight");
        assertEquals(2, result.deviations().size());
    }

    @Test
    void eventKnownKeysPassThrough() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @period p1 (1800-1900)
                  @event slavery-argument
                    when: 1833
                    where: bahia
                    source: beagle-diary
                    confidence: stated
                    relates: entity:fitzroy
                    expand: yes
                    grounds: beagle-diary
                    description: Darwin challenged FitzRoy
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().isEmpty());
    }

    @Test
    void unknownEventKeyStripped() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @period p1 (1800-1900)
                  @event slavery-argument
                    when: 1833
                    catalyst_for: event:publication-delay
                    confidence: stated
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertEquals(1, result.deviations().size());
        assertEquals("event", result.deviations().getFirst().blockType());
        assertEquals("catalyst_for", result.deviations().getFirst().fieldName());
    }

    @Test
    void cognitiveKnownKeysPassThrough() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @belief natural-selection
                  content: "Species evolve through natural selection"
                  holder: darwin
                  confidence: stated
                  evidence-weight: strong
                  source: origin-of-species
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().isEmpty());
    }

    @Test
    void themeKnownKeysPassThrough() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @theme intellectual-courage
                  type: drive
                  description: Choosing truth over social comfort
                  manifests-in: event:slavery-argument
                  relates: entity:darwin
                  evidence-weight: strong
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().isEmpty());
    }

    @Test
    void themeUnknownKeyStripped() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @wound self-doubt
                  description: Persistent questioning
                  severity: high
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertEquals(1, result.deviations().size());
        assertEquals("wound", result.deviations().getFirst().blockType());
        assertEquals("severity", result.deviations().getFirst().fieldName());
    }

    @Test
    void personalityPrefixKeysPassThrough() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @personality darwin
                  disposition-openness: high
                  attachment-style: secure
                  facet-assertiveness: 72
                  layer: 1
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().isEmpty());
    }

    @Test
    void personalityUnknownKeyStripped() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @personality darwin
                  disposition-openness: high
                  temperament: sanguine
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertEquals(1, result.deviations().size());
        assertEquals("personality", result.deviations().getFirst().blockType());
        assertEquals("temperament", result.deviations().getFirst().fieldName());
    }

    @Test
    void psychSubBlockPassesThrough() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @entity darwin
                  type: person
                  canonical: "Charles Darwin"
                  @period early-life (1809-1831)
                    psych
                      felt: curiosity, awe
                      pattern: exploration-drive
                      mechanism: cognitive-reappraisal
                      behavioral: specimen-collecting
                      contrast: anxiety-in-crowds
                      trigger: natural-phenomena
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().isEmpty());
    }

    @Test
    void psychUnknownKeyStripped() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @entity darwin
                  type: person
                  canonical: "Charles Darwin"
                  @period early-life (1809-1831)
                    psych
                      felt: curiosity
                      intensity: high
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertEquals(1, result.deviations().size());
        assertEquals("psych", result.deviations().getFirst().blockType());
        assertEquals("intensity", result.deviations().getFirst().fieldName());
    }

    @Test
    void computedSubBlockPassesThrough() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @entity darwin
                  type: person
                  canonical: "Charles Darwin"
                  @period early-life (1809-1831)
                    psych
                      felt: curiosity
                      computed
                        appraisal: valence=0.8 control=0.5
                        emotion: awe(0.9)
                        caps-input: openness=high
                        evidence-weight: strong
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().isEmpty());
    }

    @Test
    void relationshipsPassThrough() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @entity sulivan
                  type: person
                  canonical: "Bartholomew Sulivan"
                  @period beagle-voyage (1831-1836)
                    > friend-of darwin
                    > colleague-of fitzroy
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().isEmpty());
    }

    @Test
    void participantKnownKeysPassThrough() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @period p1 (1800-1900)
                  @event slavery-argument
                    when: 1833
                    @participant darwin
                      role: challenger
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().isEmpty());
    }

    @Test
    void multiLineDescriptionNotAffected() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @period p1 (1800-1900)
                  @event slavery-argument
                    when: 1833
                    description:
                      Darwin challenged FitzRoy over slavery.
                      significance: this was a turning point.
                    confidence: stated
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().isEmpty());
        assertLinePresent(result.cleanedText(), "significance: this was a turning point.");
    }

    @Test
    void fixScriptsTransformBeforeValidation() {
        var registry = new FixScriptRegistry();
        registry.register(FixScript.rename("catalyst_for", "relates"));

        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @period p1 (1800-1900)
                  @event slavery-argument
                    when: 1833
                    catalyst_for: event:publication-delay
                """;
        var result = BiomlSchemaValidator.validate(input, registry);

        assertTrue(result.deviations().isEmpty());
        assertLinePresent(result.cleanedText(), "relates: event:publication-delay");
        assertLineAbsent(result.cleanedText(), "catalyst_for");
    }

    @Test
    void fixScriptDropRemovesLine() {
        var registry = new FixScriptRegistry();
        registry.register(FixScript.drop("significance"));

        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @entity darwin
                  type: person
                  significance: very important
                  canonical: "Charles Darwin"
                """;
        var result = BiomlSchemaValidator.validate(input, registry);

        assertTrue(result.deviations().isEmpty());
        assertLineAbsent(result.cleanedText(), "significance");
        assertLinePresent(result.cleanedText(), "type: person");
        assertLinePresent(result.cleanedText(), "canonical: \"Charles Darwin\"");
    }

    @Test
    void deviationCatalogAccumulatesAcrossCalls() {
        var catalog = new DeviationCatalog();

        String input1 = """
                @bioml
                  version: 1
                  subject: darwin
                  subject-name: "Charles Darwin"
                  sources: test-source

                @entity darwin
                  type: person
                  significance: high
                """;
        var result1 = BiomlSchemaValidator.validate(input1);
        catalog.addAll(result1.deviations(), "darwin");

        String input2 = """
                @bioml
                  version: 1
                  subject: napoleon
                  subject-name: "Napoleon Bonaparte"
                  sources: test-source

                @entity napoleon
                  type: person
                  significance: very high
                """;
        var result2 = BiomlSchemaValidator.validate(input2);
        catalog.addAll(result2.deviations(), "napoleon");

        assertEquals(2, catalog.entries().size());
        assertEquals(2, catalog.byField("significance").size());
    }

    @Test
    void headerLayerPassesThrough() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source
                  layer: 2

                @entity darwin
                  type: person
                  canonical: "Charles Darwin"
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().isEmpty());
    }

    @Test
    void blockMetaKeysPassThroughOnAllBlocks() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @entity darwin
                  type: person
                  canonical: "Charles Darwin"
                  layer: 1
                  superseded-by: entity:darwin-v2
                  replaces: entity:darwin-v0
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().isEmpty());
    }

    @Test
    void unknownHeaderKeyStripped() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source
                  author: Claude

                @entity darwin
                  type: person
                  canonical: "Charles Darwin"
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertEquals(1, result.deviations().size());
        assertEquals("bioml", result.deviations().getFirst().blockType());
        assertEquals("author", result.deviations().getFirst().fieldName());
    }

    @Test
    void periodKnownKeysPassThrough() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @period beagle-voyage (1831-1836)
                  description: Five-year voyage of discovery
                  layer: 0
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().isEmpty());
    }

    @Test
    void periodRoleKeyPassesThrough() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @period beagle-voyage (1831-1836)
                  role: naturalist on HMS Beagle
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().isEmpty());
    }

    @Test
    void unknownBlockMarkerSkippedNotStripped() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @custom some-block
                  field: value
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertLinePresent(result.cleanedText(), "@custom some-block");
        assertLinePresent(result.cleanedText(), "field: value");
    }

    @Test
    void blankLinesPreserved() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @entity darwin
                  type: person
                  canonical: "Charles Darwin"
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertEquals(input, result.cleanedText());
    }

    @Test
    void deviationRecordsLineNumber() {
        String input = """
                @bioml
                  version: 1
                  subject: test
                  subject-name: "Test"
                  sources: test-source

                @entity darwin
                  type: person
                  significance: high
                  canonical: "Charles Darwin"
                """;
        var result = BiomlSchemaValidator.validate(input);
        assertEquals(1, result.deviations().size());
        assertEquals(9, result.deviations().getFirst().lineNumber());
    }


    @Test
    void ambivalentTensionKnownKeysPassThrough() {
        String input = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @tension publishing-ambivalence
                         subject: publishing
                         approach
                           description: Scientific ambition
                           pad: 0.7, 0.8, 0.5
                         avoidance
                           description: Fear of backlash
                           pad: -0.3, 0.6, -0.2
                       """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().isEmpty(),
                   "All ambivalent tension keys should pass: " + result.deviations());
    }

    @Test
    void ambivalentTensionUnknownPoleKeyStripped() {
        String input = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @tension t1
                         subject: entity-x
                         approach
                           description: Desire
                           pad: 0.5, 0.5, 0.5
                           intensity: high
                       """;
        var result = BiomlSchemaValidator.validate(input);
        assertEquals(1, result.deviations().size());
        assertEquals("approach", result.deviations().getFirst().blockType());
        assertEquals("intensity", result.deviations().getFirst().fieldName());
    }

    @Test
    void ambivalentTensionMissingSubjectReported() {
        String input = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @tension no-subject
                         approach
                           description: Desire
                           pad: 0.5, 0.5, 0.5
                       """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().stream()
                         .anyMatch(d -> d.fieldName().equals("subject") && d.value().contains("required")),
                   "Missing subject on ambivalent tension should be reported: " + result.deviations());
    }

    @Test
    void ambivalentTensionPadOutOfRangeReported() {
        String input = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @tension t1
                         subject: entity-x
                         approach
                           description: Desire
                           pad: 1.5, 0.5, -0.5
                       """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().stream()
                         .anyMatch(d -> d.fieldName().equals("pad")),
                   "PAD value out of [-1,1] should be reported: " + result.deviations());
    }

    @Test
    void ambivalentTensionPadWrongCountReported() {
        String input = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @tension t1
                         subject: entity-x
                         approach
                           description: Desire
                           pad: 0.5, 0.5
                       """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().stream()
                         .anyMatch(d -> d.fieldName().equals("pad")),
                   "PAD with != 3 values should be reported: " + result.deviations());
    }

    @Test
    void ambivalentTensionSinglePoleValid() {
        String input = """
                       @bioml
                         version: 1
                         subject: test
                         subject-name: "Test"
                         sources: test-source
                       
                       @tension one-sided
                         subject: entity-x
                         approach
                           description: Strong attraction
                           pad: 0.8, 0.5, 0.3
                       """;
        var result = BiomlSchemaValidator.validate(input);
        assertTrue(result.deviations().isEmpty(),
                   "Single-pole tension with subject should be valid: " + result.deviations());
    }

    private void assertLinePresent(String text, String fragment) {
        assertTrue(text.lines().anyMatch(l -> l.stripLeading().equals(fragment) || l.contains(fragment)),
                "Expected to find '" + fragment + "' in:\n" + text);
    }

    private void assertLineAbsent(String text, String key) {
        assertTrue(text.lines().noneMatch(l -> {
            String stripped = l.stripLeading();
            return stripped.startsWith(key + ":") || stripped.startsWith(key + " ");
        }), "Expected '" + key + "' to be absent from:\n" + text);
    }
}
