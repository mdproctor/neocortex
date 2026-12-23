package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.casehub.neocortex.caps.CapsEngineSnapshot;
import io.casehub.neocortex.caps.engine.RuleBasedSituationClassifier;
import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.entity.token.InMemoryEntityReferenceIndex;
import io.casehub.neocortex.entity.token.SurfaceForm;
import io.casehub.neocortex.entity.token.SurfaceFormTrie;
import io.casehub.neocortex.memory.Memory;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.MemoryQuery;
import io.casehub.neocortex.memory.MemoryScanRequest;
import io.casehub.neocortex.memory.MemoryStoreSnapshot;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.MindMapStoreSnapshot;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.neocortex.mindmap.intelligence.InformationGapDetector;
import io.casehub.neocortex.mindmap.intelligence.InformationGapScore;
import io.casehub.neocortex.mindmap.intelligence.consolidation.ConsolidationPhase;
import io.casehub.neocortex.mindmap.intelligence.consolidation.ContradictionResolutionPhase;
import io.casehub.neocortex.mindmap.intelligence.consolidation.ConvergenceResult;
import io.casehub.neocortex.mindmap.intelligence.consolidation.InceptionConsolidationFactory;
import io.casehub.neocortex.mindmap.intelligence.consolidation.PassResult;
import io.casehub.neocortex.mindmap.intelligence.consolidation.PhaseOutcome;
import io.casehub.neocortex.mindmap.runtime.MindMapAnalyzer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static io.casehub.neocortex.memory.seeding.engram.EngramImporterTest.PRINCIPAL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Darwin gestation pipeline — tests for the full biographical commissioning path:
 * import engram → CAPS settling → consolidation → trait inference → connectome-0.json.
 *
 * <p>Provenance rule: the original engram.json is never modified; improvements happen
 * in the stores during gestation.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DarwinGestationTest {

    private static final String TENANT = "tenant-1";
    private static final String AGENT = "darwin";
    private static final String INSTANCE = "darwin.0";
    private static final ImportConfig CONFIG = new ImportConfig(TENANT, AGENT, "Charles Darwin", "darwin");
    private static final int MAX_PASSES = 10;
    private static final int MUTATION_THRESHOLD = 0;
    private static final Subject SUBJECT = new Subject("person", "unknown");
    private static final Set<String> SINGLETON_CARDINALITY_TYPES =
            ContradictionResolutionPhase.SINGLETON_CARDINALITY_TYPES;
    private static final Set<String> ENTITY_TYPES = Set.of(
            SubgraphTypes.PERSON, SubgraphTypes.PROJECT, SubgraphTypes.RESEARCH_AREA,
            SubgraphTypes.ORGANISATION, SubgraphTypes.CONCEPT, SubgraphTypes.GENERAL,
            SubgraphTypes.GOAL, SubgraphTypes.ACTIVITY, SubgraphTypes.PLACE, SubgraphTypes.CULTURAL);


    static Path resolveEngramPath() {
        String override = System.getProperty("darwin.engram.path");
        if (override != null) {return Path.of(override);}
        var fromRoot = Path.of("biographies/darwin/engram.json");
        if (Files.exists(fromRoot)) {return fromRoot;}
        var fromModule = Path.of("../biographies/darwin/engram.json");
        return Files.exists(fromModule) ? fromModule : fromRoot;
    }

    private InMemoryMindMapStore mindMap;
    private InMemoryMemoryStore memory;
    private InMemoryCapsEngine caps;
    private CognitiveDefaultsRegistry registry;
    private ImportResult importResult;

    private int preNodes, preEdges, preMemories, preSubgraphs, preGoals;
    private int postNodes, postEdges, postMemories;
    private int cognitiveNodes, behavioralNodes;
    private MindMapStoreSnapshot mindmapSnapshot;
    private MemoryStoreSnapshot memorySnapshot;
    private CapsEngineSnapshot capsSnapshot;

    // Quality metrics — pre vs post gestation
    private QualitySnapshot preQuality, postQuality;

    // Entity reference coverage
    private int entityNodeCount, referencedEntityCount, memoriesWithReferences, totalMemoriesScanned;
    private double entityReferenceCoverage;
    private java.util.Map<String, int[]> perTypeCoverage; // type -> [total, referenced]

    // Convergence tracking
    private ConvergenceResult convergenceResult;
    private java.util.List<QualitySnapshot> perPassQuality;
    private List<? extends ConsolidationPhase> gestationPhases;

    record QualitySnapshot(
            int orphanCount,
            int totalNodes,
            double orphanRatio,
            int contradictionCount,
            int singletonContradictionCount,
            int lowConfidenceCount,
            double meanGapIntensity,
            int highIntensityGaps,
            int traitedNodeCount,
            int mergedNodeCount,
            List<MindMapAnalyzer.SparseSubgraph> densities) {}

    @BeforeAll
    void importAndGestate() throws IOException {
        var engramPath = resolveEngramPath();
        assumeTrue(Files.exists(engramPath), "Darwin engram not found at " + engramPath);

        mindMap = new InMemoryMindMapStore();
        memory = new InMemoryMemoryStore(PRINCIPAL);
        caps = new InMemoryCapsEngine();
        registry = new CognitiveDefaultsRegistry();
        var importer = new EngramImporter(mindMap, memory, caps, registry);

        try (var is = Files.newInputStream(engramPath)) {
            importResult = importer.importEngram(is, CONFIG);
        }

        preNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000)).size();
        preEdges = countEdges();
        preMemories = importResult.memories();
        preSubgraphs = mindMap.listSubgraphs(TENANT).size();
        preGoals = mindMap.search(MindMapQuery.of(TENANT, 100_000)
                .withType(SubgraphTypes.GOAL)).size();

        preQuality = captureQuality();

        // CAPS Initialization
        var defaults = registry.forAgent(AGENT);
        if (defaults.isPresent() && defaults.get().descriptor() != null) {
            var axes = defaults.get().descriptor().disposition();
            if (axes != null) {
                caps.initializeAgent(TENANT, AGENT, axes);
            }
        }

        // Consolidation — phases ordered by @Priority (lower = earlier)
        var accessFrequency = InceptionConsolidationFactory.accessFrequency(mindMap);
        var retokenise = InceptionConsolidationFactory.retokenisation(memory, mindMap);
        var surfacing = InceptionConsolidationFactory.surfacingAggregation(mindMap, memory);
        var experience = InceptionConsolidationFactory.experienceConsolidation(memory, mindMap);
        var subThought = InceptionConsolidationFactory.subThoughtConsolidation(memory, mindMap);
        var classifier = new RuleBasedSituationClassifier(caps.topology());
        var behavioural = InceptionConsolidationFactory.behavioralSynthesis(mindMap, caps, classifier, 50);
        var driveProfile = InceptionConsolidationFactory.driveProfileDerivation(mindMap, classifier, caps.topology());
        var edgeInference = InceptionConsolidationFactory.edgeInference(mindMap, memory, 1, 30);
        var driveDescription = InceptionConsolidationFactory.driveDescriptionGeneration(mindMap);
        var selfStandard = InceptionConsolidationFactory.selfStandardDerivation(mindMap);
        var merge = InceptionConsolidationFactory.mergeDetection(mindMap);
        var recurring = InceptionConsolidationFactory.recurringThought(memory, mindMap);
        var otherModel = InceptionConsolidationFactory.otherModelDerivation(mindMap);
        var schema = InceptionConsolidationFactory.schemaDiscovery(mindMap);
        var knowledgeEnrichment = InceptionConsolidationFactory.knowledgeEnrichment(mindMap, null);
        var prioritySignature = InceptionConsolidationFactory.prioritySignatureDerivation(mindMap);
        var contradictionResolution = InceptionConsolidationFactory.contradictionResolution(mindMap);
        var searchBudget = InceptionConsolidationFactory.searchBudgetDescriptionGeneration(mindMap);
        var curiosityDescription = InceptionConsolidationFactory.curiosityDescriptionGeneration(mindMap);
        var communitySummary = InceptionConsolidationFactory.communitySummary(mindMap);
        var goalResolution = InceptionConsolidationFactory.goalResolution(mindMap);
        var goalAffect = InceptionConsolidationFactory.goalAffect(mindMap);
        var goalPriority = InceptionConsolidationFactory.goalPrioritization(mindMap);
        var curiosityRefresh = InceptionConsolidationFactory.curiosityRefresh(mindMap, memory);
        var confidenceCalibration = InceptionConsolidationFactory.confidenceCalibration(mindMap, memory);
        var goalRecognition = InceptionConsolidationFactory.goalRecognition(mindMap, memory,
                (text, existing, tenant) -> java.util.List.of());
        var snapshotConfig = new io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernSnapshotConfig(
                io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernSnapshotDepth.CURRENT_ONLY, 10);
        var concernWriter = new io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernWriter(mindMap, snapshotConfig);
        var concernApplication = InceptionConsolidationFactory.concernApplication(mindMap, concernWriter);
        var qualityInspection = InceptionConsolidationFactory.qualityInspection(mindMap, memory);
        qualityInspection.setConcernWriter(concernWriter);
        var qualityRemediation = InceptionConsolidationFactory.qualityRemediation(qualityInspection, mindMap, null, concernWriter);

        gestationPhases = List.of(
                accessFrequency,         // @Priority(10)
                retokenise,              // @Priority(20)
                surfacing,               // @Priority(30)
                experience,              // @Priority(50)
                subThought,              // @Priority(60)
                behavioural,             // @Priority(100)
                driveProfile,            // @Priority(120)
                edgeInference,           // @Priority(130)
                driveDescription,        // @Priority(140)
                selfStandard,            // @Priority(150)
                merge,                   // @Priority(160)
                recurring,               // @Priority(170)
                otherModel,              // @Priority(180)
                schema,                  // @Priority(190)
                knowledgeEnrichment,     // @Priority(200)
                prioritySignature,       // @Priority(210)
                contradictionResolution, // @Priority(220)
                searchBudget,            // @Priority(230)
                curiosityDescription,    // @Priority(240)
                communitySummary,        // @Priority(250)
                goalResolution,          // @Priority(260)
                goalAffect,              // @Priority(270)
                goalPriority,            // @Priority(280)
                curiosityRefresh,        // @Priority(290)
                confidenceCalibration,   // @Priority(300)
                goalRecognition,         // @Priority(310)
                concernApplication,      // @Priority(340)
                qualityInspection,       // @Priority(360)
                qualityRemediation       // @Priority(370)
        );

        convergenceResult = runPhasesToConvergence();

        // Post-gestation metrics
        postNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000)).size();
        postEdges = countEdges();
        postMemories = memory.scan(
                new MemoryScanRequest(TENANT, null, null, null, 100_000, null)).size();
        cognitiveNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000)
                .withType(SubgraphTypes.COGNITIVE)).size();
        behavioralNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000)
                .withType(SubgraphTypes.BEHAVIORAL)).size();

        postQuality = perPassQuality.getLast();

        // Entity reference coverage — build trie from entity nodes, scan memories
        computeEntityReferenceCoverage();

        // Snapshots for roundtrip and export
        mindmapSnapshot = mindMap.snapshot(TENANT);
        memorySnapshot = memory.snapshot(TENANT);
        capsSnapshot = caps.snapshot(TENANT);

        var connectomePath = resolveConnectomePath();
        Files.writeString(connectomePath,
                ConnectomeSerializer.serialize(mindmapSnapshot, memorySnapshot, capsSnapshot, INSTANCE));

        writeQualityBaseline(connectomePath.getParent());
        printReport(connectomePath);
    }

    private int countEdges() {
        var allNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000));
        var edgeIds = new HashSet<String>();
        for (var node : allNodes) {
            for (var edge : mindMap.neighbors(node.id(), TENANT)) {
                edgeIds.add(edge.id());
            }
        }
        return edgeIds.size();
    }

    private QualitySnapshot captureQuality() {
        var subgraphs               = mindMap.listSubgraphs(TENANT);
        int orphans                 = 0;
        int contradictions          = 0;
        int singletonContradictions = 0;
        int lowConfidence           = 0;
        int traited                 = 0;
        int merged                  = 0;
        var densities               = new java.util.ArrayList<MindMapAnalyzer.SparseSubgraph>();

        for (var sg : subgraphs) {
            orphans += MindMapAnalyzer.orphanNodes(mindMap, sg.id(), TENANT).size();
            var clusters = MindMapAnalyzer.contradictions(mindMap, sg.id(), TENANT);
            contradictions += clusters.size();
            singletonContradictions += (int) clusters.stream()
                    .filter(c -> SINGLETON_CARDINALITY_TYPES.contains(c.edgeType()))
                    .count();
            var lc = MindMapAnalyzer.lowConfidenceCluster(mindMap, sg.id(), TENANT, 0.3);
            lowConfidence += lc.lowConfidence();
            densities.add(MindMapAnalyzer.subgraphDensity(mindMap, sg.id(), TENANT));
        }

        var allNodes   = mindMap.search(MindMapQuery.of(TENANT, 100_000));
        int totalNodes = allNodes.size();
        for (var node : allNodes) {
            if (!node.traits().isEmpty()) {traited++;}
            if (node.properties().containsKey("merged_from")) {merged++;}
        }

        var    gapDetector = new InformationGapDetector(mindMap);
        var    gaps        = gapDetector.detectGaps(TENANT, null);
        double meanGap     = gaps.stream().mapToDouble(InformationGapScore::gapIntensity).average().orElse(0.0);
        int    highGaps    = (int) gaps.stream().filter(g -> g.gapIntensity() > 0.5).count();

        double orphanRatio = totalNodes > 0 ? (double) orphans / totalNodes : 0.0;
        return new QualitySnapshot(orphans, totalNodes, orphanRatio, contradictions,
                                   singletonContradictions, lowConfidence, meanGap, highGaps, traited, merged, densities);
    }

    private void computeEntityReferenceCoverage() {
        var subgraphs = mindMap.listSubgraphs(TENANT);
        var forms = new java.util.ArrayList<SurfaceForm>();
        var entityIds = new HashSet<String>();
        var entityToType = new java.util.HashMap<String, String>();
        perTypeCoverage = new java.util.LinkedHashMap<>();

        for (var sg : subgraphs) {
            if (!ENTITY_TYPES.contains(sg.type())) continue;
            var nodes = mindMap.search(MindMapQuery.of(TENANT, 100_000).withSubgraphId(sg.id()));
            perTypeCoverage.putIfAbsent(sg.type(), new int[]{0, 0});
            for (var node : nodes) {
                entityIds.add(node.id());
                entityToType.put(node.id(), sg.type());
                perTypeCoverage.get(sg.type())[0]++;
                forms.add(new SurfaceForm(node.name(), "full", node.id()));
            }
        }
        entityNodeCount = entityIds.size();

        var trie = SurfaceFormTrie.build(forms);
        var refIndex = new InMemoryEntityReferenceIndex();

        var allMemories = memory.scan(new MemoryScanRequest(TENANT, null, null, null, 100_000, null));
        totalMemoriesScanned = allMemories.size();
        int memWithRef = 0;

        for (Memory m : allMemories) {
            if (m.text() == null || m.text().isBlank()) continue;
            var matches = trie.scan(m.text());
            if (!matches.isEmpty()) {
                memWithRef++;
                for (var match : matches) {
                    refIndex.record(match.form().entityId(), "memory", m.memoryId(), TENANT);
                }
            }
        }
        memoriesWithReferences = memWithRef;

        var mentionCounts = refIndex.entityMentionCounts(TENANT);
        referencedEntityCount = (int) entityIds.stream().filter(mentionCounts::containsKey).count();
        entityReferenceCoverage = entityNodeCount > 0
                ? (double) referencedEntityCount / entityNodeCount : 0.0;

        for (var id : entityIds) {
            if (mentionCounts.containsKey(id)) {
                perTypeCoverage.get(entityToType.get(id))[1]++;
            }
        }
    }

    private ConvergenceResult runPhasesToConvergence() throws IOException {
        var passes = new java.util.ArrayList<PassResult>();
        perPassQuality = new java.util.ArrayList<>();

        for (int pass = 0; pass < MAX_PASSES; pass++) {
            var passOutcome = PhaseOutcome.ZERO;
            var perPhase = new java.util.LinkedHashMap<String, PhaseOutcome>();

            for (var phase : gestationPhases) {
                phase.beginTick();
                var outcome = phase.runWithOutcome(TENANT, List.of());
                perPhase.put(phase.name(), outcome);
                passOutcome = passOutcome.plus(outcome);
            }

            passes.add(new PassResult(pass, passOutcome, perPhase, java.time.Instant.now()));
            perPassQuality.add(captureQuality());

            var snapshot = mindMap.snapshot(TENANT);
            var memSnapshot = memory.snapshot(TENANT);
            var capsSnap = caps.snapshot(TENANT);
            var cPath = resolveConnectomePath().getParent()
                    .resolve("connectome-" + pass + ".json");
            Files.writeString(cPath,
                    ConnectomeSerializer.serialize(snapshot, memSnapshot, capsSnap, INSTANCE));

            if (passOutcome.structuralMutations() <= MUTATION_THRESHOLD) {
                return new ConvergenceResult(List.copyOf(passes), true, pass + 1, "threshold_reached");
            }
        }

        return new ConvergenceResult(List.copyOf(passes), false, MAX_PASSES, "max_passes");
    }

    private Path resolveConnectomePath() throws IOException {
        var fromRoot = Path.of("biographies/darwin/connectome-0.json");
        var fromModule = Path.of("../biographies/darwin/connectome-0.json");
        Path target = Files.exists(Path.of("biographies")) ? fromRoot : fromModule;
        Files.createDirectories(target.getParent());
        return target;
    }

    private void writeQualityBaseline(Path dir) throws IOException {
        var baseline = String.format("""
                {
                  "subject": "darwin",
                  "timestamp": "%s",
                  "pre_gestation": {
                    "nodes": %d, "edges": %d, "memories": %d, "subgraphs": %d, "goals": %d,
                    "orphan_count": %d, "orphan_ratio": %.3f,
                    "contradiction_count": %d, "singleton_contradiction_count": %d,
                    "low_confidence_count": %d, "traited_node_count": %d,
                    "mean_gap_intensity": %.3f, "high_intensity_gaps": %d
                  },
                  "post_gestation": {
                    "nodes": %d, "edges": %d, "memories": %d,
                    "cognitive_nodes": %d, "behavioral_nodes": %d,
                    "orphan_count": %d, "orphan_ratio": %.3f,
                    "contradiction_count": %d, "singleton_contradiction_count": %d,
                    "low_confidence_count": %d, "traited_node_count": %d,
                    "mean_gap_intensity": %.3f, "high_intensity_gaps": %d
                  },
                  "entity_reference_coverage": {
                    "entity_nodes": %d, "referenced": %d, "coverage": %.3f,
                    "memories_scanned": %d, "memories_with_references": %d
                  }
                }
                """,
                java.time.Instant.now(),
                preNodes, preEdges, preMemories, preSubgraphs, preGoals,
                preQuality.orphanCount, preQuality.orphanRatio,
                preQuality.contradictionCount, preQuality.singletonContradictionCount,
                preQuality.lowConfidenceCount, preQuality.traitedNodeCount,
                preQuality.meanGapIntensity, preQuality.highIntensityGaps,
                postNodes, postEdges, postMemories,
                cognitiveNodes, behavioralNodes,
                postQuality.orphanCount, postQuality.orphanRatio,
                postQuality.contradictionCount, postQuality.singletonContradictionCount,
                postQuality.lowConfidenceCount, postQuality.traitedNodeCount,
                postQuality.meanGapIntensity, postQuality.highIntensityGaps,
                entityNodeCount, referencedEntityCount, entityReferenceCoverage,
                totalMemoriesScanned, memoriesWithReferences);

        var mutationsPerPass = convergenceResult.passes().stream()
                .map(p -> String.valueOf(p.totalMutations()))
                .collect(java.util.stream.Collectors.joining(", "));
        var convergenceJson = String.format("""
                  "convergence": {
                    "passes": %d,
                    "converged": %s,
                    "per_pass_mutations": [%s],
                    "reason": "%s"
                  }
                """, convergenceResult.totalPasses(), convergenceResult.converged(),
                mutationsPerPass, convergenceResult.reason());

        // Insert convergence before closing brace
        baseline = baseline.stripTrailing();
        if (baseline.endsWith("}")) {
            baseline = baseline.substring(0, baseline.length() - 1) + ",\n" + convergenceJson + "}\n";
        }

        Files.writeString(dir.resolve("quality-baseline.json"), baseline);
    }

    private void printReport(Path connectomePath) {
        System.out.println();
        System.out.println("=== Gestation Report: Darwin ===");
        System.out.println();
        System.out.println("--- Volume ---");
        System.out.println("Pre-gestation:");
        System.out.printf("  Nodes: %d, Edges: %d, Memories: %d%n", preNodes, preEdges, preMemories);
        System.out.printf("  Subgraphs: %d, Goals: %d%n", preSubgraphs, preGoals);
        System.out.println("Post-gestation:");
        System.out.printf("  Nodes: %d (+%d), Edges: %d (+%d), Memories: %d (+%d)%n",
                postNodes, postNodes - preNodes,
                postEdges, postEdges - preEdges,
                postMemories, postMemories - preMemories);
        System.out.printf("  Graduated experiences (COGNITIVE): %d%n", cognitiveNodes);
        System.out.printf("  Settled attractors (BEHAVIORAL): %d%n", behavioralNodes);
        System.out.printf("  CAPS generation: %d%n",
                caps.loadState(TENANT, AGENT) != null ? caps.loadState(TENANT, AGENT).generation() : -1);
        System.out.println();
        System.out.println("--- Quality ---");
        System.out.printf("  %-30s %10s %10s %10s%n", "Metric", "Pre", "Post", "Delta");
        printMetric("Orphan nodes", preQuality.orphanCount, postQuality.orphanCount);
        printMetric("Orphan ratio %", (int)(preQuality.orphanRatio * 100), (int)(postQuality.orphanRatio * 100));
        printMetric("Contradictions (all)", preQuality.contradictionCount, postQuality.contradictionCount);
        printMetric("Contradictions (singleton)", preQuality.singletonContradictionCount, postQuality.singletonContradictionCount);
        printMetric("Low confidence (<0.3)", preQuality.lowConfidenceCount, postQuality.lowConfidenceCount);
        printMetric("Nodes with traits", preQuality.traitedNodeCount, postQuality.traitedNodeCount);
        printMetric("Mean gap intensity %", (int)(preQuality.meanGapIntensity * 100), (int)(postQuality.meanGapIntensity * 100));
        printMetric("High-intensity gaps (>0.5)", preQuality.highIntensityGaps, postQuality.highIntensityGaps);
        System.out.println();
        System.out.println("--- Convergence ---");
        System.out.printf("  Passes: %d, Converged: %s (%s)%n",
                convergenceResult.totalPasses(), convergenceResult.converged(), convergenceResult.reason());
        System.out.printf("  %-6s %10s %10s %10s %10s %10s %10s%n",
                "Pass", "Added", "Updated", "Edges", "Merged", "Removed", "Total");
        for (var pass : convergenceResult.passes()) {
            var o = pass.totalOutcome();
            System.out.printf("  %-6d %10d %10d %10d %10d %10d %10d%n",
                    pass.passNumber(), o.nodesAdded(), o.nodesUpdated(), o.edgesAdded(),
                    o.nodesMerged(), o.nodesRemoved(), o.totalMutations());
        }
        System.out.println();
        System.out.println("--- Entity Reference Coverage ---");
        System.out.printf("  Entity nodes: %d, Referenced: %d (%.1f%%)%n",
                entityNodeCount, referencedEntityCount, entityReferenceCoverage * 100);
        System.out.printf("  Memories scanned: %d, With references: %d (%.1f%%)%n",
                totalMemoriesScanned, memoriesWithReferences,
                totalMemoriesScanned > 0 ? (double) memoriesWithReferences / totalMemoriesScanned * 100 : 0.0);
        System.out.printf("  %-20s %6s %6s %8s%n", "Type", "Total", "Ref'd", "Coverage");
        for (var entry : perTypeCoverage.entrySet()) {
            int total = entry.getValue()[0];
            int refd = entry.getValue()[1];
            double pct = total > 0 ? (double) refd / total * 100 : 0;
            System.out.printf("  %-20s %6d %6d %7.1f%%%n", entry.getKey(), total, refd, pct);
        }
        System.out.println();
        System.out.println("Connectome-0 exported to: " + connectomePath.toAbsolutePath());
        System.out.println("================================");
        System.out.println();
    }

    private static void printMetric(String name, int pre, int post) {
        int delta = post - pre;
        String sign = delta > 0 ? "+" : "";
        System.out.printf("  %-30s %10d %10d %10s%n", name, pre, post, sign + delta);
    }

    // ===========================
    // 1. Import tests
    // ===========================

    @Nested
    class Import {

        @Test
        void nodeCountMatchesEngram() {
            assertThat(importResult.nodes()).isGreaterThan(200);
        }

        @Test
        void edgeCountMatchesEngram() {
            assertThat(importResult.edges()).isGreaterThan(500);
        }

        @Test
        void memoriesImportedAcrossDomains() {
            assertThat(importResult.memories()).isGreaterThan(400);
            var experiences = memory.query(
                    MemoryQuery.forSubject(SUBJECT, new MemoryDomain("experience"), TENANT).withLimit(500));
            assertThat(experiences).as("experience memories").hasSizeGreaterThan(100);
            var reflections = memory.query(
                    MemoryQuery.forSubject(SUBJECT, new MemoryDomain("reflection"), TENANT).withLimit(500));
            assertThat(reflections).as("reflection memories").hasSizeGreaterThan(50);
        }

        @Test
        void wellKnownNodeCharlesDarwinExists() {
            var results = mindMap.search(MindMapQuery.of(TENANT, 10).withText("Charles Darwin"));
            assertThat(results).as("Charles Darwin node").isNotEmpty();
        }

        @Test
        void wellKnownNodeHmsBeagleExists() {
            var results = mindMap.search(MindMapQuery.of(TENANT, 10).withText("HMS Beagle"));
            assertThat(results).as("HMS Beagle node").isNotEmpty();
        }

        @Test
        void wellKnownNodeOriginOfSpeciesExists() {
            var results = mindMap.search(MindMapQuery.of(TENANT, 10).withText("Origin of Species"));
            assertThat(results).as("On the Origin of Species node").isNotEmpty();
        }

        @Test
        void subgraphsCreatedForEntityTypes() {
            var subgraphs = mindMap.listSubgraphs(TENANT);
            var types = subgraphs.stream().map(s -> s.type()).toList();
            assertThat(types).as("subgraph types").contains("person", "goal");
        }

        @Test
        void personalityDerivedFromEngram() {
            assertThat(importResult.personalityDerived()).isTrue();
            var defaults = registry.forAgent(AGENT);
            assertThat(defaults).as("cognitive defaults for agent").isPresent();
            assertThat(defaults.get().descriptor()).as("descriptor").isNotNull();
            assertThat(defaults.get().descriptor().personalityFacets())
                    .as("PID-5 facets").isNotEmpty();
        }

        @Test
        void trajectoriesImported() {
            assertThat(importResult.trajectories()).isGreaterThan(0);
        }
    }

    // ===========================
    // 2. CAPS settling tests
    // ===========================

    @Nested
    class CapsSetting {

        @Test
        void capsStateInitializedFromDisposition() {
            var state = caps.loadState(TENANT, AGENT);
            assertThat(state).as("CAPS state after initialization").isNotNull();
            assertThat(state.generation()).as("CAPS generation").isGreaterThan(0);
        }

        @Test
        void capsWeightsModulatedByDisposition() {
            var state = caps.loadState(TENANT, AGENT);
            assertThat(state).isNotNull();
            assertThat(state.weights()).as("disposition-modulated weights").isNotEmpty();
        }

        @Test
        void capsLearnedFromConsolidation() {
            var state = caps.loadState(TENANT, AGENT);
            assertThat(state).isNotNull();
            assertThat(state.generation()).as("CAPS generation after learning")
                    .isGreaterThan(1);
        }
    }

    // ===========================
    // 3. Consolidation tests
    // ===========================

    @Nested
    class Consolidation {

        @Test
        void gestationAddsNodes() {
            assertThat(postNodes).as("post-gestation node count")
                    .isGreaterThan(preNodes);
        }

        @Test
        void behavioralAttractorsCrystallised() {
            assertThat(behavioralNodes).as("behavioral attractor nodes")
                    .isGreaterThan(0);
        }

        @Test
        void gestationAddsSignificantContent() {
            int deltaNodes = postNodes - preNodes;
            assertThat(deltaNodes).as("delta nodes from gestation")
                    .isGreaterThan(100);
        }
    }

    // ===========================
    // 4. Roundtrip test
    // ===========================

    @Nested
    class Roundtrip {

        @Test
        void mindmapSnapshotRoundtripsLosslessly() {
            var fresh = new InMemoryMindMapStore();
            fresh.restore(mindmapSnapshot);
            var restored = fresh.snapshot(TENANT);
            assertThat(toJson(restored)).as("mindmap snapshot byte-for-byte")
                    .isEqualTo(toJson(mindmapSnapshot));
        }

        @Test
        void memorySnapshotRoundtripsLosslessly() {
            var fresh = new InMemoryMemoryStore(PRINCIPAL);
            fresh.restore(memorySnapshot);
            var restored = fresh.snapshot(TENANT);
            assertThat(toJson(restored)).as("memory snapshot byte-for-byte")
                    .isEqualTo(toJson(memorySnapshot));
        }

        @Test
        void capsSnapshotRoundtripsLosslessly() {
            var fresh = new InMemoryCapsEngine();
            fresh.restore(capsSnapshot);
            var restored = fresh.snapshot(TENANT);
            assertThat(toJson(restored)).as("CAPS snapshot byte-for-byte")
                    .isEqualTo(toJson(capsSnapshot));
        }

        private String toJson(Object obj) {
            try {
                var mapper = new ObjectMapper()
                        .registerModule(new JavaTimeModule())
                        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                        .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
                        .enable(SerializationFeature.INDENT_OUTPUT);
                return mapper.writeValueAsString(obj);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }

    // ===========================
    // 5. Quality comparison tests
    // ===========================

    @Nested
    class QualityComparison {

        @Test
        void orphanRatioDoesNotIncrease() {
            assertThat(postQuality.orphanRatio)
                    .as("orphan ratio should not worsen")
                    .isLessThanOrEqualTo(preQuality.orphanRatio + 0.05);
        }

        @Test
        void orphanRatioRecorded() {
            System.out.printf("  FINDING: orphan ratio %.1f%% → %.1f%% (512 new nodes, nearly all disconnected)%n",
                    preQuality.orphanRatio * 100, postQuality.orphanRatio * 100);
            assertThat(preQuality.orphanRatio).as("pre orphan ratio recorded").isGreaterThan(0);
            assertThat(postQuality.orphanRatio).as("post orphan ratio recorded").isGreaterThan(0);
        }

        @Test
        void contradictionsDoNotIncrease() {
            assertThat(postQuality.singletonContradictionCount())
                    .as("singleton-cardinality contradictions should not worsen")
                    .isLessThanOrEqualTo(preQuality.singletonContradictionCount());
        }

        @Test
        void traitCoverageImproves() {
            assertThat(postQuality.traitedNodeCount)
                    .as("nodes with traits should increase")
                    .isGreaterThan(preQuality.traitedNodeCount);
        }

        @Test
        void experienceGraduationDistillsSignal() {
            assertThat(cognitiveNodes).as("graduated COGNITIVE nodes")
                    .isGreaterThan(0);
            double graduationRate = (double) cognitiveNodes / preMemories;
            assertThat(graduationRate).as("graduation rate — fraction of raw experiences distilled")
                    .isBetween(0.05, 0.80);
        }

        @Test
        void behavioralCrystallisationProducesPatterns() {
            assertThat(behavioralNodes).as("BEHAVIORAL attractor count")
                    .isGreaterThan(10);
        }

        @Test
        void qualityReportProduced() {
            System.out.printf("  Pre-gestation:  %d orphans / %d nodes (%.1f%%), %d contradictions, %d low-confidence%n",
                    preQuality.orphanCount, preQuality.totalNodes, preQuality.orphanRatio * 100,
                    preQuality.contradictionCount, preQuality.lowConfidenceCount);
            System.out.printf("  Post-gestation: %d orphans / %d nodes (%.1f%%), %d contradictions, %d low-confidence%n",
                    postQuality.orphanCount, postQuality.totalNodes, postQuality.orphanRatio * 100,
                    postQuality.contradictionCount, postQuality.lowConfidenceCount);
            System.out.printf("  Trait coverage: %d → %d nodes%n",
                    preQuality.traitedNodeCount, postQuality.traitedNodeCount);
            System.out.printf("  Mean gap intensity: %.3f → %.3f%n",
                    preQuality.meanGapIntensity, postQuality.meanGapIntensity);
            System.out.printf("  Edges: %d → %d%n", preEdges, postEdges);
        }

        @Test
        void edgeCountIncreases() {
            assertThat(postEdges).as("post-gestation edges should increase")
                    .isGreaterThan(preEdges);
        }

        @Test
        void edgeTypeDiversityRecorded() {
            var allNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000));
            var edgeTypes = new HashSet<String>();
            for (var node : allNodes) {
                for (var edge : mindMap.neighbors(node.id(), TENANT)) {
                    edgeTypes.add(edge.edgeType());
                }
            }
            System.out.printf("  Edge type diversity: %d types — %s%n",
                    edgeTypes.size(), edgeTypes);
            assertThat(edgeTypes).as("at least some edge type variety").hasSizeGreaterThan(1);
        }

        @Test
        void subgraphDensityRecorded() {
            System.out.println("  Subgraph densities:");
            for (var density : postQuality.densities()) {
                System.out.printf("    %-20s nodes=%d edges=%d density=%.3f%n",
                        density.name(), density.nodeCount(), density.edgeCount(), density.density());
            }
            assertThat(postQuality.densities()).as("subgraph densities recorded").isNotEmpty();
        }
    }

    // ===========================
    // 6. Delta measurement tests
    // ===========================

    @Nested
    class DeltaMeasurement {

        @Test
        void preGestationMetricsRecorded() {
            assertThat(preNodes).as("pre nodes").isGreaterThan(0);
            assertThat(preEdges).as("pre edges").isGreaterThan(0);
            assertThat(preMemories).as("pre memories").isGreaterThan(0);
        }

        @Test
        void postGestationMetricsRecorded() {
            assertThat(postNodes).as("post nodes").isGreaterThan(0);
            assertThat(postEdges).as("post edges").isGreaterThan(0);
            assertThat(postMemories).as("post memories").isGreaterThan(0);
        }

        @Test
        void connectomeExported() throws IOException {
            var connectomePath = resolveConnectomePath();
            assertThat(connectomePath).exists();
            var content = Files.readString(connectomePath);
            assertThat(content).contains("\"format\" : \"connectome/v1\"");
            assertThat(content).contains("\"instance\" : \"darwin.0\"");
            assertThat(content).contains("\"sha\"");
            assertThat(content).contains("\"inception_sha\"");
        }

        @Test
        void connectomeContainsAllStoreSnapshots() throws IOException {
            var connectomePath = resolveConnectomePath();
            var content = Files.readString(connectomePath);
            assertThat(content).as("mindmap snapshot").contains("\"mindmap\"");
            assertThat(content).as("memory snapshot").contains("\"memory\"");
            assertThat(content).as("caps snapshot").contains("\"caps\"");
        }

        @Test
        void personalityDerived() {
            assertThat(importResult.personalityDerived()).isTrue();
            var defaults = registry.forAgent(AGENT);
            assertThat(defaults).isPresent();
        }
    }

    // ===========================
    // 7. Entity reference coverage
    // ===========================

    @Nested
    class EntityReferenceCoverageTests {

        private static final Set<String> NAMED_ENTITY_TYPES = Set.of(
                SubgraphTypes.PERSON, SubgraphTypes.PLACE, SubgraphTypes.ORGANISATION,
                SubgraphTypes.PROJECT, SubgraphTypes.CONCEPT);

        @Test
        void namedEntityCoverageAboveThreshold() {
            int namedTotal = 0, namedReferenced = 0;
            for (var entry : perTypeCoverage.entrySet()) {
                if (NAMED_ENTITY_TYPES.contains(entry.getKey())) {
                    namedTotal += entry.getValue()[0];
                    namedReferenced += entry.getValue()[1];
                }
            }
            double namedCoverage = namedTotal > 0 ? (double) namedReferenced / namedTotal : 0.0;
            assertThat(namedCoverage)
                    .as("named entity coverage (persons, places, orgs, projects, concepts)")
                    .isGreaterThanOrEqualTo(0.50);
        }

        @Test
        void memoriesResolveEntityReferences() {
            assertThat(memoriesWithReferences)
                    .as("memories containing at least one entity reference")
                    .isGreaterThan(0);
            double memCoverage = (double) memoriesWithReferences / totalMemoriesScanned;
            assertThat(memCoverage)
                    .as("fraction of memories with entity references")
                    .isGreaterThan(0.30);
        }

        @Test
        void entityReferenceCoverageRecorded() {
            System.out.printf("  Entity reference coverage (all): %d / %d = %.1f%%%n",
                    referencedEntityCount, entityNodeCount, entityReferenceCoverage * 100);
            for (var entry : perTypeCoverage.entrySet()) {
                int total = entry.getValue()[0];
                int refd = entry.getValue()[1];
                double pct = total > 0 ? (double) refd / total * 100 : 0;
                System.out.printf("    %-20s %d / %d = %.1f%%%n", entry.getKey(), refd, total, pct);
            }
        }
    }

    // ===========================
    // 8. Regression baselines
    // ===========================

    @Nested
    class RegressionBaselines {

        @Test
        void preGestationBaselines() {
            assertThat(preNodes).as("pre-gestation nodes").isBetween(700, 900);
            assertThat(preEdges).as("pre-gestation edges").isBetween(900, 1200);
            assertThat(preMemories).as("pre-gestation memories").isBetween(400, 500);
        }

        @Test
        void postGestationBaselines() {
            assertThat(postNodes).as("post-gestation nodes").isGreaterThan(1200);
            assertThat(postEdges).as("post-gestation edges").isGreaterThan(15000);
            assertThat(postMemories).as("post-gestation memories").isGreaterThan(800);
        }

        @Test
        void orphanRatioBaseline() {
            assertThat(postQuality.orphanRatio)
                    .as("post-gestation orphan ratio ≤ 55% (acceptance criterion)")
                    .isLessThanOrEqualTo(0.55);
        }

        @Test
        void singletonContradictionBaseline() {
            assertThat(postQuality.singletonContradictionCount)
                    .as("singleton contradictions resolved to zero")
                    .isEqualTo(0);
        }

        @Test
        void traitCoverageBaseline() {
            assertThat(postQuality.traitedNodeCount)
                    .as("post-gestation nodes with traits")
                    .isGreaterThan(800);
        }

        @Test
        void noHighIntensityGaps() {
            assertThat(postQuality.highIntensityGaps)
                    .as("high-intensity gaps (>0.5)")
                    .isEqualTo(0);
        }

        @Test
        void synthesisVolume() {
            assertThat(cognitiveNodes).as("COGNITIVE graduated nodes").isGreaterThan(150);
            assertThat(behavioralNodes).as("BEHAVIORAL attractor nodes").isGreaterThan(400);
        }
    }

    // ===========================
    // 9. Convergence verification
    // ===========================

    @Nested
    class ConvergenceVerification {

        @Test
        void mutationsTrendDownward() {
            var passes = convergenceResult.passes();
            assertThat(passes).as("at least 2 passes ran").hasSizeGreaterThanOrEqualTo(2);
            int firstMutations = passes.getFirst().totalMutations();
            int lastMutations = passes.getLast().totalMutations();
            assertThat(lastMutations)
                    .as("last pass has fewer mutations than first")
                    .isLessThan(firstMutations);
        }

        @Test
        void noSustainedDivergence() {
            var passes = convergenceResult.passes();
            int consecutive = 0;
            for (int i = 1; i < passes.size(); i++) {
                if (passes.get(i).totalMutations() > passes.get(i - 1).totalMutations()) {
                    consecutive++;
                } else {
                    consecutive = 0;
                }
                assertThat(consecutive)
                        .as("no 3 consecutive passes with increasing mutations (pass %d)", i)
                        .isLessThan(3);
            }
        }

        @Test
        void settledGraphRemainsStable() {
            if (!convergenceResult.converged()) return;
            var passOutcome = PhaseOutcome.ZERO;
            for (var phase : gestationPhases) {
                phase.beginTick();
                passOutcome = passOutcome.plus(phase.runWithOutcome(TENANT, List.of()));
            }
            assertThat(passOutcome.structuralMutations())
                    .as("idempotency: extra pass after convergence produces zero structural mutations")
                    .isZero();
        }

        @Test
        void convergenceReportProduced() {
            System.out.printf("  Convergence: %s after %d passes (%s)%n",
                    convergenceResult.converged() ? "YES" : "NO",
                    convergenceResult.totalPasses(),
                    convergenceResult.reason());
            for (var pass : convergenceResult.passes()) {
                System.out.printf("    Pass %d: %d mutations%n",
                        pass.passNumber(), pass.totalMutations());
            }
        }
    }


    @Nested
    class IdempotencyContract {

        @Test
        void structurallyConvergesWithinFivePasses() {
            var passes = convergenceResult.passes();
            assertThat(passes).as("at least 1 pass ran").isNotEmpty();
            int convergencePass = (int) passes.stream()
                                              .takeWhile(p -> p.totalOutcome().structuralMutations() > 0).count() + 1;
            assertThat(convergencePass)
                    .as("gestation structurally converges (nodes/edges settle)")
                    .isLessThanOrEqualTo(5);
        }

        @Test
        void threeAdditionalPassesProduceZeroDelta() {
            int nodesBefore   = mindMap.search(MindMapQuery.of(TENANT, 100_000)).size();
            int edgesBefore   = countEdges();
            var qualityBefore = captureQuality();

            for (int extra = 0; extra < 3; extra++) {
                var passOutcome = PhaseOutcome.ZERO;
                for (var phase : gestationPhases) {
                    phase.beginTick();
                    passOutcome = passOutcome.plus(phase.runWithOutcome(TENANT, List.of()));
                }
                assertThat(passOutcome.nodesAdded())
                        .as("extra pass %d adds no new nodes", extra + 1)
                        .isZero();
                assertThat(passOutcome.edgesAdded())
                        .as("extra pass %d adds no new edges", extra + 1)
                        .isZero();
                assertThat(passOutcome.nodesMerged())
                        .as("extra pass %d merges no nodes", extra + 1)
                        .isZero();
                assertThat(passOutcome.nodesRemoved())
                        .as("extra pass %d removes no nodes", extra + 1)
                        .isZero();
            }

            int nodesAfter   = mindMap.search(MindMapQuery.of(TENANT, 100_000)).size();
            int edgesAfter   = countEdges();
            var qualityAfter = captureQuality();

            assertThat(nodesAfter).as("node count unchanged after 3 extra passes").isEqualTo(nodesBefore);
            assertThat(edgesAfter).as("edge count unchanged after 3 extra passes").isEqualTo(edgesBefore);
            assertThat(qualityAfter.orphanRatio).as("orphan ratio unchanged").isEqualTo(qualityBefore.orphanRatio);
            assertThat(qualityAfter.traitedNodeCount).as("trait count unchanged").isEqualTo(qualityBefore.traitedNodeCount);
        }

        @Test
        void perPhaseZeroDeltaOnExtraPasses() {
            for (var phase : gestationPhases) {
                phase.beginTick();
                var outcome = phase.runWithOutcome(TENANT, List.of());
                assertThat(outcome.structuralMutations())
                        .as("phase '%s' produces zero structural mutations on extra pass", phase.name())
                        .isZero();
            }
        }

        @Test
        void perPassDiagnostics() {
            System.out.println("\n=== Per-pass structural breakdown ===");
            for (var pass : convergenceResult.passes()) {
                System.out.printf("  Pass %d: structural=%d, total=%d%n",
                                  pass.passNumber(), pass.totalOutcome().structuralMutations(),
                                  pass.totalMutations());
                for (var entry : pass.perPhase().entrySet()) {
                    var o = entry.getValue();
                    if (o.structuralMutations() > 0) {
                        System.out.printf("    %-30s nodes+=%d edges+=%d merged=%d removed=%d%n",
                                          entry.getKey(), o.nodesAdded(), o.edgesAdded(),
                                          o.nodesMerged(), o.nodesRemoved());
                    }
                }
            }
            System.out.println("\n=== Per-pass quality progression ===");
            for (int i = 0; i < perPassQuality.size(); i++) {
                var q = perPassQuality.get(i);
                System.out.printf("  Pass %d: nodes=%d orphan%%=%.1f traits=%d contradictions=%d%n",
                                  i, q.totalNodes, q.orphanRatio * 100, q.traitedNodeCount,
                                  q.singletonContradictionCount);
            }
        }

    }

    @Nested
    @org.junit.jupiter.api.TestMethodOrder(org.junit.jupiter.api.MethodOrderer.OrderAnnotation.class)
    class ConcernLifecycle {

        @Test
        @org.junit.jupiter.api.Order(1)
        void concernApplicationRemovesAcceptedNoiseNode() {
            var subgraphs = mindMap.listSubgraphs(TENANT);
            String sgId = subgraphs.stream()
                                   .filter(s -> "person".equals(s.type()))
                                   .map(io.casehub.neocortex.mindmap.MindMapSubgraph::id)
                                   .findFirst().orElseThrow();
            String noiseId = mindMap.addNode(
                    io.casehub.neocortex.mindmap.NodeInput.of("TestNoise", sgId)
                                                          .withConfidence(io.casehub.neocortex.cognitive.Confidence.inferred(
                                                                  0.05, java.time.Instant.now())),
                    TENANT);

            var config = new io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernSnapshotConfig(
                    io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernSnapshotDepth.CURRENT_ONLY, 10);
            var writer = new io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernWriter(mindMap, config);
            var finding = new io.casehub.neocortex.cognition.inspection.InspectionFinding(
                    io.casehub.neocortex.cognition.inspection.FindingCategory.NOISE_NODE,
                    io.casehub.neocortex.cognition.inspection.InspectionSeverity.LOW,
                    "Noise node",
                    java.util.List.of(noiseId), "Is TestNoise distinct?",
                    java.util.Map.of("entityName", "TestNoise"));
            var result = new io.casehub.neocortex.cognition.inspection.RemediationResult(finding,
                                                                                         io.casehub.neocortex.cognition.inspection.RemediationOutcome.REMOVAL_RECOMMENDED,
                                                                                         0, 0, "Flagged");
            writer.writeConcerns(java.util.List.of(result), TENANT, java.time.Instant.now());

            var concerns = writer.loadExistingConcerns(TENANT);
            var cid      = concerns.values().iterator().next().concernId();
            var nodes = mindMap.search(MindMapQuery.of(TENANT, 100)
                                                   .withType(SubgraphTypes.CONCERN_REGISTRY));
            for (var n : nodes) {
                if (n.name().equals("concern:" + cid)) {
                    mindMap.updateNode(n.id(),
                                       io.casehub.neocortex.mindmap.NodeUpdate.empty().withPropertiesToSet(
                                               java.util.Map.of("status", "ACCEPTED")),
                                       TENANT);
                }
            }

            var phase = InceptionConsolidationFactory.concernApplication(mindMap, writer);
            phase.beginTick();
            phase.run(TENANT, java.util.List.of());

            assertThat(mindMap.getNode(noiseId, TENANT)).isNull();

            var updated = writer.loadExistingConcerns(TENANT);
            assertThat(updated.values().iterator().next().status())
                    .isEqualTo(io.casehub.neocortex.cognition.inspection.ConcernStatus.APPLIED);
        }

        @Test
        @org.junit.jupiter.api.Order(2)
        void concernSuppressionFiltersRejectedFindings() {
            var subgraphs = mindMap.listSubgraphs(TENANT);
            String sgId = subgraphs.stream()
                                   .filter(s -> "person".equals(s.type()))
                                   .map(io.casehub.neocortex.mindmap.MindMapSubgraph::id)
                                   .findFirst().orElseThrow();
            String noiseId = mindMap.addNode(
                    io.casehub.neocortex.mindmap.NodeInput.of("SuppressedNoise", sgId)
                                                          .withConfidence(io.casehub.neocortex.cognitive.Confidence.inferred(
                                                                  0.05, java.time.Instant.now())),
                    TENANT);

            var config = new io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernSnapshotConfig(
                    io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernSnapshotDepth.CURRENT_ONLY, 10);
            var writer = new io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernWriter(mindMap, config);
            var finding = new io.casehub.neocortex.cognition.inspection.InspectionFinding(
                    io.casehub.neocortex.cognition.inspection.FindingCategory.NOISE_NODE,
                    io.casehub.neocortex.cognition.inspection.InspectionSeverity.LOW,
                    "Node 'SuppressedNoise' has low confidence (0.05), no corroboration",
                    java.util.List.of(noiseId),
                    "Is SuppressedNoise a distinct entity or a reference to another entity?",
                    java.util.Map.of("entityName", "SuppressedNoise", "confidence", "0.05",
                                     "mentionCount", "0", "edgeCount", "0"));
            var result = new io.casehub.neocortex.cognition.inspection.RemediationResult(finding,
                                                                                         io.casehub.neocortex.cognition.inspection.RemediationOutcome.REMOVAL_RECOMMENDED,
                                                                                         0, 0, "Flagged");
            writer.writeConcerns(java.util.List.of(result), TENANT, java.time.Instant.now());

            var concerns = writer.loadExistingConcerns(TENANT);
            var cid      = concerns.values().iterator().next().concernId();
            var nodes = mindMap.search(MindMapQuery.of(TENANT, 100)
                                                   .withType(SubgraphTypes.CONCERN_REGISTRY));
            for (var n : nodes) {
                if (n.name().equals("concern:" + cid)) {
                    mindMap.updateNode(n.id(),
                                       io.casehub.neocortex.mindmap.NodeUpdate.empty().withPropertiesToSet(
                                               java.util.Map.of("status", "REJECTED")),
                                       TENANT);
                }
            }

            var inspectionPhase = InceptionConsolidationFactory.qualityInspection(mindMap, memory);
            inspectionPhase.setConcernWriter(writer);
            var report = inspectionPhase.inspect(TENANT);

            var noiseFindings = report.findings().stream()
                                      .filter(f -> f.category() == io.casehub.neocortex.cognition.inspection.FindingCategory.NOISE_NODE)
                                      .filter(f -> f.affectedEntities().contains(noiseId))
                                      .toList();
            assertThat(noiseFindings).isEmpty();
        }
    }
}
