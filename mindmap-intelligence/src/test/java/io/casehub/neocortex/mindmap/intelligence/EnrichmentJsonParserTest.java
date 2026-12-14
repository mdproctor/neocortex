package io.casehub.neocortex.mindmap.intelligence;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EnrichmentJsonParserTest {

    @Test
    void parsesEnrichmentsWithPadAndProperties() {
        String json = """
            {"enrichments": [
                {"entity": "Darwin", "properties": {"born": "1809"}, "pad": {"pleasure": 0.2, "arousal": -0.3, "dominance": 0.5}, "cognitiveKind": null}
            ], "contradictions": [], "cognitive_entities": []}
            """;
        var result = EnrichmentJsonParser.parse(json);
        assertThat(result).isNotNull();
        assertThat(result.enrichments()).hasSize(1);
        assertThat(result.enrichments().get(0).entityName()).isEqualTo("Darwin");
        assertThat(result.enrichments().get(0).properties()).containsEntry("born", "1809");
        assertThat(result.enrichments().get(0).pleasure()).isEqualTo(0.2);
        assertThat(result.enrichments().get(0).arousal()).isEqualTo(-0.3);
        assertThat(result.enrichments().get(0).dominance()).isEqualTo(0.5);
        assertThat(result.enrichments().get(0).cognitiveKind()).isNull();
    }

    @Test
    void parsesCognitiveEntities() {
        String json = """
            {"enrichments": [], "contradictions": [],
             "cognitive_entities": [
                {"name": "Evolution by natural selection", "type": "BELIEF", "properties": {"domain": "biology"},
                 "confidence": "STATED", "holder": "Darwin"}
            ]}
            """;
        var result = EnrichmentJsonParser.parse(json);
        assertThat(result).isNotNull();
        assertThat(result.cognitiveEntities()).hasSize(1);
        assertThat(result.cognitiveEntities().get(0).name()).isEqualTo("Evolution by natural selection");
        assertThat(result.cognitiveEntities().get(0).type()).isEqualTo("BELIEF");
        assertThat(result.cognitiveEntities().get(0).properties()).containsEntry("domain", "biology");
        assertThat(result.cognitiveEntities().get(0).properties()).containsEntry("holder", "Darwin");
    }

    @Test
    void parsesContradictions() {
        String json = """
            {"enrichments": [],
             "contradictions": [
                {"entity": "Darwin", "property": "born", "existing": "1808", "extracted": "1809", "explanation": "typo"}
             ],
             "cognitive_entities": []}
            """;
        var result = EnrichmentJsonParser.parse(json);
        assertThat(result).isNotNull();
        assertThat(result.contradictions()).hasSize(1);
        assertThat(result.contradictions().get(0).entity()).isEqualTo("Darwin");
        assertThat(result.contradictions().get(0).extracted()).isEqualTo("1809");
    }

    @Test
    void returnsNullForInvalidInput() {
        assertThat(EnrichmentJsonParser.parse(null)).isNull();
        assertThat(EnrichmentJsonParser.parse("")).isNull();
        assertThat(EnrichmentJsonParser.parse("not json")).isNull();
    }
}
