package io.casehub.neocortex.mindmap.intelligence;

import io.casehub.neocortex.cognitive.ConfidenceOrigin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

final class EnrichmentJsonParser {

    private static final Logger LOG = Logger.getLogger(EnrichmentJsonParser.class.getName());

    private EnrichmentJsonParser() {}

    static EnrichmentResult parse(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String json = ExtractionJsonParser.extractFirstJsonObject(raw);
        if (json == null) return null;
        try {
            return parseJsonObject(json);
        } catch (Exception e) {
            LOG.warning("Failed to parse enrichment JSON: " + e.getMessage());
            return null;
        }
    }

    private static EnrichmentResult parseJsonObject(String json) {
        List<EntityEnrichment> enrichments = new ArrayList<>();
        String enrichmentsJson = ExtractionJsonParser.extractArray(json, "enrichments");
        if (enrichmentsJson != null) {
            for (String obj : ExtractionJsonParser.splitArrayObjects(enrichmentsJson)) {
                enrichments.add(parseEnrichment(obj));
            }
        }

        List<ParsedContradiction> contradictions = new ArrayList<>();
        String contradictionsJson = ExtractionJsonParser.extractArray(json, "contradictions");
        if (contradictionsJson != null) {
            for (String obj : ExtractionJsonParser.splitArrayObjects(contradictionsJson)) {
                contradictions.add(parseContradiction(obj));
            }
        }

        List<ParsedEntity> cognitiveEntities = new ArrayList<>();
        String cognitiveJson = ExtractionJsonParser.extractArray(json, "cognitive_entities");
        if (cognitiveJson != null) {
            for (String obj : ExtractionJsonParser.splitArrayObjects(cognitiveJson)) {
                cognitiveEntities.add(parseCognitiveEntity(obj));
            }
        }

        return new EnrichmentResult(enrichments, contradictions, cognitiveEntities);
    }

    private static EntityEnrichment parseEnrichment(String obj) {
        String entity = ExtractionJsonParser.extractString(obj, "entity");
        Map<String, String> props = ExtractionJsonParser.extractStringMap(obj, "properties");
        Double pleasure = ExtractionJsonParser.extractDoubleFromObject(obj, "pad", "pleasure");
        Double arousal = ExtractionJsonParser.extractDoubleFromObject(obj, "pad", "arousal");
        Double dominance = ExtractionJsonParser.extractDoubleFromObject(obj, "pad", "dominance");
        String cognitiveKind = ExtractionJsonParser.extractString(obj, "cognitiveKind");
        if ("null".equals(cognitiveKind)) cognitiveKind = null;
        return new EntityEnrichment(entity, props, pleasure, arousal, dominance, cognitiveKind);
    }

    private static ParsedContradiction parseContradiction(String obj) {
        return new ParsedContradiction(
                ExtractionJsonParser.extractString(obj, "entity"),
                ExtractionJsonParser.extractString(obj, "property"),
                ExtractionJsonParser.extractString(obj, "existing"),
                ExtractionJsonParser.extractString(obj, "extracted"),
                ExtractionJsonParser.extractString(obj, "explanation"));
    }

    private static ParsedEntity parseCognitiveEntity(String obj) {
        String name = ExtractionJsonParser.extractString(obj, "name");
        String type = ExtractionJsonParser.extractString(obj, "type");
        Map<String, String> props = ExtractionJsonParser.extractStringMap(obj, "properties");
        String holder = ExtractionJsonParser.extractString(obj, "holder");
        if (holder != null) {
            props = new java.util.LinkedHashMap<>(props);
            props.put("holder", holder);
        }
        String conf = ExtractionJsonParser.extractString(obj, "confidence");
        ConfidenceOrigin origin;
        try { origin = ConfidenceOrigin.valueOf(conf); }
        catch (Exception e) { origin = ConfidenceOrigin.INFERRED; }
        return new ParsedEntity(name, type, props, origin, null, null, null);
    }
}
