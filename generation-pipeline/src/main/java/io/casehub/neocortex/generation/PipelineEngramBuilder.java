package io.casehub.neocortex.generation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public final class PipelineEngramBuilder {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private PipelineEngramBuilder() {}

    public static String enrich(String engramJson, PipelineConfig config) {
        try {
            var tree = (ObjectNode) MAPPER.readTree(engramJson);
            var configNode = MAPPER.valueToTree(config.toMap());
            tree.set("pipeline_config", configNode);
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(tree);
        } catch (Exception e) {
            throw new RuntimeException("Failed to enrich engram with pipeline config", e);
        }
    }
}
