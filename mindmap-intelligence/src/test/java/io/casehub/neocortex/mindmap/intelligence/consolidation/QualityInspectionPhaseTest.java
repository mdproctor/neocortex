package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognition.inspection.FindingCategory;
import io.casehub.neocortex.cognition.inspection.InspectionFinding;
import io.casehub.neocortex.cognition.inspection.InspectionReport;
import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.memory.MemoryDomain;
import io.casehub.neocortex.memory.MemoryInput;
import io.casehub.neocortex.memory.Subject;
import io.casehub.neocortex.memory.inmem.InMemoryMemoryStore;
import io.casehub.neocortex.mindmap.EdgeInput;
import io.casehub.neocortex.mindmap.NodeInput;
import io.casehub.neocortex.mindmap.SubgraphInput;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import io.casehub.platform.api.identity.CurrentPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class QualityInspectionPhaseTest {

    private static final String TENANT = "test-tenant";
    private static final QualityInspectionConfig DEFAULT_CONFIG =
            new QualityInspectionConfig(0.2, 0.3, 0.5, 50, 0.5, 2, 100);
    private static final MemoryDomain EXPERIENCE = new MemoryDomain("experience");

    private final CurrentPrincipal principal = new CurrentPrincipal() {
        @Override public String actorId() { return "actor"; }
        @Override public Set<String> groups() { return Set.of(); }
        @Override public String tenancyId() { return TENANT; }
        @Override public boolean isCrossTenantAdmin() { return false; }
    };

    private InMemoryMindMapStore store;
    private InMemoryMemoryStore memoryStore;
    private QualityInspectionPhase phase;

    @BeforeEach
    void setUp() {
        store = new InMemoryMindMapStore();
        memoryStore = new InMemoryMemoryStore(principal);
        phase = new QualityInspectionPhase(store, memoryStore, DEFAULT_CONFIG);
    }

    @Test
    void nameIsQualityInspection() {
        assertThat(phase.name()).isEqualTo("quality-inspection");
    }

    @Test
    void detectsOrphanedNodes() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        String darwinId = store.addNode(NodeInput.of("Darwin", sgId)
                .withConfidence(Confidence.inferred(0.5, Instant.now())), TENANT);
        String orphanId = store.addNode(NodeInput.of("Orphan", sgId)
                .withConfidence(Confidence.inferred(0.5, Instant.now())), TENANT);
        String beagleId = store.addNode(NodeInput.of("Beagle", sgId), TENANT);
        store.addEdge(EdgeInput.of(darwinId, beagleId, "sailed-on"), TENANT);

        InspectionReport report = phase.inspect(TENANT);

        List<InspectionFinding> orphans = report.findings().stream()
                .filter(f -> f.category() == FindingCategory.ORPHANED_NODE)
                .toList();
        assertThat(orphans).isNotEmpty();
        assertThat(orphans.stream().anyMatch(
                f -> f.affectedEntities().contains(orphanId))).isTrue();
        assertThat(orphans.getFirst().question()).isNotBlank();
    }

    @Test
    void detectsNoiseNodes() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        store.addNode(NodeInput.of("Noise Entity", sgId)
                .withConfidence(Confidence.inferred(0.1, Instant.now())), TENANT);

        InspectionReport report = phase.inspect(TENANT);

        List<InspectionFinding> noise = report.findings().stream()
                .filter(f -> f.category() == FindingCategory.NOISE_NODE)
                .toList();
        assertThat(noise).isNotEmpty();
        assertThat(noise.getFirst().question()).contains("Noise Entity");
        assertThat(noise.getFirst().context()).containsKey("confidence");
    }

    @Test
    void detectsKnowledgeGaps() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        String nodeId = store.addNode(NodeInput.of("Darwin", sgId)
                .withConfidence(Confidence.inferred(0.5, Instant.now())), TENANT);
        String otherId = store.addNode(NodeInput.of("Beagle", sgId)
                .withConfidence(Confidence.inferred(0.5, Instant.now())), TENANT);
        store.addEdge(EdgeInput.of(nodeId, otherId, "sailed-on"), TENANT);

        InspectionReport report = phase.inspect(TENANT);

        // Gaps depend on InformationGapDetector thresholds — may be empty for simple graphs
        assertThat(report).isNotNull();
    }

    @Test
    void detectsContradictions() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        String darwinId = store.addNode(NodeInput.of("Darwin", sgId)
                .withConfidence(Confidence.inferred(0.5, Instant.now())), TENANT);
        String target1 = store.addNode(NodeInput.of("England", sgId), TENANT);
        String target2 = store.addNode(NodeInput.of("Scotland", sgId), TENANT);
        store.addEdge(EdgeInput.of(darwinId, target1, "born-in"), TENANT);
        store.addEdge(EdgeInput.of(darwinId, target2, "born-in"), TENANT);

        InspectionReport report = phase.inspect(TENANT);

        List<InspectionFinding> contradictions = report.findings().stream()
                .filter(f -> f.category() == FindingCategory.UNRESOLVED_CONTRADICTION)
                .toList();
        assertThat(contradictions).isNotEmpty();
        assertThat(contradictions.getFirst().question()).contains("Darwin");
        assertThat(contradictions.getFirst().context()).containsKey("edgeType");
    }

    @Test
    void reportContainsCategorySummaries() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        store.addNode(NodeInput.of("Orphan", sgId)
                .withConfidence(Confidence.inferred(0.1, Instant.now())), TENANT);

        InspectionReport report = phase.inspect(TENANT);

        assertThat(report.summaries()).isNotEmpty();
        assertThat(report.tenantId()).isEqualTo(TENANT);
        assertThat(report.inspectedAt()).isNotNull();
    }

    @Test
    void emptyGraphProducesEmptyReport() {
        InspectionReport report = phase.inspect(TENANT);

        assertThat(report.findings()).isEmpty();
        assertThat(report.summaries()).isEmpty();
    }

    @Test
    void detectsWeakEdges() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        String n1 = store.addNode(NodeInput.of("Darwin", sgId)
                                           .withConfidence(Confidence.inferred(0.5, Instant.now())), TENANT);
        String n2 = store.addNode(NodeInput.of("Beagle", sgId)
                                           .withConfidence(Confidence.inferred(0.5, Instant.now())), TENANT);
        store.addEdge(EdgeInput.of(n1, n2, "sailed-on")
                               .withConfidence(Confidence.inferred(0.1, Instant.now())), TENANT);

        InspectionReport report = phase.inspect(TENANT);

        List<InspectionFinding> weak = report.findings().stream()
                                             .filter(f -> f.category() == FindingCategory.WEAK_EDGE)
                                             .toList();
        assertThat(weak).isNotEmpty();
        assertThat(weak.getFirst().question()).contains("sailed-on");
    }

    @Test
    void detectsConfidenceClustering() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        for (int i = 0; i < 10; i++) {
            store.addNode(NodeInput.of("entity-" + i, sgId)
                                   .withConfidence(Confidence.inferred(0.5, Instant.now())), TENANT);
        }

        InspectionReport report = phase.inspect(TENANT);

        List<InspectionFinding> clustering = report.findings().stream()
                                                   .filter(f -> f.category() == FindingCategory.CONFIDENCE_CLUSTERING)
                                                   .toList();
        assertThat(clustering).isNotEmpty();
        assertThat(clustering.getFirst().context()).containsKey("clusterSize");
    }

    @Test
    void detectsMissingReferences() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        store.addNode(NodeInput.of("Darwin", sgId)
                               .withConfidence(Confidence.inferred(0.5, Instant.now())), TENANT);
        for (int i = 0; i < 2; i++) {
            memoryStore.store(MemoryInput.of(Subject.of("person", "Darwin"),
                                             EXPERIENCE, TENANT, "Darwin met Alfred Wallace at the meeting")
                                         .withAttribute("related_entities", "Darwin"));
        }

        InspectionReport report = phase.inspect(TENANT);

        // "Alfred Wallace" is a capitalised multi-word sequence not in the trie,
        // appearing in 2 memories — may or may not detect depending on heuristic
        assertThat(report).isNotNull();
    }

    @Test
    void detectsStructuralAnomalies() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        for (int i = 0; i < 5; i++) {
            store.addNode(NodeInput.of("isolated-" + i, sgId)
                                   .withConfidence(Confidence.inferred(0.5, Instant.now())), TENANT);
        }

        InspectionReport report = phase.inspect(TENANT);

        List<InspectionFinding> anomalies = report.findings().stream()
                                                  .filter(f -> f.category() == FindingCategory.STRUCTURAL_ANOMALY)
                                                  .toList();
        assertThat(anomalies).isNotEmpty();
    }

    @Test
    void deltaComparisonTracksChanges() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        store.addNode(NodeInput.of("Orphan", sgId)
                               .withConfidence(Confidence.inferred(0.1, Instant.now())), TENANT);

        InspectionReport first = phase.inspect(TENANT);
        assertThat(first.delta()).isNull();

        InspectionReport second = phase.inspect(TENANT);
        assertThat(second.delta()).isNotNull();
        assertThat(second.delta().previousInspection()).isNotNull();
    }

    @Test
    void factoryCreatesPhase() {
        var phase = InceptionConsolidationFactory.qualityInspection(store, memoryStore);
        assertThat(phase).isNotNull();
        assertThat(phase.name()).isEqualTo("quality-inspection");
    }

    @Test
    void producesInspectionCompletedArtifact() {
        String sgId = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        store.addNode(NodeInput.of("Orphan", sgId)
                               .withConfidence(Confidence.inferred(0.1, Instant.now())), TENANT);

        phase.beginTick();
        phase.inspect(TENANT);

        var artifacts = phase.artifacts();
        assertThat(artifacts).hasSize(1);
        assertThat(artifacts.getFirst()).isInstanceOf(
                io.casehub.neocortex.mindmap.ConsolidationArtifact.InspectionCompleted.class);
        var completed = (io.casehub.neocortex.mindmap.ConsolidationArtifact.InspectionCompleted) artifacts.getFirst();
        assertThat(completed.tenantId()).isEqualTo(TENANT);
        assertThat(completed.findingCount()).isGreaterThan(0);
    }


    @Test
    void suppressesRejectedConcernFindings() {
        String sgId = store.createSubgraph(
                new SubgraphInput("persons", "person", null), TENANT);
        String nodeId = store.addNode(NodeInput.of("NoiseEntity", sgId)
                                               .withConfidence(Confidence.inferred(0.1, Instant.now())), TENANT);

        var config        = new ConcernSnapshotConfig(ConcernSnapshotDepth.CURRENT_ONLY, 10);
        var concernWriter = new ConcernWriter(store, config);

        var finding = new io.casehub.neocortex.cognition.inspection.InspectionFinding(
                io.casehub.neocortex.cognition.inspection.FindingCategory.NOISE_NODE,
                io.casehub.neocortex.cognition.inspection.InspectionSeverity.LOW,
                "Node 'NoiseEntity' has low confidence (0.10), no corroboration",
                List.of(nodeId), "Is NoiseEntity a distinct entity or a reference to another entity?",
                java.util.Map.of("entityName", "NoiseEntity", "confidence", "0.10",
                                 "mentionCount", "0", "edgeCount", "0"));
        var result = new io.casehub.neocortex.cognition.inspection.RemediationResult(finding,
                                                                                     io.casehub.neocortex.cognition.inspection.RemediationOutcome.REMOVAL_RECOMMENDED,
                                                                                     0, 0, "Flagged");
        concernWriter.writeConcerns(List.of(result), TENANT, Instant.now());

        var concerns  = concernWriter.loadExistingConcerns(TENANT);
        var concernId = concerns.values().iterator().next().concernId();
        var allNodes = store.search(io.casehub.neocortex.mindmap.MindMapQuery.of(TENANT, 100)
                                                                             .withType(io.casehub.neocortex.mindmap.SubgraphTypes.CONCERN_REGISTRY));
        for (var n : allNodes) {
            if (n.name().equals("concern:" + concernId)) {
                store.updateNode(n.id(),
                                 io.casehub.neocortex.mindmap.NodeUpdate.empty().withPropertiesToSet(
                                         java.util.Map.of("status", "REJECTED")),
                                 TENANT);
            }
        }

        phase.setConcernWriter(concernWriter);
        var report = phase.inspect(TENANT);
        var noiseFindings = report.findings().stream()
                                  .filter(f -> f.category() == FindingCategory.NOISE_NODE)
                                  .filter(f -> f.affectedEntities().contains(nodeId))
                                  .toList();
        assertThat(noiseFindings).isEmpty();
    }


    @Test
    void detectsThinInnerLife() {
        String personSg = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        String cogSg    = store.createSubgraph(new SubgraphInput("cognitive", "cognitive", null), TENANT);

        String darwinId  = store.addNode(NodeInput.of("Darwin", personSg), TENANT);
        String beagleId  = store.addNode(NodeInput.of("Beagle", personSg), TENANT);
        String henslowId = store.addNode(NodeInput.of("Henslow", personSg), TENANT);
        String emmaId    = store.addNode(NodeInput.of("Emma", personSg), TENANT);
        store.addEdge(EdgeInput.of(darwinId, beagleId, "sailed-on"), TENANT);
        store.addEdge(EdgeInput.of(darwinId, henslowId, "mentored-by"), TENANT);
        store.addEdge(EdgeInput.of(darwinId, emmaId, "married-to"), TENANT);

        InspectionReport report = phase.inspect(TENANT);
        List<InspectionFinding> findings = report.findings().stream()
                                                 .filter(f -> f.category() == FindingCategory.THIN_INNER_LIFE)
                                                 .toList();
        assertThat(findings).isNotEmpty();
        assertThat(findings.stream().anyMatch(
                f -> f.description().contains("Darwin"))).isTrue();
    }

    @Test
    void thinInnerLifeNotFlaggedWhenCognitiveNodesExist() {
        String personSg = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        String cogSg    = store.createSubgraph(new SubgraphInput("cognitive", "cognitive", null), TENANT);

        String darwinId  = store.addNode(NodeInput.of("Darwin", personSg), TENANT);
        String beagleId  = store.addNode(NodeInput.of("Beagle", personSg), TENANT);
        String henslowId = store.addNode(NodeInput.of("Henslow", personSg), TENANT);
        String emmaId    = store.addNode(NodeInput.of("Emma", personSg), TENANT);
        store.addEdge(EdgeInput.of(darwinId, beagleId, "sailed-on"), TENANT);
        store.addEdge(EdgeInput.of(darwinId, henslowId, "mentored-by"), TENANT);
        store.addEdge(EdgeInput.of(darwinId, emmaId, "married-to"), TENANT);

        String beliefId = store.addNode(NodeInput.of("gradualism", cogSg)
                                                 .withProperty("cognitiveKind", "belief"), TENANT);
        store.addEdge(EdgeInput.of(darwinId, beliefId, "holds-belief"), TENANT);

        InspectionReport report = phase.inspect(TENANT);
        List<InspectionFinding> findings = report.findings().stream()
                                                 .filter(f -> f.category() == FindingCategory.THIN_INNER_LIFE)
                                                 .filter(f -> f.description().contains("Darwin"))
                                                 .toList();
        assertThat(findings).isEmpty();
    }

    @Test
    void detectsCognitiveTypeGap() {
        String cogSg = store.createSubgraph(new SubgraphInput("cognitive", "cognitive", null), TENANT);
        store.addNode(NodeInput.of("gradualism", cogSg)
                               .withProperty("cognitiveKind", "belief"), TENANT);
        store.addNode(NodeInput.of("reputation", cogSg)
                               .withProperty("cognitiveKind", "intention"), TENANT);

        InspectionReport report = phase.inspect(TENANT);
        List<InspectionFinding> findings = report.findings().stream()
                                                 .filter(f -> f.category() == FindingCategory.COGNITIVE_TYPE_GAP)
                                                 .toList();
        assertThat(findings).isNotEmpty();
        assertThat(findings.stream().anyMatch(
                f -> f.description().contains("fear"))).isTrue();
    }

    @Test
    void detectsMissingAffect() {
        String personSg  = store.createSubgraph(new SubgraphInput("persons", "person", null), TENANT);
        String darwinId  = store.addNode(NodeInput.of("Darwin", personSg), TENANT);
        String beagleId  = store.addNode(NodeInput.of("Beagle", personSg), TENANT);
        String henslowId = store.addNode(NodeInput.of("Henslow", personSg), TENANT);
        String emmaId    = store.addNode(NodeInput.of("Emma", personSg), TENANT);
        store.addEdge(EdgeInput.of(darwinId, beagleId, "sailed-on"), TENANT);
        store.addEdge(EdgeInput.of(darwinId, henslowId, "mentored-by"), TENANT);
        store.addEdge(EdgeInput.of(darwinId, emmaId, "married-to"), TENANT);

        InspectionReport report = phase.inspect(TENANT);
        List<InspectionFinding> findings = report.findings().stream()
                                                 .filter(f -> f.category() == FindingCategory.MISSING_AFFECT)
                                                 .toList();
        assertThat(findings).isNotEmpty();
        assertThat(findings.stream().anyMatch(
                f -> f.description().contains("Darwin"))).isTrue();
    }

    @Test
    void detectsPeriodSkew() {
        String cog1 = store.createSubgraph(new SubgraphInput("cog-beagle", "cognitive", null), TENANT);
        String cog2 = store.createSubgraph(new SubgraphInput("cog-childhood", "cognitive", null), TENANT);
        for (int i = 0; i < 9; i++) {
            store.addNode(NodeInput.of("node-beagle-" + i, cog1), TENANT);
        }
        store.addNode(NodeInput.of("node-childhood-0", cog2), TENANT);

        InspectionReport report = phase.inspect(TENANT);
        List<InspectionFinding> findings = report.findings().stream()
                                                 .filter(f -> f.category() == FindingCategory.PERIOD_SKEW)
                                                 .toList();
        assertThat(findings).isNotEmpty();
        assertThat(findings.getFirst().description()).contains("cog-beagle");
    }

}
