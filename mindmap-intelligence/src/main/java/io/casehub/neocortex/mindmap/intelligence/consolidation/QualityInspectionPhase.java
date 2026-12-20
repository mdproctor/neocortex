package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognition.inspection.CategorySummary;
import io.casehub.neocortex.cognition.inspection.FindingCategory;
import io.casehub.neocortex.cognition.inspection.InspectionDelta;
import io.casehub.neocortex.cognition.inspection.InspectionFinding;
import io.casehub.neocortex.cognition.inspection.InspectionReport;
import io.casehub.neocortex.cognition.inspection.InspectionSeverity;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.memory.MemoryScanRequest;
import io.casehub.neocortex.mindmap.ConsolidationArtifact;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.MindMapStore;
import io.casehub.neocortex.mindmap.MindMapSubgraph;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.NodeUpdate;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.intelligence.InformationGapDetector;
import io.casehub.neocortex.mindmap.intelligence.InformationGapScore;
import io.casehub.neocortex.mindmap.intelligence.SubgraphUtils;
import io.casehub.neocortex.mindmap.runtime.MindMapAnalyzer;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;

@jakarta.enterprise.context.ApplicationScoped
@jakarta.annotation.Priority(360)
public class QualityInspectionPhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(
            QualityInspectionPhase.class.getName());
    private static final String SENTINEL_NAME = "_quality-inspection-state";

    private final MindMapStore store;
    private final CaseMemoryStore memoryStore;
    private final QualityInspectionConfig config;
    private volatile io.casehub.neocortex.cognition.progress.ProgressScope progressScope;
    private final    List<ConsolidationArtifact>                           pendingArtifacts = new ArrayList<>();
    private volatile ConcernWriter                                         concernWriter;


    public QualityInspectionPhase(MindMapStore store, CaseMemoryStore memoryStore,
                                   QualityInspectionConfig config) {
        this.store = store;
        this.memoryStore = memoryStore;
        this.config = config;
    }

    @jakarta.inject.Inject
    public QualityInspectionPhase(MindMapStore store, CaseMemoryStore memoryStore,
                                  jakarta.enterprise.inject.Instance<QualityInspectionConfig> config,
                                  jakarta.enterprise.inject.Instance<ConcernWriter> concernWriter) {
        this.store       = store;
        this.memoryStore = memoryStore;
        QualityInspectionConfig c = config.isResolvable() ? config.get() : null;
        this.config = c != null ? c : new QualityInspectionConfig(0.2, 0.3, 0.5, 50, 0.5, 2, 100);
        this.concernWriter = concernWriter.isResolvable() ? concernWriter.get() : null;
    }


    @Override
    public String name() {
        return "quality-inspection";
    }

    @Override
    public void setProgressScope(io.casehub.neocortex.cognition.progress.ProgressScope scope) {
        this.progressScope = scope;
    }

    public void setConcernWriter(ConcernWriter concernWriter) {
        this.concernWriter = concernWriter;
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
        inspect(tenantId);
    }

    @Override
    public PhaseOutcome runWithOutcome(String tenantId, List<String> subgraphPriority) {
        inspect(tenantId);
        return PhaseOutcome.ZERO;
    }

    public InspectionReport inspect(String tenantId) {
        var scope = progressScope != null ? progressScope
                : io.casehub.neocortex.cognition.progress.ProgressScope.NOOP;

        List<MindMapSubgraph> subgraphs = store.listSubgraphs(tenantId);
        if (subgraphs.isEmpty()) {
            return new InspectionReport(tenantId, Instant.now(), List.of(), Map.of(), null);
        }

        Map<String, Integer> mentionCache = buildMentionCache(tenantId);
        List<InspectionFinding> allFindings = new ArrayList<>();

        try (var detect = scope.beginSubStage("detect", "Running detectors", 8)) {
            allFindings.addAll(detectOrphans(subgraphs, mentionCache, tenantId));
            detect.item(1, 1, 0, "orphaned-nodes");

            allFindings.addAll(detectNoiseNodes(subgraphs, mentionCache, tenantId));
            detect.item(2, 2, 0, "noise-nodes");

            allFindings.addAll(detectKnowledgeGaps(tenantId));
            detect.item(3, 3, 0, "knowledge-gaps");

            allFindings.addAll(detectContradictions(subgraphs, tenantId));
            detect.item(4, 4, 0, "contradictions");

            allFindings.addAll(detectWeakEdges(subgraphs, tenantId));
            detect.item(5, 5, 0, "weak-edges");

            allFindings.addAll(detectConfidenceClustering(subgraphs, tenantId));
            detect.item(6, 6, 0, "confidence-clustering");

            allFindings.addAll(detectMissingReferences(tenantId));
            detect.item(7, 7, 0, "missing-references");

            allFindings.addAll(detectStructuralAnomalies(subgraphs, tenantId));
            detect.item(8, 8, 0, "structural-anomalies");
        }

        if (concernWriter != null) {
            var rejected = concernWriter.loadExistingConcerns(tenantId).values().stream()
                    .filter(c -> c.status() == io.casehub.neocortex.cognition.inspection.ConcernStatus.REJECTED)
                    .map(c -> ConcernWriter.identityFor(new InspectionFinding(
                            c.category(), InspectionSeverity.MEDIUM,
                            c.description(), c.affectedEntityIds(), c.question(), c.context())))
                    .collect(java.util.stream.Collectors.toSet());
            allFindings.removeIf(f -> rejected.contains(ConcernWriter.identityFor(f)));
        }

        Map<FindingCategory, CategorySummary> summaries = buildSummaries(allFindings);
        InspectionDelta delta = computeDelta(summaries, tenantId);
        updateSentinel(summaries, tenantId);

        var report = new InspectionReport(tenantId, Instant.now(), allFindings, summaries, delta);

        pendingArtifacts.add(new ConsolidationArtifact.InspectionCompleted(
                tenantId, allFindings.size(), summaries.size(), report.inspectedAt()));

        LOG.info("Quality inspection: " + allFindings.size() + " findings across "
                + summaries.size() + " categories [tenant=" + tenantId + "]");
        return report;
    }

    List<InspectionFinding> detectOrphans(List<MindMapSubgraph> subgraphs,
                                           Map<String, Integer> mentionCache,
                                           String tenantId) {
        List<InspectionFinding> findings = new ArrayList<>();
        for (var sg : subgraphs) {
            for (var orphan : MindMapAnalyzer.orphanNodes(store, sg.id(), tenantId)) {
                int mentions = mentionCache.getOrDefault(orphan.name().toLowerCase(), 0);
                if (mentions > 0) continue;
                findings.add(new InspectionFinding(
                        FindingCategory.ORPHANED_NODE,
                        InspectionSeverity.MEDIUM,
                        "Node '" + orphan.name() + "' has no edges and no memory references",
                        List.of(orphan.nodeId()),
                        "Who is " + orphan.name() + "? What is their relationship to the subject?",
                        Map.of("entityName", orphan.name(),
                               "subgraphType", sg.type(),
                               "subgraphId", orphan.subgraphId())));
                if (findings.size() >= config.maxFindingsPerCategory()) break;
            }
            if (findings.size() >= config.maxFindingsPerCategory()) break;
        }
        return findings;
    }

    List<InspectionFinding> detectNoiseNodes(List<MindMapSubgraph> subgraphs,
                                              Map<String, Integer> mentionCache,
                                              String tenantId) {
        List<InspectionFinding> findings = new ArrayList<>();
        for (var sg : subgraphs) {
            for (var node : store.nodesIn(sg.id(), tenantId)) {
                if (node.confidence().value() >= config.noiseConfidenceThreshold()) continue;
                int edges = store.neighbors(node.id(), tenantId).size();
                int mentions = mentionCache.getOrDefault(node.name().toLowerCase(), 0);
                if (edges > 0 || mentions > 1) continue;
                findings.add(new InspectionFinding(
                        FindingCategory.NOISE_NODE,
                        InspectionSeverity.LOW,
                        "Node '" + node.name() + "' has low confidence ("
                                + String.format("%.2f", node.confidence().value())
                                + "), no corroboration",
                        List.of(node.id()),
                        "Is " + node.name() + " a distinct entity or a reference to another entity?",
                        Map.of("entityName", node.name(),
                               "confidence", String.format("%.2f", node.confidence().value()),
                               "mentionCount", String.valueOf(mentions),
                               "edgeCount", String.valueOf(edges))));
                if (findings.size() >= config.maxFindingsPerCategory()) break;
            }
            if (findings.size() >= config.maxFindingsPerCategory()) break;
        }
        return findings;
    }

    List<InspectionFinding> detectKnowledgeGaps(String tenantId) {
        var gapDetector = new InformationGapDetector(store);
        List<InformationGapScore> gaps = gapDetector.detectGaps(tenantId, Set.of());
        List<InspectionFinding> findings = new ArrayList<>();
        for (var gap : gaps) {
            if (gap.gapIntensity() < config.gapIntensityThreshold()) continue;
            findings.add(new InspectionFinding(
                    FindingCategory.KNOWLEDGE_GAP,
                    gap.gapIntensity() > 0.8 ? InspectionSeverity.HIGH : InspectionSeverity.MEDIUM,
                    "Knowledge gap for '" + gap.nodeName() + "' ("
                            + gap.gapType() + ", completeness="
                            + String.format("%.0f%%", gap.completeness() * 100) + ")",
                    List.of(gap.nodeId()),
                    "What do we know about " + gap.nodeName() + "'s missing information?",
                    Map.of("entityName", gap.nodeName(),
                           "subgraphType", gap.subgraphType(),
                           "gapType", gap.gapType().name(),
                           "completeness", String.format("%.2f", gap.completeness()),
                           "gapIntensity", String.format("%.2f", gap.gapIntensity()))));
            if (findings.size() >= config.maxGapsPerPass()) break;
        }
        return findings;
    }

    List<InspectionFinding> detectContradictions(List<MindMapSubgraph> subgraphs,
                                                  String tenantId) {
        List<InspectionFinding> findings = new ArrayList<>();
        for (var sg : subgraphs) {
            for (var cc : MindMapAnalyzer.contradictions(store, sg.id(), tenantId)) {
                String targets = String.join(" and ", cc.conflictingTargets());
                findings.add(new InspectionFinding(
                        FindingCategory.UNRESOLVED_CONTRADICTION,
                        InspectionSeverity.HIGH,
                        "Contradictory '" + cc.edgeType() + "' edges from '"
                                + cc.name() + "' to " + targets,
                        List.of(cc.nodeId()),
                        "Sources say both " + targets + " about " + cc.name()
                                + " via " + cc.edgeType() + " — which is correct and why?",
                        Map.of("entityName", cc.name(),
                               "edgeType", cc.edgeType(),
                               "conflictingTargets", String.join(",", cc.conflictingTargets()))));
                if (findings.size() >= config.maxFindingsPerCategory()) break;
            }
            if (findings.size() >= config.maxFindingsPerCategory()) break;
        }
        return findings;
    }

    List<InspectionFinding> detectWeakEdges(List<MindMapSubgraph> subgraphs,
                                            String tenantId) {
        List<InspectionFinding> findings = new ArrayList<>();
        for (var sg : subgraphs) {
            for (var node : store.nodesIn(sg.id(), tenantId)) {
                for (var edge : store.neighbors(node.id(), tenantId)) {
                    if (edge.confidence() != null
                        && edge.confidence().value() < config.weakEdgeConfidenceThreshold()) {
                        String sourceNode = node.name();
                        var targetNode = store.getNode(
                                edge.sourceNodeId().equals(node.id())
                                ? edge.targetNodeId() : edge.sourceNodeId(),
                                tenantId);
                        String targetName = targetNode != null ? targetNode.name() : "unknown";
                        findings.add(new InspectionFinding(
                                FindingCategory.WEAK_EDGE,
                                InspectionSeverity.LOW,
                                "Weak edge '" + edge.edgeType() + "' between '"
                                + sourceNode + "' and '" + targetName + "'",
                                List.of(edge.id()),
                                "Is the relationship '" + edge.edgeType()
                                + "' between " + sourceNode + " and " + targetName
                                + " supported?",
                                Map.of("sourceEntity", sourceNode,
                                       "targetEntity", targetName,
                                       "edgeType", edge.edgeType(),
                                       "edgeConfidence", String.format("%.2f",
                                                                       edge.confidence().value()))));
                        if (findings.size() >= config.maxFindingsPerCategory()) {return findings;}
                    }
                }
            }
        }
        return findings;
    }

    List<InspectionFinding> detectConfidenceClustering(List<MindMapSubgraph> subgraphs,
                                                       String tenantId) {
        List<InspectionFinding> findings = new ArrayList<>();
        for (var sg : subgraphs) {
            List<MindMapNode> nodes = store.nodesIn(sg.id(), tenantId);
            if (nodes.size() < 3) {continue;}
            Map<String, List<MindMapNode>> byConfidence = nodes.stream()
                                                               .collect(Collectors.groupingBy(
                                                                       n -> String.format("%.2f", n.confidence().value())));
            for (var entry : byConfidence.entrySet()) {
                double ratio = (double) entry.getValue().size() / nodes.size();
                if (ratio >= config.clusteringDefaultRatio()) {
                    for (var node : entry.getValue()) {
                        findings.add(new InspectionFinding(
                                FindingCategory.CONFIDENCE_CLUSTERING,
                                InspectionSeverity.INFO,
                                "Node '" + node.name() + "' shares confidence "
                                + entry.getKey() + " with "
                                + (entry.getValue().size() - 1) + " other nodes",
                                List.of(node.id()),
                                "How certain are we about " + node.name()
                                + "'s information? What evidence supports or contradicts it?",
                                Map.of("entityName", node.name(),
                                       "confidence", entry.getKey(),
                                       "clusterSize", String.valueOf(entry.getValue().size()),
                                       "totalNodes", String.valueOf(nodes.size()))));
                        if (findings.size() >= config.maxFindingsPerCategory()) {return findings;}
                    }
                }
            }
        }
        return findings;
    }

    List<InspectionFinding> detectMissingReferences(String tenantId) {
        var trie = RetokenisationPhase.buildTrieFromGraph(store, tenantId);
        if (trie == null) {return List.of();}

        Map<String, Integer> unreferencedMentions = new HashMap<>();
        Map<String, String>  sampleExcerpts       = new HashMap<>();
        String               cursor               = null;
        while (true) {
            var request = new MemoryScanRequest(tenantId, "experience",
                                                null, null, 500, cursor);
            List<Memory> page = memoryStore.scan(request);
            if (page.isEmpty()) {break;}
            for (Memory mem : page) {
                String text = mem.text();
                if (text == null || text.isBlank()) {continue;}
                for (String word : extractCapitalisedSequences(text)) {
                    var matches = trie.scan(word);
                    if (matches.isEmpty()) {
                        unreferencedMentions.merge(word, 1, Integer::sum);
                        sampleExcerpts.putIfAbsent(word,
                                                   text.length() > 200 ? text.substring(0, 200) : text);
                    }
                }
            }
            cursor = page.getLast().memoryId();
        }

        List<InspectionFinding> findings = new ArrayList<>();
        for (var entry : unreferencedMentions.entrySet()) {
            if (entry.getValue() < 2) {continue;}
            findings.add(new InspectionFinding(
                    FindingCategory.MISSING_REFERENCE,
                    InspectionSeverity.LOW,
                    "'" + entry.getKey() + "' appears in " + entry.getValue()
                    + " memories but is not tokenised as an entity reference",
                    List.of(),
                    "Who or what is '" + entry.getKey() + "' in this context?",
                    Map.of("surfaceForm", entry.getKey(),
                           "memoryCount", String.valueOf(entry.getValue()),
                           "memoryExcerpt", sampleExcerpts.getOrDefault(entry.getKey(), ""))));
            if (findings.size() >= config.maxFindingsPerCategory()) {break;}
        }
        return findings;
    }

    static List<String> extractCapitalisedSequences(String text) {
        List<String> sequences = new ArrayList<>();
        var matcher = java.util.regex.Pattern.compile("\\b([A-Z][a-z]+(?:\\s+[A-Z][a-z]+)+)\\b")
                                             .matcher(text);
        while (matcher.find()) {
            sequences.add(matcher.group(1));
        }
        return sequences;
    }

    List<InspectionFinding> detectStructuralAnomalies(List<MindMapSubgraph> subgraphs,
                                                      String tenantId) {
        List<InspectionFinding> findings = new ArrayList<>();
        for (var sg : subgraphs) {
            List<MindMapNode> nodes = store.nodesIn(sg.id(), tenantId);
            if (nodes.size() < 3) {continue;}

            var kCores = MindMapAnalyzer.kCores(store, sg.id(), tenantId, config.kCoreMinK());
            if (kCores.isEmpty()) {
                findings.add(new InspectionFinding(
                        FindingCategory.STRUCTURAL_ANOMALY,
                        InspectionSeverity.MEDIUM,
                        "Subgraph '" + sg.name() + "' has no " + config.kCoreMinK()
                        + "-core — graph is too sparse",
                        List.of(sg.id()),
                        "Should the entities in " + sg.name()
                        + " be connected to the main graph? What relationships are missing?",
                        Map.of("subgraphType", sg.type(),
                               "subgraphName", sg.name(),
                               "nodeCount", String.valueOf(nodes.size()),
                               "kCoreMinK", String.valueOf(config.kCoreMinK()))));
                if (findings.size() >= config.maxFindingsPerCategory()) {break;}
            }
        }
        return findings;
    }


    Map<String, Integer> buildMentionCache(String tenantId) {
        Map<String, Integer> cache = new HashMap<>();
        String cursor = null;
        while (true) {
            var request = new MemoryScanRequest(tenantId, "experience",
                    null, null, 500, cursor);
            List<Memory> page = memoryStore.scan(request);
            if (page.isEmpty()) break;
            for (Memory mem : page) {
                String related = mem.attributes().getOrDefault("related_entities", "");
                if (related.isBlank()) continue;
                for (String part : related.split(",")) {
                    String name = part.strip().toLowerCase();
                    if (!name.isEmpty()) {
                        cache.merge(name, 1, Integer::sum);
                    }
                }
            }
            cursor = page.getLast().memoryId();
        }
        return cache;
    }

    Map<FindingCategory, CategorySummary> buildSummaries(List<InspectionFinding> findings) {
        Map<FindingCategory, List<InspectionFinding>> grouped = findings.stream()
                .collect(Collectors.groupingBy(InspectionFinding::category));
        Map<FindingCategory, CategorySummary> summaries = new EnumMap<>(FindingCategory.class);
        for (var entry : grouped.entrySet()) {
            Map<InspectionSeverity, Integer> dist = entry.getValue().stream()
                    .collect(Collectors.groupingBy(InspectionFinding::severity,
                             Collectors.summingInt(f -> 1)));
            summaries.put(entry.getKey(),
                    new CategorySummary(entry.getKey(), entry.getValue().size(), dist));
        }
        return summaries;
    }

    InspectionDelta computeDelta(Map<FindingCategory, CategorySummary> summaries,
                                  String tenantId) {
        Optional<MindMapNode> sentinel = findSentinelNode(tenantId);
        if (sentinel.isEmpty()) return null;

        Map<FindingCategory, Integer> previousCounts = new EnumMap<>(FindingCategory.class);
        for (FindingCategory cat : FindingCategory.values()) {
            sentinel.get().property("finding-count-" + cat.name().toLowerCase())
                    .ifPresent(v -> previousCounts.put(cat, Integer.parseInt(v)));
        }
        if (previousCounts.isEmpty()) return null;

        Map<FindingCategory, Integer> currentCounts = new EnumMap<>(FindingCategory.class);
        for (var entry : summaries.entrySet()) {
            currentCounts.put(entry.getKey(), entry.getValue().count());
        }

        Instant previousTime = sentinel.get().property("last-inspection")
                .map(Instant::parse).orElse(Instant.EPOCH);
        return new InspectionDelta(previousCounts, currentCounts, previousTime);
    }

    void updateSentinel(Map<FindingCategory, CategorySummary> summaries, String tenantId) {
        Map<String, String> props = new HashMap<>();
        props.put("last-inspection", Instant.now().toString());
        for (FindingCategory cat : FindingCategory.values()) {
            int count = summaries.containsKey(cat) ? summaries.get(cat).count() : 0;
            props.put("finding-count-" + cat.name().toLowerCase(), String.valueOf(count));
        }

        Optional<MindMapNode> sentinel = findSentinelNode(tenantId);
        if (sentinel.isEmpty()) {
            String sgId = SubgraphUtils.ensureSubgraph(store,
                    "Type System", SubgraphTypes.TYPE_SYSTEM, tenantId);
            store.addNode(NodeInput.of(SENTINEL_NAME, sgId)
                    .withProperties(props)
                    .withProvenance("quality-inspection"), tenantId);
        } else {
            store.updateNode(sentinel.get().id(),
                    NodeUpdate.empty().withPropertiesToSet(props), tenantId);
        }
    }

    private Optional<MindMapNode> findSentinelNode(String tenantId) {
        return store.search(
                MindMapQuery.of(tenantId, 100).withType(SubgraphTypes.TYPE_SYSTEM))
            .stream()
            .filter(n -> SENTINEL_NAME.equals(n.name()))
            .findFirst();
    }
}
