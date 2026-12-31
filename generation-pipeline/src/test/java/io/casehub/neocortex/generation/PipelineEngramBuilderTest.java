package io.casehub.neocortex.generation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PipelineEngramBuilderTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void enrichAddsPipelineConfigKey() throws Exception {
        var engram = "{\"format\":\"engram-v1\",\"subject\":\"Darwin\",\"nodes\":[]}";
        var enriched = PipelineEngramBuilder.enrich(engram, PipelineConfig.defaults());
        var tree = mapper.readTree(enriched);
        assertThat(tree.has("pipeline_config")).isTrue();
    }

    @Test
    void enrichPreservesExistingKeys() throws Exception {
        var engram = "{\"format\":\"engram-v1\",\"subject\":\"Darwin\",\"nodes\":[],\"edges\":[]}";
        var enriched = PipelineEngramBuilder.enrich(engram, PipelineConfig.defaults());
        var tree = mapper.readTree(enriched);
        assertThat(tree.has("format")).isTrue();
        assertThat(tree.has("subject")).isTrue();
        assertThat(tree.has("nodes")).isTrue();
        assertThat(tree.has("edges")).isTrue();
    }

    @Test
    void pipelineConfigContainsAllStages() throws Exception {
        var engram = "{\"format\":\"engram-v1\",\"subject\":\"Darwin\"}";
        var enriched = PipelineEngramBuilder.enrich(engram, PipelineConfig.defaults());
        var tree = (ObjectNode) mapper.readTree(enriched);
        var pcNode = tree.get("pipeline_config");
        assertThat(pcNode.has("inventory")).isTrue();
        assertThat(pcNode.has("authoring")).isTrue();
        assertThat(pcNode.has("extraction")).isTrue();
        assertThat(pcNode.has("gestation")).isTrue();
        assertThat(pcNode.has("assembly")).isTrue();
    }

    @Test
    void gestationConfigContainsPhaseConfigs() throws Exception {
        var engram = "{\"format\":\"engram-v1\",\"subject\":\"Darwin\"}";
        var enriched = PipelineEngramBuilder.enrich(engram, PipelineConfig.defaults());
        var tree = (ObjectNode) mapper.readTree(enriched);
        var gestation = tree.get("pipeline_config").get("gestation");
        assertThat(gestation.get("consolidationPasses").asInt()).isEqualTo(3);
        assertThat(gestation.has("experienceConsolidation")).isTrue();
        assertThat(gestation.has("trajectorySynthesis")).isTrue();
    }
}
