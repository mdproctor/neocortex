package io.casehub.neocortex.generation.orchestrator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class InventoryCondenser {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public static String condenseWithRelationships(String inventoryJson) {
        try {
            JsonNode root = MAPPER.readTree(inventoryJson);
            ObjectNode condensed = MAPPER.createObjectNode();
            condensed.put("subject", root.path("subject").asText());

            ArrayNode entities = MAPPER.createArrayNode();
            for (JsonNode entity : root.path("entities")) {
                ObjectNode e = MAPPER.createObjectNode();
                e.put("id", entity.get("id").asText());
                e.put("name", entity.get("name").asText());
                e.put("type", entity.get("type").asText());

                if (entity.has("significance")) {
                    e.put("significance", entity.get("significance").asText());
                }

                if (entity.has("aliases") && entity.get("aliases").isArray()) {
                    e.set("aliases", entity.get("aliases").deepCopy());
                } else {
                    e.set("aliases", MAPPER.createArrayNode());
                }

                ArrayNode rels = MAPPER.createArrayNode();
                for (JsonNode rel : entity.path("relationships")) {
                    ObjectNode r = MAPPER.createObjectNode();
                    r.put("target", rel.path("target").asText());
                    r.put("type", rel.path("type").asText());
                    rels.add(r);
                }
                e.set("relationships", rels);

                entities.add(e);
            }
            condensed.set("entities", entities);

            return MAPPER.writeValueAsString(condensed);
        } catch (Exception e) {
            return inventoryJson;
        }
    }
}
