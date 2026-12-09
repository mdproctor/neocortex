package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryAttributeTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ObjectNode memoryNode(String text, String domain, String eventType) {
        var node = MAPPER.createObjectNode();
        node.put("text", text);
        node.put("domain", domain);
        node.put("event_type", eventType);
        return node;
    }

    @Test
    void formativeMemory_storesAllFourAttributes() {
        var mem = memoryNode("Contracted polio at age 6", "experience", "formative-experience");
        mem.put("developmental_period", "childhood");
        mem.put("situation_types", "physical_threat,agency_denied");
        mem.put("salience_multiplier", 1.8);
        mem.put("reinforcement_schedule", "continuous");

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).containsEntry("developmental-period", "childhood");
        assertThat(attrs).containsEntry("situation-types", "physical_threat,agency_denied");
        assertThat(attrs).containsEntry("salience-multiplier", "1.8");
        assertThat(attrs).containsEntry("reinforcement-schedule", "continuous");
    }

    @Test
    void nonFormativeMemory_doesNotStoreFormativeAttributes() {
        var mem = memoryNode("Painted a self-portrait", "experience", "observation");
        mem.put("developmental_period", "adulthood");

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).doesNotContainKey("developmental-period");
    }

    @Test
    void gutFeeling_storedAsAttribute() {
        var mem = memoryNode("Something feels wrong", "experience", "observation");
        var gut = MAPPER.createObjectNode();
        gut.put("valence", "AVOID");
        gut.put("intensity", 0.7);
        gut.put("resonance", "echoes childhood isolation");
        mem.set("gut_feeling", gut);

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).containsEntry("gut-feeling-valence", "AVOID");
        assertThat(attrs).containsEntry("gut-feeling-intensity", "0.70");
        assertThat(attrs).containsEntry("gut-feeling-resonance", "echoes childhood isolation");
    }

    @Test
    void capsExpectedOutputs_storedAsAttribute() {
        var mem = memoryNode("Confronted rival", "experience", "action");
        var caps = MAPPER.createObjectNode();
        caps.put("emotional_reactivity", 0.8);
        caps.put("approach_motivation", 0.6);
        mem.set("caps_expected_outputs", caps);

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).containsKey("caps-expected-outputs");
        assertThat(attrs.get("caps-expected-outputs")).contains("emotional_reactivity:0.80");
        assertThat(attrs.get("caps-expected-outputs")).contains("approach_motivation:0.60");
    }

    @Test
    void beliefExtraction_storedAsAttribute() {
        var mem = memoryNode("Observed natural selection", "experience", "observation");
        mem.put("belief_extraction", "Species change over time through natural selection");

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).containsEntry("belief-extraction", "Species change over time through natural selection");
    }

    @Test
    void capsTrainingLabels_storedAsAttribute() {
        var mem = memoryNode("Confronted with criticism", "experience", "observation");
        var labels = MAPPER.createObjectNode();
        labels.put("threat_cue", 0.7);
        labels.put("social_rejection", 0.5);
        mem.set("caps_training_labels", labels);

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).containsKey("caps-training-labels");
    }

    @Test
    void defenseMechanisms_storedAsAttribute() {
        var mem = memoryNode("Retreated from debate", "experience", "action");
        mem.put("defense_mechanisms", "withdrawal,intellectualization");

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).containsEntry("defense-mechanisms", "withdrawal,intellectualization");
    }

    @Test
    void moralReasoning_storedAsAttribute() {
        var mem = memoryNode("Debated slavery abolition", "experience", "observation");
        mem.put("moral_reasoning", "Utilitarian framework applied to human dignity");

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).containsEntry("moral-reasoning", "Utilitarian framework applied to human dignity");
    }

    @Test
    void culturalContext_storedAsAttribute() {
        var mem = memoryNode("Victorian England norms", "experience", "observation");
        mem.put("cultural_context", "Victorian scientific establishment");

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).containsEntry("cultural-context", "Victorian scientific establishment");
    }

    @Test
    void extractionPhase_storedAsAttribute() {
        var mem = memoryNode("Some observation", "experience", "observation");
        mem.put("extraction_phase", "enrichment");

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).containsEntry("extraction-phase", "enrichment");
    }

    @Test
    void mentionedEntities_storedAsAttribute() {
        var mem = memoryNode("Darwin met Wallace", "experience", "observation");
        var mentioned = MAPPER.createArrayNode();
        mentioned.add("Charles Darwin");
        mentioned.add("Alfred Wallace");
        mem.set("mentioned_entities", mentioned);

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).containsEntry("mentioned-entities", "Charles Darwin,Alfred Wallace");
    }

    @Test
    void relatedEntities_storedAsAttribute() {
        var mem = memoryNode("Darwin and Hooker discussed", "experience", "observation");
        var related = MAPPER.createArrayNode();
        related.add("Joseph Hooker");
        related.add("London");
        mem.set("related_entities", related);

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).containsEntry("related-entities", "Joseph Hooker,London");
    }

    @Test
    void memoryWithoutOptionalFields_noSpuriousAttributes() {
        var mem = memoryNode("A simple observation", "experience", "observation");

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).doesNotContainKey("developmental-period");
        assertThat(attrs).doesNotContainKey("gut-feeling-valence");
        assertThat(attrs).doesNotContainKey("temporal-period");
        assertThat(attrs).doesNotContainKey("caps-expected-outputs");
        assertThat(attrs).doesNotContainKey("contradicts");
        assertThat(attrs).doesNotContainKey("belief-extraction");
        assertThat(attrs).doesNotContainKey("defense-mechanisms");
        assertThat(attrs).doesNotContainKey("moral-reasoning");
        assertThat(attrs).doesNotContainKey("cultural-context");
    }

    @Test
    void temporalPeriod_storedAsAttribute() {
        var mem = memoryNode("During the Beagle voyage", "experience", "observation");
        mem.put("temporal_period", "1831-1836");

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).containsEntry("temporal-period", "1831-1836");
    }

    @Test
    void contradicts_storedAsAttribute() {
        var mem = memoryNode("Claimed no interest in taxonomy", "experience", "observation");
        mem.put("contradicts", "Spent years on barnacle classification");

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).containsEntry("contradicts", "Spent years on barnacle classification");
    }

    @Test
    void sourceOffsets_storedAsAttributes() {
        var mem = memoryNode("Text", "experience", "observation");
        mem.put("source_start", 1024);
        mem.put("source_end", 2048);

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).containsEntry("source-start", "1024");
        assertThat(attrs).containsEntry("source-end", "2048");
    }

    @Test
    void reflectionMemory_storesLevelAndSources() {
        var mem = memoryNode("Art was survival", "reflection", "reflection");
        mem.put("reflection_level", 2);
        var indices = MAPPER.createArrayNode();
        indices.add(5);
        indices.add(12);
        mem.set("source_memory_indices", indices);

        Map<String, String> attrs = MemoryImportPhase.buildMemoryAttributes(mem);

        assertThat(attrs).containsEntry("reflection-level", "2");
        assertThat(attrs).containsEntry("source-memory-indices", "5,12");
    }
}
