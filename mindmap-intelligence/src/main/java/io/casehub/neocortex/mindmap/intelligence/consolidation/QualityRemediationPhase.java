package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognition.inspection.FindingCategory;
import io.casehub.neocortex.cognition.inspection.InspectionFinding;
import io.casehub.neocortex.cognition.inspection.InspectionReport;
import io.casehub.neocortex.cognition.inspection.RemediationOutcome;
import io.casehub.neocortex.cognition.inspection.RemediationReport;
import io.casehub.neocortex.cognition.inspection.RemediationResult;
import io.casehub.neocortex.mindmap.ConsolidationArtifact;
import io.casehub.neocortex.mindmap.MindMapEdge;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.intelligence.MindMapExtractor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

@jakarta.enterprise.context.ApplicationScoped
@jakarta.annotation.Priority(370)
public class QualityRemediationPhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(
            QualityRemediationPhase.class.getName());
    private static final Set<FindingCategory> SKIP_CATEGORIES = Set.of(
            FindingCategory.CONFIDENCE_CLUSTERING,
            FindingCategory.STRUCTURAL_ANOMALY);

    private final QualityInspectionPhase inspectionPhase;
    private final MindMapStore store;
    private final MindMapExtractor extractor;
    private final QualityRemediationConfig config;
    private final List<ConsolidationArtifact> pendingArtifacts = new ArrayList<>();
    private final ConcernWriter               concernWriter;

    private volatile io.casehub.neocortex.cognition.progress.ProgressScope progressScope;

    public QualityRemediationPhase(QualityInspectionPhase inspectionPhase,
                                    MindMapStore store,
                                    MindMapExtractor extractor,
                                    QualityRemediationConfig config) {
        this(inspectionPhase, store, extractor, config, null);
    }

    public QualityRemediationPhase(QualityInspectionPhase inspectionPhase,
                                    MindMapStore store,
                                    MindMapExtractor extractor,
                                    QualityRemediationConfig config,
                                    ConcernWriter concernWriter) {
        this.inspectionPhase = inspectionPhase;
        this.store = store;
        this.extractor = extractor;
        this.config = config;
        this.concernWriter = concernWriter;
    }

    @jakarta.inject.Inject
    public QualityRemediationPhase(QualityInspectionPhase inspectionPhase,
                                   MindMapStore store,
                                   jakarta.enterprise.inject.Instance<MindMapExtractor> extractor,
                                   jakarta.enterprise.inject.Instance<QualityRemediationConfig> config,
                                   jakarta.enterprise.inject.Instance<ConcernWriter> concernWriter) {
        this.inspectionPhase = inspectionPhase;
        this.store           = store;
        this.extractor       = extractor.isResolvable() ? extractor.get() : null;
        QualityRemediationConfig c = config.isResolvable() ? config.get() : null;
        this.config = c != null ? c : new QualityRemediationConfig(20,
                                                                   io.casehub.neocortex.cognition.inspection.InspectionSeverity.MEDIUM);
        this.concernWriter = concernWriter.isResolvable() ? concernWriter.get() : null;
    }


    @Override
    public String name() {
        return "quality-remediation";
    }

    @Override
    public void setProgressScope(io.casehub.neocortex.cognition.progress.ProgressScope scope) {
        this.progressScope = scope;
    }

    @Override
    public void beginTick() {
        pendingArtifacts.clear();
    }

    @Override
    public List<ConsolidationArtifact> artifacts() {
        var result = List.copyOf(pendingArtifacts);
        pendingArtifacts.clear();
        return result;
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        runWithOutcome(tenantId, subgraphPriority);
    }

    @Override
    public PhaseOutcome runWithOutcome(String tenantId, List<String> subgraphPriority) {
        if (extractor == null) {
            LOG.info("Quality remediation skipped — no MindMapExtractor");
            return PhaseOutcome.ZERO;
        }
        InspectionReport report = inspectionPhase.inspect(tenantId);
        var remReport = remediate(report, tenantId);
        int resolved = remReport.outcomeSummary().getOrDefault(RemediationOutcome.RESOLVED, 0);
        int removed = remReport.outcomeSummary().getOrDefault(RemediationOutcome.REMOVAL_RECOMMENDED, 0);
        return new PhaseOutcome(resolved, 0, 0, 0, removed);
    }

    public RemediationReport remediate(InspectionReport report, String tenantId) {
        var scope = progressScope != null ? progressScope
                : io.casehub.neocortex.cognition.progress.ProgressScope.NOOP;

        List<InspectionFinding> eligible = report.findings().stream()
                .filter(f -> f.severity().ordinal() <= config.minSeverity().ordinal())
                .filter(f -> !SKIP_CATEGORIES.contains(f.category()))
                .limit(config.maxPerPass())
                .toList();

        if (eligible.isEmpty()) {
            var empty = new RemediationReport(tenantId, Instant.now(), List.of(), Map.of());
            pendingArtifacts.add(new ConsolidationArtifact.RemediationCompleted(
                    tenantId, 0, 0, 0, Instant.now()));
            return empty;
        }

        Map<FindingCategory, List<InspectionFinding>> grouped = eligible.stream()
                .collect(Collectors.groupingBy(InspectionFinding::category));

        List<RemediationResult> allResults = new ArrayList<>();

        try (var remediate = scope.beginSubStage(
                "remediate", "Remediating findings", grouped.size())) {
            int processed = 0;
            for (var entry : grouped.entrySet()) {
                FindingCategory category = entry.getKey();
                List<InspectionFinding> findings = entry.getValue();

                List<RemediationResult> groupResults = remediateGroup(
                        category, findings, tenantId);
                allResults.addAll(groupResults);

                processed++;
                remediate.item(processed, processed, 0, category.name().toLowerCase());
            }
        }

        Map<RemediationOutcome, Integer> summary = new EnumMap<>(RemediationOutcome.class);
        for (var result : allResults) {
            summary.merge(result.outcome(), 1, Integer::sum);
        }

        var remReport = new RemediationReport(tenantId, Instant.now(), allResults, summary);

        pendingArtifacts.add(new ConsolidationArtifact.RemediationCompleted(
                tenantId,
                summary.getOrDefault(RemediationOutcome.RESOLVED, 0),
                summary.getOrDefault(RemediationOutcome.UNRESOLVABLE, 0),
                summary.getOrDefault(RemediationOutcome.REMOVAL_RECOMMENDED, 0),
                remReport.remediatedAt()));

        LOG.info("Quality remediation: " + allResults.size() + " findings processed — "
                + summary.getOrDefault(RemediationOutcome.RESOLVED, 0) + " resolved, "
                + summary.getOrDefault(RemediationOutcome.UNRESOLVABLE, 0) + " unresolvable "
                + "[tenant=" + tenantId + "]");

        if (concernWriter != null) {
            var concernReport = concernWriter.writeConcerns(allResults, tenantId, remReport.remediatedAt());
            pendingArtifacts.add(new ConsolidationArtifact.ConcernRaised(
                    tenantId, concernReport.newConcerns(), concernReport.updatedConcerns(),
                    concernReport.skippedConcerns(), remReport.remediatedAt()));
        }

        return remReport;
    }

    private List<RemediationResult> remediateGroup(FindingCategory category,
                                                     List<InspectionFinding> findings,
                                                     String tenantId) {
        if (extractor == null) {
            return findings.stream()
                    .map(f -> new RemediationResult(f, RemediationOutcome.UNRESOLVABLE,
                            0, 0, "No LLM available"))
                    .toList();
        }

        String prompt = buildRemediationPrompt(category, findings, tenantId);
        List<String> existingNames = findings.stream()
                .map(f -> f.context().getOrDefault("entityName", ""))
                .filter(n -> !n.isEmpty())
                .toList();

        List<RemediationResult> results = new ArrayList<>();
        try {
            var parsed = extractor.parse(prompt, tenantId, existingNames);
            if (parsed == null) {
                return findings.stream()
                        .map(f -> new RemediationResult(f, RemediationOutcome.UNRESOLVABLE,
                                0, 0, "LLM returned no response"))
                        .toList();
            }

            var forced = KnowledgeEnrichmentPhase.forceSpeculated(parsed);
            var extraction = extractor.apply(forced, tenantId);

            for (var entity : extraction.entities()) {
                store.updateNode(entity.nodeId(),
                        NodeUpdate.empty().withPropertiesToSet(
                                Map.of("source", "quality-remediation")),
                        tenantId);
            }

            boolean hasContradictions = !extraction.contradictions().isEmpty();
            int totalEntities = extraction.entities().size();
            int totalRelationships = extraction.relationships().size();

            for (var finding : findings) {
                var outcome = classifyOutcome(finding, totalEntities,
                        totalRelationships, hasContradictions);
                results.add(new RemediationResult(finding, outcome,
                        totalEntities, totalRelationships,
                        describeOutcome(outcome, totalEntities, totalRelationships)));
            }
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Remediation failed for " + category + " (non-fatal)", e);
            for (var finding : findings) {
                results.add(new RemediationResult(finding, RemediationOutcome.UNRESOLVABLE,
                        0, 0, "Error: " + e.getMessage()));
            }
        }
        return results;
    }

    String buildRemediationPrompt(FindingCategory category,
                                   List<InspectionFinding> findings,
                                   String tenantId) {
        var sb = new StringBuilder();
        sb.append("TASK: Answer the questions below about entities in a knowledge graph. ");
        sb.append("Use only well-established facts. ALL confidence values MUST be \"INFERRED\" — never \"STATED\". ");
        sb.append("Set provenance to \"quality-remediation\".\n\n");
        sb.append("Finding category: ").append(category).append("\n\n");

        sb.append("Questions:\n\n");
        for (InspectionFinding finding : findings) {
            sb.append("Question: ").append(finding.question()).append("\n");
            sb.append("  Description: ").append(finding.description()).append("\n");
            if (!finding.context().isEmpty()) {
                sb.append("  Context:\n");
                for (var ctx : finding.context().entrySet()) {
                    sb.append("    ").append(ctx.getKey()).append(": ")
                      .append(ctx.getValue()).append("\n");
                }
            }

            for (String entityId : finding.affectedEntities()) {
                MindMapNode node = store.getNode(entityId, tenantId);
                if (node != null) {
                    sb.append("  Entity: ").append(node.name()).append("\n");
                    if (!node.properties().isEmpty()) {
                        sb.append("  Properties:\n");
                        for (var prop : node.properties().entrySet()) {
                            sb.append("    ").append(prop.getKey()).append("=")
                              .append(prop.getValue()).append("\n");
                        }
                    }
                    List<MindMapEdge> neighbors = store.neighbors(entityId, tenantId);
                    if (!neighbors.isEmpty()) {
                        sb.append("  Connections:\n");
                        for (MindMapEdge edge : neighbors) {
                            String otherId = edge.sourceNodeId().equals(entityId)
                                    ? edge.targetNodeId() : edge.sourceNodeId();
                            MindMapNode other = store.getNode(otherId, tenantId);
                            String otherName = other != null ? other.name() : otherId;
                            sb.append("    —[").append(edge.edgeType()).append("]→ ")
                              .append(otherName).append("\n");
                        }
                    }
                }
            }
            sb.append("\n");
        }

        return sb.toString();
    }

    static RemediationOutcome classifyOutcome(InspectionFinding finding,
                                               int entityCount,
                                               int relationshipCount,
                                               boolean hasContradictions) {
        if (hasContradictions && (finding.category() == FindingCategory.NOISE_NODE
                || finding.category() == FindingCategory.ORPHANED_NODE)) {
            return RemediationOutcome.REMOVAL_RECOMMENDED;
        }
        if (entityCount == 0 && relationshipCount == 0) {
            return RemediationOutcome.UNRESOLVABLE;
        }
        return RemediationOutcome.RESOLVED;
    }

    private static String describeOutcome(RemediationOutcome outcome,
                                           int entities, int relationships) {
        return switch (outcome) {
            case RESOLVED -> "Applied " + entities + " entities, "
                    + relationships + " relationships";
            case PARTIALLY_RESOLVED -> "Partial: " + entities + " entities, "
                    + relationships + " relationships";
            case UNRESOLVABLE -> "LLM could not resolve";
            case REMOVAL_RECOMMENDED -> "Entity flagged for removal";
        };
    }
}
