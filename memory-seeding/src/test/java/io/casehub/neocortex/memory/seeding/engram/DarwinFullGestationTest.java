package io.casehub.neocortex.memory.seeding.engram;

import io.casehub.neocortex.caps.engine.RuleBasedSituationClassifier;
import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.MemoryScanRequest;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.MindMapQuery;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.neocortex.mindmap.intelligence.InformationGapDetector;
import io.casehub.neocortex.mindmap.intelligence.InformationGapScore;
import io.casehub.neocortex.mindmap.intelligence.MindMapExtractor;
import io.casehub.neocortex.mindmap.intelligence.consolidation.ConsolidationPhase;
import io.casehub.neocortex.mindmap.intelligence.consolidation.ContradictionResolutionPhase;
import io.casehub.neocortex.mindmap.intelligence.consolidation.InceptionConsolidationFactory;
import io.casehub.neocortex.mindmap.runtime.MindMapAnalyzer;
import io.casehub.platform.agent.AgentProvider;
import io.casehub.platform.agent.claude.ClaudeAgentClient;
import io.casehub.platform.agent.claude.ClaudeAgentProperties;
import io.casehub.platform.agent.claude.ClaudeAgentProvider;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static io.casehub.neocortex.memory.seeding.engram.EngramImporterTest.PRINCIPAL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Full Darwin gestation with LLM-dependent phases — KnowledgeEnrichment and
 * LLM-backed QualityRemediation. Requires Vertex AI credentials.
 */
@Tag("llm-eval")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DarwinFullGestationTest {

    private static final String TENANT = "tenant-1";
    private static final String AGENT = "darwin";
    private static final ImportConfig CONFIG = new ImportConfig(TENANT, AGENT, "Charles Darwin", "darwin");
    private static final int CONSOLIDATION_PASSES = 3;
    private static final Set<String> SINGLETON_CARDINALITY_TYPES =
            ContradictionResolutionPhase.SINGLETON_CARDINALITY_TYPES;

    private InMemoryMindMapStore mindMap;
    private InMemoryMemoryStore memory;
    private InMemoryCapsEngine caps;
    private ImportResult importResult;

    private int preNodes, preEdges, preMemories;
    private int postNodes, postEdges, postMemories;
    private int cognitiveNodes, behavioralNodes;

    record QualitySnapshot(
            int orphanCount, int totalNodes, double orphanRatio,
            int singletonContradictionCount,
            int lowConfidenceCount,
            double meanGapIntensity, int highIntensityGaps,
            int traitedNodeCount, int mergedNodeCount) {}

    private QualitySnapshot preQuality, postQuality;

    @BeforeAll
    void importAndGestate() throws IOException {
        var engramPath = resolveEngramPath();
        assumeTrue(Files.exists(engramPath), "Darwin engram not found at " + engramPath);

        String projectId = System.getenv("ANTHROPIC_VERTEX_PROJECT_ID");
        assumeTrue(projectId != null && !projectId.isBlank(), "ANTHROPIC_VERTEX_PROJECT_ID not set");

        mindMap = new InMemoryMindMapStore();
        memory = new InMemoryMemoryStore(PRINCIPAL);
        caps = new InMemoryCapsEngine();
        var registry = new CognitiveDefaultsRegistry();
        var importer = new EngramImporter(mindMap, memory, caps, registry);

        try (var is = Files.newInputStream(engramPath)) {
            importResult = importer.importEngram(is, CONFIG);
        }

        preNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000)).size();
        preEdges = countEdges();
        preMemories = importResult.memories();
        preQuality = captureQuality();

        // CAPS Initialization
        var defaults = registry.forAgent(AGENT);
        if (defaults.isPresent() && defaults.get().descriptor() != null) {
            var axes = defaults.get().descriptor().disposition();
            if (axes != null) {
                caps.initializeAgent(TENANT, AGENT, axes);
            }
        }

        // LLM-backed extractor
        var extractor = createExtractor(mindMap, projectId);

        // Consolidation — full pipeline including LLM phases
        var accessFrequency = InceptionConsolidationFactory.accessFrequency(mindMap);
        var surfacing = InceptionConsolidationFactory.surfacingAggregation(mindMap, memory);
        var retokenise = InceptionConsolidationFactory.retokenisation(memory, mindMap);
        var experience = InceptionConsolidationFactory.experienceConsolidation(memory, mindMap);
        var subThought = InceptionConsolidationFactory.subThoughtConsolidation(memory, mindMap);
        var classifier = new RuleBasedSituationClassifier(caps.topology());
        var behavioural = InceptionConsolidationFactory.behavioralSynthesis(mindMap, caps, classifier, 50);
        var merge = InceptionConsolidationFactory.mergeDetection(mindMap);
        var recurring = InceptionConsolidationFactory.recurringThought(memory, mindMap);
        var schema = InceptionConsolidationFactory.schemaDiscovery(mindMap);
        var contradictionResolution = InceptionConsolidationFactory.contradictionResolution(mindMap);
        var enrichment = InceptionConsolidationFactory.knowledgeEnrichment(mindMap, extractor);
        var goalResolution = InceptionConsolidationFactory.goalResolution(mindMap);
        var goalAffect = InceptionConsolidationFactory.goalAffect(mindMap);
        var goalPriority = InceptionConsolidationFactory.goalPrioritization(mindMap);
        var confidenceCalibration = InceptionConsolidationFactory.confidenceCalibration(mindMap, memory);
        var snapshotConfig = new io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernSnapshotConfig(
                io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernSnapshotDepth.CURRENT_ONLY, 10);
        var concernWriter = new io.casehub.neocortex.mindmap.intelligence.consolidation.ConcernWriter(mindMap, snapshotConfig);
        var concernApplication = InceptionConsolidationFactory.concernApplication(mindMap, concernWriter);
        var qualityInspection = InceptionConsolidationFactory.qualityInspection(mindMap, memory);
        qualityInspection.setConcernWriter(concernWriter);
        var qualityRemediation = InceptionConsolidationFactory.qualityRemediation(qualityInspection, mindMap, extractor, concernWriter);

        List<ConsolidationPhase> phases = List.of(
                accessFrequency,         // @Priority(10)
                surfacing,               // @Priority(12)
                retokenise,              // @Priority(12)
                experience,              // @Priority(15)
                subThought,              // @Priority(16)
                behavioural,             // @Priority(19)
                merge,                   // @Priority(24)
                recurring,               // @Priority(25)
                schema,                  // @Priority(26)
                contradictionResolution, // @Priority(28)
                enrichment,              // @Priority(30) — LLM
                goalResolution,          // @Priority(35)
                goalAffect,              // @Priority(37)
                goalPriority,            // @Priority(38)
                confidenceCalibration,   // @Priority(44)
                concernApplication,      // @Priority(49)
                qualityInspection,       // @Priority(50)
                qualityRemediation       // @Priority(51) — LLM
        );

        for (int pass = 0; pass < CONSOLIDATION_PASSES; pass++) {
            System.out.printf("=== Consolidation pass %d/%d ===%n", pass + 1, CONSOLIDATION_PASSES);
            for (var phase : phases) {
                System.out.printf("  [%s] running...%n", phase.name());
                phase.beginTick();
                phase.run(TENANT, List.of());
                System.out.printf("  [%s] done%n", phase.name());
            }
        }

        // Post-gestation metrics
        postNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000)).size();
        postEdges = countEdges();
        postMemories = memory.scan(
                new MemoryScanRequest(TENANT, null, null, null, 100_000, null)).size();
        cognitiveNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000)
                .withType(SubgraphTypes.COGNITIVE)).size();
        behavioralNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000)
                .withType(SubgraphTypes.BEHAVIORAL)).size();

        postQuality = captureQuality();

        printReport();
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
        var subgraphs = mindMap.listSubgraphs(TENANT);
        int orphans = 0, lowConfidence = 0, traited = 0, merged = 0, singletonContradictions = 0;

        for (var sg : subgraphs) {
            orphans += MindMapAnalyzer.orphanNodes(mindMap, sg.id(), TENANT).size();
            var clusters = MindMapAnalyzer.contradictions(mindMap, sg.id(), TENANT);
            singletonContradictions += (int) clusters.stream()
                    .filter(c -> SINGLETON_CARDINALITY_TYPES.contains(c.edgeType()))
                    .count();
            lowConfidence += MindMapAnalyzer.lowConfidenceCluster(mindMap, sg.id(), TENANT, 0.3).lowConfidence();
        }

        var allNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000));
        int totalNodes = allNodes.size();
        for (var node : allNodes) {
            if (!node.traits().isEmpty()) traited++;
            if (node.properties().containsKey("merged_from")) merged++;
        }

        var gapDetector = new InformationGapDetector(mindMap);
        var gaps = gapDetector.detectGaps(TENANT, null);
        double meanGap = gaps.stream().mapToDouble(InformationGapScore::gapIntensity).average().orElse(0.0);
        int highGaps = (int) gaps.stream().filter(g -> g.gapIntensity() > 0.5).count();

        double orphanRatio = totalNodes > 0 ? (double) orphans / totalNodes : 0.0;
        return new QualitySnapshot(orphans, totalNodes, orphanRatio, singletonContradictions,
                lowConfidence, meanGap, highGaps, traited, merged);
    }

    private void printReport() {
        System.out.println();
        System.out.println("=== Full Gestation Report: Darwin (with LLM) ===");
        System.out.println();
        System.out.println("--- Volume ---");
        System.out.printf("Pre:  Nodes: %d, Edges: %d, Memories: %d%n", preNodes, preEdges, preMemories);
        System.out.printf("Post: Nodes: %d (+%d), Edges: %d (+%d), Memories: %d (+%d)%n",
                postNodes, postNodes - preNodes, postEdges, postEdges - preEdges,
                postMemories, postMemories - preMemories);
        System.out.printf("Graduated (COGNITIVE): %d, Attractors (BEHAVIORAL): %d%n",
                cognitiveNodes, behavioralNodes);
        System.out.println();
        System.out.println("--- Quality ---");
        System.out.printf("  %-30s %10s %10s %10s%n", "Metric", "Pre", "Post", "Delta");
        printMetric("Orphan ratio %", (int)(preQuality.orphanRatio * 100), (int)(postQuality.orphanRatio * 100));
        printMetric("Singleton contradictions", preQuality.singletonContradictionCount, postQuality.singletonContradictionCount);
        printMetric("Low confidence (<0.3)", preQuality.lowConfidenceCount, postQuality.lowConfidenceCount);
        printMetric("Nodes with traits", preQuality.traitedNodeCount, postQuality.traitedNodeCount);
        printMetric("Mean gap intensity %", (int)(preQuality.meanGapIntensity * 100), (int)(postQuality.meanGapIntensity * 100));
        printMetric("High-intensity gaps (>0.5)", preQuality.highIntensityGaps, postQuality.highIntensityGaps);
        System.out.println("================================================");
        System.out.println();
    }

    private static void printMetric(String name, int pre, int post) {
        int delta = post - pre;
        String sign = delta > 0 ? "+" : "";
        System.out.printf("  %-30s %10d %10d %10s%n", name, pre, post, sign + delta);
    }

    private static Path resolveEngramPath() {
        var fromRoot = Path.of("biographies/darwin/engram.json");
        if (Files.exists(fromRoot)) return fromRoot;
        var fromModule = Path.of("../biographies/darwin/engram.json");
        return Files.exists(fromModule) ? fromModule : fromRoot;
    }

    // ===========================
    // LLM provider wiring
    // ===========================

    private static MindMapExtractor createExtractor(InMemoryMindMapStore store, String projectId) {
        var props = new ClaudeAgentProperties() {
            @Override public Optional<String> binaryPath() { return Optional.empty(); }
            @Override public Duration defaultTimeout() { return Duration.ofMinutes(5); }
            @Override public int maxConcurrentSessions() { return 10; }
        };
        var env = Map.of(
                "CLAUDE_CODE_USE_VERTEX", "1",
                "ANTHROPIC_VERTEX_PROJECT_ID", projectId,
                "ANTHROPIC_VERTEX_REGION", System.getenv().getOrDefault("ANTHROPIC_VERTEX_REGION", "us-east5"));
        var client = new ClaudeAgentClient(props, env);
        var backend = new ClaudeAgentProvider(client);
        AgentProvider provider = new AgentProvider() {
            @Override public io.smallrye.mutiny.Multi<io.casehub.platform.agent.AgentEvent> invoke(
                    io.casehub.platform.agent.AgentSessionConfig config) { return backend.invoke(config); }
            @Override public io.casehub.platform.agent.AgentSession openSession(
                    io.casehub.platform.agent.AgentSessionInit init) { return backend.openSession(init); }
        };
        Instance<AgentProvider> agentInstance = satisfiedInstance(provider);
        return new MindMapExtractor(store, agentInstance,
                unsatisfiedInstance(), unsatisfiedInstance(), unsatisfiedInstance());
    }

    @SuppressWarnings("unchecked")
    private static <T> Instance<T> satisfiedInstance(T value) {
        return new Instance<>() {
            @Override public T get() { return value; }
            @Override public boolean isUnsatisfied() { return false; }
            @Override public boolean isResolvable() { return true; }
            @Override public boolean isAmbiguous() { return false; }
            @Override public Instance<T> select(java.lang.annotation.Annotation... q) { return this; }
            @Override public <U extends T> Instance<U> select(Class<U> s, java.lang.annotation.Annotation... q) { throw new UnsupportedOperationException(); }
            @Override public <U extends T> Instance<U> select(jakarta.enterprise.util.TypeLiteral<U> s, java.lang.annotation.Annotation... q) { throw new UnsupportedOperationException(); }
            @Override public void destroy(T i) {}
            @Override public Handle<T> getHandle() { throw new UnsupportedOperationException(); }
            @Override public Iterable<Handle<T>> handles() { throw new UnsupportedOperationException(); }
            @Override public java.util.Iterator<T> iterator() { return java.util.List.of(value).iterator(); }
        };
    }

    @SuppressWarnings("unchecked")
    private static <T> Instance<T> unsatisfiedInstance() {
        return new Instance<>() {
            @Override public T get() { throw new IllegalStateException("unsatisfied"); }
            @Override public boolean isUnsatisfied() { return true; }
            @Override public boolean isResolvable() { return false; }
            @Override public boolean isAmbiguous() { return false; }
            @Override public Instance<T> select(java.lang.annotation.Annotation... q) { return this; }
            @Override public <U extends T> Instance<U> select(Class<U> s, java.lang.annotation.Annotation... q) { throw new UnsupportedOperationException(); }
            @Override public <U extends T> Instance<U> select(jakarta.enterprise.util.TypeLiteral<U> s, java.lang.annotation.Annotation... q) { throw new UnsupportedOperationException(); }
            @Override public void destroy(T i) {}
            @Override public Handle<T> getHandle() { throw new UnsupportedOperationException(); }
            @Override public Iterable<Handle<T>> handles() { throw new UnsupportedOperationException(); }
            @Override public java.util.Iterator<T> iterator() { return java.util.Collections.emptyIterator(); }
        };
    }

    // ===========================
    // Quality assertions
    // ===========================

    @Nested
    class QualityComparison {

        @Test
        void orphanRatioImproves() {
            assertThat(postQuality.orphanRatio)
                    .as("orphan ratio should improve with LLM enrichment")
                    .isLessThan(preQuality.orphanRatio);
            assertThat(postQuality.orphanRatio)
                    .as("orphan ratio should meet acceptance criterion")
                    .isLessThanOrEqualTo(0.55);
        }

        @Test
        void singletonContradictionsResolved() {
            assertThat(postQuality.singletonContradictionCount)
                    .as("singleton contradictions should be zero")
                    .isEqualTo(0);
        }

        @Test
        void noHighIntensityGaps() {
            assertThat(postQuality.highIntensityGaps)
                    .as("no entity node should have gap intensity > 0.5")
                    .isEqualTo(0);
        }

        @Test
        void meanGapIntensityBounded() {
            assertThat(postQuality.meanGapIntensity)
                    .as("mean gap intensity on entity nodes should stay below 0.5")
                    .isLessThan(0.5);
        }

        @Test
        void traitCoverageImproves() {
            assertThat(postQuality.traitedNodeCount)
                    .as("nodes with traits should increase")
                    .isGreaterThan(preQuality.traitedNodeCount);
        }

        @Test
        void edgesIncrease() {
            assertThat(postEdges)
                    .as("edges should increase with enrichment")
                    .isGreaterThan(preEdges);
        }

        @Test
        void experienceGraduation() {
            assertThat(cognitiveNodes)
                    .as("graduated COGNITIVE nodes")
                    .isGreaterThan(0);
        }

        @Test
        void behavioralCrystallisation() {
            assertThat(behavioralNodes)
                    .as("BEHAVIORAL attractor count")
                    .isGreaterThan(10);
        }
    }
}
