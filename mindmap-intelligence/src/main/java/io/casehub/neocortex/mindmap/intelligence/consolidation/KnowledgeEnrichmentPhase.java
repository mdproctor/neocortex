package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.mindmap.MindMapEdge;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.SchemaField;
import io.casehub.neocortex.mindmap.intelligence.InformationGapDetector;
import io.casehub.neocortex.mindmap.intelligence.InformationGapScore;
import io.casehub.neocortex.mindmap.intelligence.MindMapExtractor;
import io.casehub.neocortex.mindmap.intelligence.ParsedEntity;
import io.casehub.neocortex.mindmap.intelligence.ParsedExtraction;
import io.casehub.neocortex.mindmap.intelligence.ParsedRelationship;
import io.casehub.neocortex.mindmap.intelligence.TypeRegistry;
import io.casehub.platform.agent.session.SessionPipeline;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

public class KnowledgeEnrichmentPhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(
            KnowledgeEnrichmentPhase.class.getName());

    static final String ENRICHMENT_SYSTEM_PROMPT = """
            You are a knowledge enrichment agent. Given a list of entities with \
            incomplete knowledge, fill in missing information from your training data.

            Respond with a JSON object:
            {
              "entities": [
                {"name": "...", "type": "PERSON|PROJECT|RESEARCH_AREA|ORGANISATION|CONCEPT|GENERAL", \
            "properties": {"key": "value"}, "confidence": "INFERRED"}
              ],
              "relationships": [
                {"source": "entity name", "target": "entity name", "type": "relationship-type", \
            "confidence": "INFERRED"}
              ],
              "contradictions": []
            }

            Rules:
            - ALL confidence values MUST be "INFERRED" — never "STATED"
            - Only add information you are confident about from well-known facts
            - Create relationships between entities where appropriate
            - Use the schema fields listed for each type to guide which properties to fill
            - Include existing entities by name when creating relationships to them
            """;

    private final MindMapStore store;
    private final MindMapExtractor extractor;
    private final InformationGapDetector gapDetector;
    private final TypeRegistry typeRegistry;
    private final double gapIntensityThreshold;
    private final int maxPerPass;
    private final int concurrency;
    private SessionPipeline sessionPipeline;

    public KnowledgeEnrichmentPhase(
            MindMapStore store,
            MindMapExtractor extractor,
            InformationGapDetector gapDetector,
            TypeRegistry typeRegistry,
            double gapIntensityThreshold,
            int maxPerPass,
            int concurrency) {
        this.store = store;
        this.extractor = extractor;
        this.gapDetector = gapDetector;
        this.typeRegistry = typeRegistry;
        this.gapIntensityThreshold = gapIntensityThreshold;
        this.maxPerPass = maxPerPass;
        this.concurrency = concurrency;
    }

    @Override
    public String name() {
        return "knowledge-enrichment";
    }

    @Override
    public void setSessionPipeline(SessionPipeline pipeline) {
        this.sessionPipeline = pipeline;
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        if (sessionPipeline == null) {
            LOG.info("Knowledge enrichment skipped — no SessionPipeline");
            return;
        }
        if (extractor == null) {
            LOG.info("Knowledge enrichment skipped — no MindMapExtractor");
            return;
        }

        List<InformationGapScore> allGaps = gapDetector.detectGaps(tenantId, Set.of());
        List<InformationGapScore> gaps = allGaps.stream()
                .filter(g -> g.gapIntensity() >= gapIntensityThreshold)
                .limit(maxPerPass)
                .toList();

        if (gaps.isEmpty()) {
            LOG.info("Knowledge enrichment skipped — no gaps above threshold "
                    + gapIntensityThreshold);
            return;
        }

        LOG.info("Knowledge enrichment: " + gaps.size() + " gaps to fill "
                + "(threshold=" + gapIntensityThreshold + ", max=" + maxPerPass + ")");

        Map<String, List<InformationGapScore>> byType = gaps.stream()
                .collect(Collectors.groupingBy(InformationGapScore::subgraphType));

        for (var entry : byType.entrySet()) {
            String type = entry.getKey();
            List<InformationGapScore> typeGaps = entry.getValue();

            try {
                enrichTypeGroup(type, typeGaps, tenantId);
            } catch (Exception e) {
                LOG.log(Level.WARNING,
                        "Knowledge enrichment failed for type " + type + " (non-fatal)", e);
            }
        }
    }

    private void enrichTypeGroup(String type, List<InformationGapScore> gaps,
                                 String tenantId) {
        String prompt = buildEnrichmentPrompt(type, gaps, tenantId);
        List<String> existingNames = gaps.stream()
                                         .map(InformationGapScore::nodeName)
                                         .toList();

        var parsed = extractor.parse(prompt, tenantId, existingNames);
        if (parsed == null) {return;}

        var forced = forceInferred(parsed);
        var result = extractor.apply(forced, tenantId);
        LOG.info("  " + type + ": " + result.entities().size() + " entities, "
                 + result.relationships().size() + " relationships");

        for (var entity : result.entities()) {
            store.updateNode(entity.nodeId(),
                             NodeUpdate.empty().withPropertiesToSet(
                                     Map.of("source", "llm-enrichment")),
                             tenantId);
        }
    }

    static ParsedExtraction forceInferred(ParsedExtraction parsed) {
        var entities = parsed.entities().stream()
                             .map(e -> new ParsedEntity(e.name(), e.type(), e.properties(),
                                                        ConfidenceOrigin.INFERRED, e.pleasure(), e.arousal(), e.dominance()))
                             .toList();
        var relationships = parsed.relationships().stream()
                                  .map(r -> new ParsedRelationship(r.source(), r.target(), r.type(),
                                                                   ConfidenceOrigin.INFERRED))
                                  .toList();
        return new ParsedExtraction(entities, relationships, parsed.contradictions(),
                                    parsed.mentions());
    }


    String buildEnrichmentPrompt(String subgraphType,
                                 List<InformationGapScore> gaps,
                                 String tenantId) {
        var sb = new StringBuilder();
        sb.append("TASK: Fill in missing knowledge for the entities below. ");
        sb.append("Use only well-established facts. ALL confidence values MUST be \"INFERRED\" — never \"STATED\".\n\n");
        sb.append("Entity type: ").append(subgraphType).append("\n\n");

        Map<String, SchemaField> schema           = typeRegistry.schemaFor(subgraphType, tenantId);
        Set<String>              schemaFieldNames = schema.keySet();
        if (!schema.isEmpty()) {
            sb.append("Expected properties for this type:\n");
            for (var field : schema.values()) {
                sb.append("  - ").append(field.name()).append(": ").append(field.type());
                if (field.required()) {sb.append(" (required)");}
                if (field.description() != null) {sb.append(" — ").append(field.description());}
                sb.append("\n");
            }
            sb.append("\n");
        }

        sb.append("Entities with incomplete knowledge:\n\n");
        for (InformationGapScore gap : gaps) {
            sb.append("Entity: ").append(gap.nodeName()).append("\n");
            sb.append("  Gap type: ").append(gap.gapType()).append("\n");
            sb.append("  Completeness: ").append(Math.round(gap.completeness() * 100))
              .append("%\n");

            MindMapNode node           = store.getNode(gap.nodeId(), tenantId);
            Set<String> existingFields = node != null ? node.properties().keySet() : Set.of();

            if (!schemaFieldNames.isEmpty()) {
                List<String> missing = schemaFieldNames.stream()
                                                       .filter(f -> !existingFields.contains(f))
                                                       .toList();
                if (!missing.isEmpty()) {
                    sb.append("  Missing fields: ").append(String.join(", ", missing)).append("\n");
                }
            }

            if (node != null && !node.properties().isEmpty()) {
                sb.append("  Existing properties:\n");
                for (var prop : node.properties().entrySet()) {
                    sb.append("    ").append(prop.getKey()).append("=")
                      .append(prop.getValue()).append("\n");
                }
            }

            List<MindMapEdge> neighbors = store.neighbors(gap.nodeId(), tenantId);
            if (!neighbors.isEmpty()) {
                sb.append("  Known connections:\n");
                for (MindMapEdge edge : neighbors) {
                    String otherId = edge.sourceNodeId().equals(gap.nodeId())
                                     ? edge.targetNodeId() : edge.sourceNodeId();
                    MindMapNode other     = store.getNode(otherId, tenantId);
                    String      otherName = other != null ? other.name() : otherId;
                    sb.append("    —[").append(edge.edgeType()).append("]→ ")
                      .append(otherName).append("\n");
                }
            }
            sb.append("\n");
        }

        return sb.toString();
    }
}
