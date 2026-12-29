package io.casehub.neocortex.generation.orchestrator;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventoryCondenserTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String INVENTORY_JSON = """
            {
              "subject": "charles-darwin",
              "entities": [
                {
                  "id": "charles-darwin",
                  "name": "Charles Darwin",
                  "type": "PERSON",
                  "aliases": ["Darwin", "CD"],
                  "confidence": "stated",
                  "relationships": [
                    {"target": "robert-fitzroy", "type": "captain-of"},
                    {"target": "emma-darwin", "type": "spouse-of"}
                  ],
                  "periods": [{"id": "beagle", "role": "naturalist"}]
                },
                {
                  "id": "robert-fitzroy",
                  "name": "Robert FitzRoy",
                  "type": "PERSON",
                  "aliases": ["FitzRoy", "Captain FitzRoy"],
                  "confidence": "stated",
                  "relationships": [
                    {"target": "charles-darwin", "type": "captain-of"}
                  ]
                }
              ]
            }""";

    @Test
    void condensesWithRelationshipsAndAliases() throws Exception {
        String condensed = InventoryCondenser.condenseWithRelationships(INVENTORY_JSON);
        JsonNode root = MAPPER.readTree(condensed);

        assertEquals("charles-darwin", root.path("subject").asText());

        JsonNode darwin = root.path("entities").get(0);
        assertEquals("charles-darwin", darwin.path("id").asText());
        assertEquals("Charles Darwin", darwin.path("name").asText());
        assertEquals("PERSON", darwin.path("type").asText());

        assertTrue(darwin.has("aliases"));
        assertEquals(2, darwin.path("aliases").size());
        assertEquals("Darwin", darwin.path("aliases").get(0).asText());

        assertTrue(darwin.has("relationships"));
        assertEquals(2, darwin.path("relationships").size());
        assertEquals("robert-fitzroy", darwin.path("relationships").get(0).path("target").asText());
        assertEquals("captain-of", darwin.path("relationships").get(0).path("type").asText());
    }

    @Test
    void stripsNonEssentialFields() throws Exception {
        String condensed = InventoryCondenser.condenseWithRelationships(INVENTORY_JSON);
        JsonNode root = MAPPER.readTree(condensed);
        JsonNode darwin = root.path("entities").get(0);

        assertFalse(darwin.has("confidence"));
        assertFalse(darwin.has("periods"));
    }

    @Test
    void emptyRelationshipsProducesEmptyArray() throws Exception {
        String json = """
                {"subject": "test", "entities": [
                  {"id": "a", "name": "A", "type": "CONCEPT"}
                ]}""";
        String condensed = InventoryCondenser.condenseWithRelationships(json);
        JsonNode root = MAPPER.readTree(condensed);
        JsonNode entity = root.path("entities").get(0);
        assertTrue(entity.path("relationships").isArray());
        assertEquals(0, entity.path("relationships").size());
        assertTrue(entity.path("aliases").isArray());
        assertEquals(0, entity.path("aliases").size());
    }

    @Test
    void retainsSignificanceWhenPresent() throws Exception {
        String json = """
                      {"subject": "darwin", "entities": [
                        {"id": "sulivan", "name": "Bartholomew Sulivan", "type": "PERSON",
                         "significance": "Close friend from the Beagle voyage",
                         "confidence": "stated"}
                      ]}""";
        String   condensed = InventoryCondenser.condenseWithRelationships(json);
        JsonNode root      = MAPPER.readTree(condensed);
        JsonNode entity    = root.path("entities").get(0);
        assertTrue(entity.has("significance"));
        assertEquals("Close friend from the Beagle voyage", entity.path("significance").asText());
        assertFalse(entity.has("confidence"));
    }

    @Test
    void omitsSignificanceWhenAbsent() throws Exception {
        String json = """
                      {"subject": "darwin", "entities": [
                        {"id": "darwin", "name": "Charles Darwin", "type": "PERSON"}
                      ]}""";
        String   condensed = InventoryCondenser.condenseWithRelationships(json);
        JsonNode root      = MAPPER.readTree(condensed);
        JsonNode entity    = root.path("entities").get(0);
        assertFalse(entity.has("significance"));
    }
}
