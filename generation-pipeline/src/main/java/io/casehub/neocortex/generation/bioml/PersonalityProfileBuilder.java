package io.casehub.neocortex.generation.bioml;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public final class PersonalityProfileBuilder {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private PersonalityProfileBuilder() {}

    public static JsonNode toJson(BiomlBlock.Personality personality) {
        if (personality == null) return null;

        ObjectNode root = MAPPER.createObjectNode();

        if (!personality.disposition().isEmpty()) {
            ObjectNode disposition = root.putObject("disposition");
            personality.disposition().forEach(disposition::put);
        }

        ObjectNode frameworks = root.putObject("frameworks");

        if (!personality.facets().isEmpty()) {
            ObjectNode ampd = frameworks.putObject("ampd");
            personality.facets().forEach(ampd::put);
        }

        if (!personality.attachment().isEmpty()) {
            ObjectNode attachment = frameworks.putObject("attachment");
            personality.attachment().forEach(attachment::put);
        }

        return root;
    }
}
