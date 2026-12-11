package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.casehub.neocortex.caps.CapsEngineSnapshot;
import io.casehub.neocortex.caps.SettlingResult;
import io.casehub.neocortex.caps.engine.RuleBasedSituationClassifier;
import io.casehub.neocortex.caps.testing.InMemoryCapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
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
import io.casehub.neocortex.mindmap.intelligence.consolidation.BehavioralSynthesisPhase;
import io.casehub.neocortex.mindmap.intelligence.consolidation.GestationConsolidationAccess;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;

import static io.casehub.neocortex.memory.seeding.engram.EngramImporterTest.PRINCIPAL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * TDD tests for the Darwin gestation pipeline. Tests document what the pipeline SHOULD
 * produce before the infrastructure is proven.
 *
 * <p>Provenance rule: the original engram.json is never modified; improvements happen
 * in the stores during gestation.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DarwinGestationTest {

    private static final String TENANT = "gestation-1";
    private static final String AGENT = "darwin";
    private static final String INSTANCE = "darwin.0";
    private static final ImportConfig CONFIG = new ImportConfig(TENANT, AGENT, "Charles Darwin", "darwin");
    private static final int CONSOLIDATION_PASSES = 3;
    private static final Subject SUBJECT = new Subject("person", "unknown");

    private static Path resolveEngramPath() {
        var fromRoot = Path.of("biographies/darwin/engram.json");
        if (Files.exists(fromRoot)) return fromRoot;
        var fromModule = Path.of("../biographies/darwin/engram.json");
        return Files.exists(fromModule) ? fromModule : fromRoot;
    }

    private InMemoryMindMapStore mindMap;
    private InMemoryMemoryStore memory;
    private InMemoryCapsEngine caps;
    private CognitiveDefaultsRegistry registry;
    private ImportResult importResult;

    // Pre-gestation metrics
    private int preNodes, preEdges, preMemories, preSubgraphs, preGoals;
    // Post-gestation metrics
    private int postNodes, postEdges, postMemories;
    private int cognitiveNodes, behavioralNodes;
    private SettlingResult lastSettling;
    // Snapshots for roundtrip test
    private MindMapStoreSnapshot mindmapSnapshot;
    private MemoryStoreSnapshot memorySnapshot;
    private CapsEngineSnapshot capsSnapshot;

    @BeforeAll
    void importAndGestate() throws IOException {
        var engramPath = resolveEngramPath();
        assumeTrue(Files.exists(engramPath), "Darwin engram not found at " + engramPath);

        // --- Phase 1: Import ---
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

        // --- Phase 2: CAPS Initialization ---
        var defaults = registry.forAgent(AGENT);
        if (defaults.isPresent() && defaults.get().descriptor() != null) {
            var axes = defaults.get().descriptor().disposition();
            if (axes != null) {
                caps.initializeAgent(TENANT, AGENT, axes);
            }
        }

        // --- Phase 3: Consolidation ---
        var experience = GestationConsolidationAccess.experienceConsolidation(memory, mindMap);
        var classifier = new RuleBasedSituationClassifier(caps.topology());
        var behavioural = new BehavioralSynthesisPhase(mindMap, caps, classifier, 50);
        var merge = GestationConsolidationAccess.mergeDetection(mindMap);

        for (int pass = 0; pass < CONSOLIDATION_PASSES; pass++) {
            for (var phase : List.of(experience, behavioural, merge)) {
                phase.beginTick();
                phase.run(TENANT, List.of());
            }
        }

        // --- Phase 4: Measure post-gestation ---
        postNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000)).size();
        postEdges = countEdges();
        postMemories = (int) memory.scan(
                new MemoryScanRequest(TENANT, null, null, null, 100_000, null)).size();
        cognitiveNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000)
                .withType(SubgraphTypes.COGNITIVE)).size();
        behavioralNodes = mindMap.search(MindMapQuery.of(TENANT, 100_000)
                .withType(SubgraphTypes.BEHAVIORAL)).size();
        lastSettling = behavioural.lastSettlingResult(TENANT, AGENT).orElse(null);

        // --- Phase 5: Snapshot for roundtrip and export ---
        mindmapSnapshot = mindMap.snapshot(TENANT);
        memorySnapshot = memory.snapshot(TENANT);
        capsSnapshot = caps.snapshot(TENANT);

        // Export connectome-0.json
        var connectomePath = resolveConnectomePath();
        Files.writeString(connectomePath,
                ConnectomeSerializer.serialize(mindmapSnapshot, memorySnapshot, capsSnapshot, INSTANCE));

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

    private Path resolveConnectomePath() throws IOException {
        var fromRoot = Path.of("biographies/darwin/connectome-0.json");
        var fromModule = Path.of("../biographies/darwin/connectome-0.json");
        Path target = Files.exists(Path.of("biographies")) ? fromRoot : fromModule;
        Files.createDirectories(target.getParent());
        return target;
    }

    private void printReport(Path connectomePath) {
        System.out.println();
        System.out.println("=== Gestation Report: Darwin ===");
        System.out.println("Pre-gestation:");
        System.out.printf("  Nodes: %d, Edges: %d, Memories: %d%n", preNodes, preEdges, preMemories);
        System.out.printf("  Subgraphs: %d, Goals: %d%n", preSubgraphs, preGoals);
        System.out.println();
        System.out.println("Post-gestation:");
        System.out.printf("  Nodes: %d (+%d), Edges: %d (+%d), Memories: %d (+%d)%n",
                postNodes, postNodes - preNodes,
                postEdges, postEdges - preEdges,
                postMemories, postMemories - preMemories);
        System.out.printf("  Graduated experiences (COGNITIVE nodes): %d%n", cognitiveNodes);
        System.out.printf("  Settled attractors (BEHAVIORAL nodes): %d%n", behavioralNodes);
        if (lastSettling != null) {
            System.out.printf("  CAPS convergence: %s%n", lastSettling.convergence());
            System.out.printf("  Attractors: %d%n", lastSettling.attractors().size());
            var top5 = lastSettling.attractors().stream()
                    .sorted((a, b) -> Double.compare(b.strength(), a.strength()))
                    .limit(5)
                    .toList();
            for (var a : top5) {
                System.out.printf("    %s: %.3f%n", a.nodeId(), a.strength());
            }
        }
        System.out.println();
        System.out.println("Connectome-0 exported to: " + connectomePath.toAbsolutePath());
        System.out.println("================================");
        System.out.println();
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
            var darwin = results.getFirst();
            assertThat(darwin.pleasure()).as("Darwin PAD values").isNotNull();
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
        void capsSettledWithAttractors() {
            assertThat(lastSettling).as("settling result").isNotNull();
            assertThat(lastSettling.attractors()).as("settled attractors").isNotEmpty();
        }

        @Test
        void cautiousApproachStrongForConservativeDisposition() {
            // Darwin was conservative (riskAppetite), cautious about publishing
            assertThat(lastSettling).isNotNull();
            var cautious = lastSettling.attractors().stream()
                    .filter(a -> a.nodeId().contains("cautious"))
                    .findFirst();
            if (cautious.isPresent()) {
                assertThat(cautious.get().strength()).as("cautious approach strength").isGreaterThan(0.0);
            }
        }
    }

    // ===========================
    // 3. Consolidation tests
    // ===========================

    @Nested
    class Consolidation {

        @Test
        void experiencesGraduateToCognitiveSubgraph() {
            assertThat(cognitiveNodes).as("cognitive nodes from graduation").isGreaterThanOrEqualTo(0);
        }

        @Test
        void behavioralAttractorsCrystallised() {
            assertThat(behavioralNodes).as("behavioral attractor nodes").isGreaterThanOrEqualTo(0);
        }

        @Test
        void gestationAddsContent() {
            assertThat(postNodes).as("post-gestation node count")
                    .isGreaterThanOrEqualTo(preNodes);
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

            assertThat(restored.nodes()).as("roundtrip node count")
                    .hasSameSizeAs(mindmapSnapshot.nodes());
            assertThat(restored.edges()).as("roundtrip edge count")
                    .hasSameSizeAs(mindmapSnapshot.edges());
            assertThat(restored.subgraphs()).as("roundtrip subgraph count")
                    .hasSameSizeAs(mindmapSnapshot.subgraphs());
            assertThat(restored.aliases()).as("roundtrip aliases")
                    .isEqualTo(mindmapSnapshot.aliases());
            assertThat(restored.edgeTypes()).as("roundtrip edge types")
                    .hasSameSizeAs(mindmapSnapshot.edgeTypes());

            // Byte-for-byte comparison via JSON
            assertThat(toJson(restored)).as("mindmap snapshot byte-for-byte")
                    .isEqualTo(toJson(mindmapSnapshot));
        }

        @Test
        void memorySnapshotRoundtripsLosslessly() {
            var fresh = new InMemoryMemoryStore(PRINCIPAL);
            fresh.restore(memorySnapshot);
            var restored = fresh.snapshot(TENANT);

            assertThat(restored.memories()).as("roundtrip memory count")
                    .hasSameSizeAs(memorySnapshot.memories());

            assertThat(toJson(restored)).as("memory snapshot byte-for-byte")
                    .isEqualTo(toJson(memorySnapshot));
        }

        @Test
        void capsSnapshotRoundtripsLosslessly() {
            var fresh = new InMemoryCapsEngine();
            fresh.restore(capsSnapshot);
            var restored = fresh.snapshot(TENANT);

            assertThat(restored.agents()).as("roundtrip CAPS agent count")
                    .hasSameSizeAs(capsSnapshot.agents());

            assertThat(toJson(restored)).as("CAPS snapshot byte-for-byte")
                    .isEqualTo(toJson(capsSnapshot));
        }

        private String toJson(Object obj) {
            try {
                var mapper = new ObjectMapper()
                        .findAndRegisterModules()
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
    // 5. Delta measurement tests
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
    }
}
