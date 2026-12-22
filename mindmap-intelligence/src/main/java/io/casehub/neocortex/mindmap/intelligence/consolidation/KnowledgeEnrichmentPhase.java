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
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

@ApplicationScoped
@Priority(200)
public class KnowledgeEnrichmentPhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(
            KnowledgeEnrichmentPhase.class.getName());

    private final MindMapStore store;
    private final MindMapExtractor extractor;
    private final InformationGapDetector gapDetector;
    private final TypeRegistry typeRegistry;
    private final double gapIntensityThreshold;
    private final int maxPerPass;
    private SessionPipeline sessionPipeline;
    private volatile io.casehub.neocortex.cognition.progress.ProgressScope progressScope;

    @Inject
    KnowledgeEnrichmentPhase(
            MindMapStore store,
            InformationGapDetector gapDetector,
            TypeRegistry typeRegistry,
            Instance<MindMapExtractor> extractor,
            @ConfigProperty(name = "casehub.mindmap.consolidation.knowledge-enrichment.gap-threshold",
                            defaultValue = "0.3") double gapIntensityThreshold,
            @ConfigProperty(name = "casehub.mindmap.consolidation.knowledge-enrichment.max-per-pass",
                            defaultValue = "20") int maxPerPass) {
        this(store, extractor.isResolvable() ? extractor.get() : null,
             gapDetector, typeRegistry, gapIntensityThreshold, maxPerPass);
    }

    public KnowledgeEnrichmentPhase(
            MindMapStore store,
            MindMapExtractor extractor,
            InformationGapDetector gapDetector,
            TypeRegistry typeRegistry,
            double gapIntensityThreshold,
            int maxPerPass) {
        this.store = store;
        this.extractor = extractor;
        this.gapDetector = gapDetector;
        this.typeRegistry = typeRegistry;
        this.gapIntensityThreshold = gapIntensityThreshold;
        this.maxPerPass = maxPerPass;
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
    public void setProgressScope(io.casehub.neocortex.cognition.progress.ProgressScope scope) {
        this.progressScope = scope;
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

        var scope = progressScope != null ? progressScope : io.casehub.neocortex.cognition.progress.ProgressScope.NOOP;

        List<InformationGapScore> gaps;
        try (var discover = scope.beginSubStage("discover", "Scanning for knowledge gaps", 0)) {
            List<InformationGapScore> allGaps = gapDetector.detectGaps(tenantId, Set.of());
            gaps = allGaps.stream()
                          .filter(g -> g.gapIntensity() >= gapIntensityThreshold)
                          .limit(maxPerPass)
                          .toList();
            discover.item(1, gaps.size(), 0, "found " + gaps.size() + " gaps above threshold " + gapIntensityThreshold);
        }

        if (gaps.isEmpty()) {
            LOG.info("Knowledge enrichment skipped — no gaps above threshold "
                     + gapIntensityThreshold);
            return;
        }

        LOG.info("Knowledge enrichment: " + gaps.size() + " gaps to fill "
                 + "(threshold=" + gapIntensityThreshold + ", max=" + maxPerPass + ")");

        Map<String, List<InformationGapScore>> byType = gaps.stream()
                                                            .collect(Collectors.groupingBy(InformationGapScore::subgraphType));

        int processed = 0;
        int succeeded = 0;
        int failed    = 0;
        try (var resolve = scope.beginSubStage("resolve", "Filling gaps", gaps.size())) {
            for (var entry : byType.entrySet()) {
                String                    type     = entry.getKey();
                List<InformationGapScore> typeGaps = entry.getValue();

                try {
                    enrichTypeGroup(type, typeGaps, tenantId);
                    succeeded += typeGaps.size();
                } catch (Exception e) {
                    failed += typeGaps.size();
                    LOG.log(Level.WARNING,
                            "Knowledge enrichment failed for type " + type + " (non-fatal)", e);
                }
                processed += typeGaps.size();
                resolve.item(processed, succeeded, failed,
                             type + " (" + typeGaps.size() + " gaps)");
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

        var forced = forceSpeculated(parsed);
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

    static ParsedExtraction forceSpeculated(ParsedExtraction parsed) {
        var entities = parsed.entities().stream()
                             .map(e -> new ParsedEntity(e.name(), e.type(), e.properties(),
                                                        ConfidenceOrigin.SPECULATED, e.pleasure(), e.arousal(), e.dominance()))
                             .toList();
        var relationships = parsed.relationships().stream()
                                  .map(r -> new ParsedRelationship(r.source(), r.target(), r.type(),
                                                                   ConfidenceOrigin.SPECULATED))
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
