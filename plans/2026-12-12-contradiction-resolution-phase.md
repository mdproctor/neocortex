# ContradictionResolutionPhase Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use
> subagent-driven-development (recommended) or executing-plans to
> implement this plan task-by-task. Each task follows TDD
> (test-driven-development) and uses ide-tooling for structural
> editing. Steps use checkbox (`- [ ]`) syntax for tracking.

**Spec:** docs/specs/issue-1360-contradiction-resolution/2026-12-12-contradiction-resolution-phase-design.md
**Focal issue:** #1360 — ContradictionResolutionPhase
**Issue group:** #1360

**Goal:** Add a consolidation phase that resolves graph contradictions — first mechanically (subsumption, temporal, cardinality), then via targeted LLM re-extraction for remaining ambiguities.

**Architecture:** `ContradictionResolutionPhase` implements `ConsolidationPhase` at `@Priority(28)`, after MergeDetection (24) and SchemaDiscovery (26). Layer 1 resolves mechanically via graph traversal. Layer 2 constructs precise questions for LLM re-extraction via `SessionPipeline` using the same `ParallelLlmExecutor` pattern as `EdgeInferencePhase`. Unresolvable contradictions are removed with audit trail properties on the source node.

**Tech Stack:** Java 21, Quarkus CDI, Jackson for JSON parsing, `SessionPipeline` / `ParallelLlmExecutor` for LLM calls

## Global Constraints

- Java 21 source (Java 26 JVM)
- Module: `mindmap-intelligence`
- Package: `io.casehub.neocortex.mindmap.intelligence.consolidation`
- TDD: failing test first, then implementation
- Use `MindMapConfidenceDefaults.forOrigin()` for new confidence values
- Use `removeEdge()` for edge removal (no edge supersession API exists)
- Use `updateNode()` with `NodeUpdate.empty().withPropertiesToSet()` for audit trail properties
- Existing pattern: follow `EdgeInferencePhase` for LLM interaction, `MergeDetectionPhase` for phase structure

---

## Batch 1: Mechanical resolution — Layer 1

### Task 1: ContradictionResolutionPhase skeleton + mechanical tests

**Files:**
- Create: `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/consolidation/ContradictionResolutionPhase.java`
- Create: `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/consolidation/ContradictionResolutionConfig.java`
- Create: `mindmap-intelligence/src/test/java/io/casehub/neocortex/mindmap/intelligence/consolidation/ContradictionResolutionPhaseTest.java`

**Interfaces:**
- Consumes: `ConsolidationPhase` SPI, `MindMapStore`, `MindMapAnalyzer.contradictions()`, `Instance<SessionPipeline>`
- Produces: `ContradictionResolutionPhase` — CDI-discovered consolidation phase with `run(tenantId, subgraphPriority)`

- [ ] **Step 1: Write failing tests for mechanical resolution**

Three test methods covering the three mechanical resolution paths. All use `InMemoryMindMapStore` with no `SessionPipeline` (Layer 1 only):

```java
package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.mindmap.*;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ContradictionResolutionPhaseTest {

    private static final String TENANT = "test-tenant";
    private static final Instant NOW = Instant.parse("2026-01-01T00:00:00Z");

    private InMemoryMindMapStore store;
    private ContradictionResolutionPhase phase;

    @BeforeEach
    void setUp() {
        store = new InMemoryMindMapStore();
        phase = new ContradictionResolutionPhase(store, null);
        store.createSubgraph(new SubgraphInput("person", "person", TENANT), TENANT);
    }

    @Test
    void subsumption_keepsSpecificEdge_removesGeneral() {
        // Darwin -> born-in -> Shrewsbury
        // Darwin -> born-in -> England
        // Shrewsbury -> located-in -> England  (subsumption link)
        // After resolution: born-in -> Shrewsbury kept, born-in -> England removed
        String darwin = store.addNode(
            new NodeInput("Charles Darwin", "person", "person", TENANT), TENANT);
        String shrewsbury = store.addNode(
            new NodeInput("Shrewsbury", "place", "person", TENANT), TENANT);
        String england = store.addNode(
            new NodeInput("England", "place", "person", TENANT), TENANT);

        store.addEdge(EdgeInput.of(darwin, shrewsbury, "born-in")
            .withConfidence(Confidence.stated(0.9, NOW)), TENANT);
        store.addEdge(EdgeInput.of(darwin, england, "born-in")
            .withConfidence(Confidence.stated(0.8, NOW)), TENANT);
        store.addEdge(EdgeInput.of(shrewsbury, england, "located-in")
            .withConfidence(Confidence.stated(1.0, NOW)), TENANT);

        int preClusters = MindMapAnalyzer.contradictions(store, "person", TENANT).size();
        assertThat(preClusters).isGreaterThan(0);

        phase.run(TENANT, List.of());

        int postClusters = MindMapAnalyzer.contradictions(store, "person", TENANT).size();
        assertThat(postClusters).isLessThan(preClusters);

        // The specific edge (Shrewsbury) should survive
        List<MindMapEdge> bornInEdges = store.neighbors(darwin, "born-in", TENANT);
        assertThat(bornInEdges).hasSize(1);
        assertThat(bornInEdges.getFirst().targetNodeId()).isEqualTo(shrewsbury);
    }

    @Test
    void temporalSeparation_keepsBothEdges() {
        // Darwin -> lives-in -> London (1836-1842)
        // Darwin -> lives-in -> Kent (1842-1882)
        // Non-overlapping validity periods — not a real contradiction
        String darwin = store.addNode(
            new NodeInput("Charles Darwin", "person", "person", TENANT), TENANT);
        String london = store.addNode(
            new NodeInput("London", "place", "person", TENANT), TENANT);
        String kent = store.addNode(
            new NodeInput("Kent", "place", "person", TENANT), TENANT);

        Instant londonFrom = Instant.parse("1836-01-01T00:00:00Z");
        Instant londonUntil = Instant.parse("1842-01-01T00:00:00Z");
        Instant kentFrom = Instant.parse("1842-01-01T00:00:00Z");
        Instant kentUntil = Instant.parse("1882-01-01T00:00:00Z");

        store.addEdge(EdgeInput.of(darwin, london, "lives-in")
            .withConfidence(Confidence.stated(0.9, NOW))
            .withValidFrom(londonFrom).withValidUntil(londonUntil), TENANT);
        store.addEdge(EdgeInput.of(darwin, kent, "lives-in")
            .withConfidence(Confidence.stated(0.9, NOW))
            .withValidFrom(kentFrom).withValidUntil(kentUntil), TENANT);

        int preClusters = MindMapAnalyzer.contradictions(store, "person", TENANT).size();
        phase.run(TENANT, List.of());

        // Both edges should survive — temporal separation
        List<MindMapEdge> livesInEdges = store.neighbors(darwin, "lives-in", TENANT);
        assertThat(livesInEdges).hasSize(2);

        int postClusters = MindMapAnalyzer.contradictions(store, "person", TENANT).size();
        assertThat(postClusters).isEqualTo(preClusters);
    }

    @Test
    void multiCardinalityEdgeTypes_notTreatedAsContradictions() {
        // Darwin -> influenced-by -> Lyell
        // Darwin -> influenced-by -> Humboldt
        // "influenced-by" naturally allows multiples — skip entirely
        String darwin = store.addNode(
            new NodeInput("Charles Darwin", "person", "person", TENANT), TENANT);
        String lyell = store.addNode(
            new NodeInput("Charles Lyell", "person", "person", TENANT), TENANT);
        String humboldt = store.addNode(
            new NodeInput("Alexander von Humboldt", "person", "person", TENANT), TENANT);

        store.addEdge(EdgeInput.of(darwin, lyell, "influenced-by")
            .withConfidence(Confidence.stated(0.9, NOW)), TENANT);
        store.addEdge(EdgeInput.of(darwin, humboldt, "influenced-by")
            .withConfidence(Confidence.stated(0.9, NOW)), TENANT);

        phase.run(TENANT, List.of());

        // Both edges should survive — multi-cardinality type
        List<MindMapEdge> influencedByEdges = store.neighbors(darwin, "influenced-by", TENANT);
        assertThat(influencedByEdges).hasSize(2);
    }

    @Test
    void noSessionPipeline_onlyMechanicalResolution() {
        // A contradiction that needs LLM should stay unresolved
        String darwin = store.addNode(
            new NodeInput("Charles Darwin", "person", "person", TENANT), TENANT);
        String shrewsbury = store.addNode(
            new NodeInput("Shrewsbury", "place", "person", TENANT), TENANT);
        String otherPlace = store.addNode(
            new NodeInput("Mount House", "place", "person", TENANT), TENANT);

        // No subsumption link between targets — can't resolve mechanically
        store.addEdge(EdgeInput.of(darwin, shrewsbury, "born-at")
            .withConfidence(Confidence.stated(0.9, NOW)), TENANT);
        store.addEdge(EdgeInput.of(darwin, otherPlace, "born-at")
            .withConfidence(Confidence.stated(0.8, NOW)), TENANT);

        int preClusters = MindMapAnalyzer.contradictions(store, "person", TENANT).size();
        phase.run(TENANT, List.of());

        // Should remain unresolved — no LLM available
        int postClusters = MindMapAnalyzer.contradictions(store, "person", TENANT).size();
        assertThat(postClusters).isEqualTo(preClusters);
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl mindmap-intelligence -Dtest=ContradictionResolutionPhaseTest -Dsurefire.failIfNoTests=false`
Expected: Compilation error — `ContradictionResolutionPhase` does not exist yet.

- [ ] **Step 3: Implement ContradictionResolutionPhase with Layer 1**

Create the config interface:

```java
package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

@ConfigMapping(prefix = "casehub.mindmap.consolidation.contradiction-resolution")
public interface ContradictionResolutionConfig {
    @WithDefault("20")
    int maxPerPass();
}
```

Create the phase:

```java
package io.casehub.neocortex.mindmap.intelligence.consolidation;

import io.casehub.neocortex.mindmap.*;
import io.casehub.neocortex.mindmap.runtime.MindMapAnalyzer;
import io.casehub.platform.agent.session.SessionPipeline;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

import java.util.*;
import java.util.logging.Logger;

@ApplicationScoped
@Priority(28)
public class ContradictionResolutionPhase implements ConsolidationPhase {

    private static final Logger LOG = Logger.getLogger(
            ContradictionResolutionPhase.class.getName());

    private static final Set<String> MULTI_CARDINALITY_TYPES = Set.of(
        "influenced-by", "participated", "studied", "contributed-to",
        "attended", "visited", "collaborated-with", "inspired-by",
        "depicted-in", "championed", "taught-by", "treated-by",
        "embodies", "exemplifies"
    );

    private static final Set<String> SUBSUMPTION_EDGE_TYPES = Set.of(
        "located-in", "part-of", "child-of", "subtype-of", "member-of"
    );

    final MindMapStore store;
    private volatile SessionPipeline sessionPipeline;
    final int maxPerPass;

    private volatile java.time.Clock clock = java.time.Clock.systemUTC();

    @Inject
    public ContradictionResolutionPhase(MindMapStore store,
                                        Instance<ContradictionResolutionConfig> config,
                                        Instance<SessionPipeline> pipeline) {
        this.store = store;
        this.maxPerPass = config.isResolvable() ? config.get().maxPerPass() : 20;
        // SessionPipeline set via setSessionPipeline() by ConsolidationScheduler
    }

    ContradictionResolutionPhase(MindMapStore store, SessionPipeline pipeline) {
        this.store = store;
        this.sessionPipeline = pipeline;
        this.maxPerPass = 20;
    }

    @Override
    public String name() { return "contradiction-resolution"; }

    @Override
    public void setSessionPipeline(SessionPipeline pipeline) {
        this.sessionPipeline = pipeline;
    }

    @Override
    public void setClock(java.time.Clock clock) {
        this.clock = java.util.Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void run(String tenantId, List<String> subgraphPriority) {
        List<String> subgraphIds = orderedSubgraphs(tenantId, subgraphPriority);
        int resolved = 0;

        for (String sgId : subgraphIds) {
            if (resolved >= maxPerPass) break;

            var clusters = MindMapAnalyzer.contradictions(store, sgId, tenantId);
            for (var cluster : clusters) {
                if (resolved >= maxPerPass) break;
                if (MULTI_CARDINALITY_TYPES.contains(cluster.edgeType())) continue;

                var edges = edgesForCluster(cluster, tenantId);
                if (edges.isEmpty()) continue;

                if (tryTemporalResolution(edges)) continue;
                if (trySubsumptionResolution(cluster, edges, tenantId)) {
                    resolved++;
                    continue;
                }

                // Layer 2: LLM resolution (Task 2)
                if (sessionPipeline != null) {
                    if (tryLlmResolution(cluster, edges, tenantId)) {
                        resolved++;
                    }
                }
                // No LLM and no mechanical resolution → leave as-is
            }
        }

        if (resolved > 0) {
            LOG.info("Contradiction resolution: resolved " + resolved + " clusters");
        }
    }

    List<MindMapEdge> edgesForCluster(
            MindMapAnalyzer.ContradictionCluster cluster, String tenantId) {
        return store.neighbors(cluster.nodeId(), cluster.edgeType(), tenantId)
                    .stream()
                    .filter(e -> e.sourceNodeId().equals(cluster.nodeId()))
                    .filter(e -> cluster.conflictingTargets().contains(e.targetNodeId()))
                    .toList();
    }

    boolean tryTemporalResolution(List<MindMapEdge> edges) {
        // If all edges have non-null validFrom/validUntil and don't overlap, not a contradiction
        boolean allTemporal = edges.stream().allMatch(
            e -> e.validFrom() != null && e.validUntil() != null);
        if (!allTemporal) return false;

        var sorted = edges.stream()
            .sorted(Comparator.comparing(MindMapEdge::validFrom))
            .toList();
        for (int i = 0; i < sorted.size() - 1; i++) {
            if (sorted.get(i).validUntil().isAfter(sorted.get(i + 1).validFrom())) {
                return false; // Overlapping — genuine contradiction
            }
        }
        return true; // Non-overlapping — sequential facts, leave both
    }

    boolean trySubsumptionResolution(
            MindMapAnalyzer.ContradictionCluster cluster,
            List<MindMapEdge> edges, String tenantId) {
        // Check if any target is an ancestor of another via subsumption edges
        for (int i = 0; i < edges.size(); i++) {
            for (int j = 0; j < edges.size(); j++) {
                if (i == j) continue;
                String specificTarget = edges.get(i).targetNodeId();
                String generalTarget = edges.get(j).targetNodeId();
                if (isAncestor(specificTarget, generalTarget, tenantId, 4)) {
                    // generalTarget subsumes specificTarget — remove the general edge
                    store.removeEdge(edges.get(j).id(), tenantId);
                    store.updateNode(cluster.nodeId(),
                        NodeUpdate.empty().withPropertiesToSet(Map.of(
                            "contradiction-resolved-" + cluster.edgeType(),
                            "subsumption: kept " + specificTarget
                                + ", removed " + generalTarget)),
                        tenantId);
                    return true;
                }
            }
        }
        return false;
    }

    boolean isAncestor(String descendantId, String ancestorId,
                       String tenantId, int maxDepth) {
        // BFS from descendant following subsumption edges upward
        Set<String> visited = new HashSet<>();
        Queue<String> queue = new ArrayDeque<>();
        queue.add(descendantId);
        visited.add(descendantId);
        int depth = 0;

        while (!queue.isEmpty() && depth < maxDepth) {
            int levelSize = queue.size();
            for (int i = 0; i < levelSize; i++) {
                String current = queue.poll();
                for (MindMapEdge edge : store.neighbors(current, tenantId)) {
                    if (!edge.sourceNodeId().equals(current)) continue;
                    if (!SUBSUMPTION_EDGE_TYPES.contains(edge.edgeType())) continue;
                    String parent = edge.targetNodeId();
                    if (parent.equals(ancestorId)) return true;
                    if (visited.add(parent)) queue.add(parent);
                }
            }
            depth++;
        }
        return false;
    }

    boolean tryLlmResolution(MindMapAnalyzer.ContradictionCluster cluster,
                             List<MindMapEdge> edges, String tenantId) {
        // Implemented in Task 2
        return false;
    }

    private List<String> orderedSubgraphs(String tenantId, List<String> priority) {
        List<String> all = store.listSubgraphs(tenantId).stream()
            .map(MindMapSubgraph::id)
            .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        List<String> ordered = new ArrayList<>();
        for (String sgId : priority) {
            if (all.remove(sgId)) ordered.add(sgId);
        }
        ordered.addAll(all);
        return ordered;
    }
}
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl mindmap-intelligence -Dtest=ContradictionResolutionPhaseTest`
Expected: All 4 tests PASS.

- [ ] **Step 5: Commit**

```bash
git add mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/consolidation/ContradictionResolutionPhase.java \
        mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/consolidation/ContradictionResolutionConfig.java \
        mindmap-intelligence/src/test/java/io/casehub/neocortex/mindmap/intelligence/consolidation/ContradictionResolutionPhaseTest.java
git commit -m "feat(consolidation): ContradictionResolutionPhase Layer 1 — mechanical resolution

Subsumption, temporal separation, and multi-cardinality awareness.
No LLM fallback — contradictions requiring LLM stay unresolved.

Refs #1360"
```

---

## Batch 2: LLM re-extraction — Layer 2

### Task 2: Targeted LLM resolution + unresolvable audit trail

**Files:**
- Modify: `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/consolidation/ContradictionResolutionPhase.java`
- Modify: `mindmap-intelligence/src/test/java/io/casehub/neocortex/mindmap/intelligence/consolidation/ContradictionResolutionPhaseTest.java`

**Interfaces:**
- Consumes: `SessionPipeline`, `ParallelLlmExecutor`, `MindMapStore.addEdge()`, `MindMapStore.removeEdge()`
- Produces: `tryLlmResolution()` — LLM-driven contradiction resolution with structured JSON response parsing

- [ ] **Step 1: Write failing tests for LLM resolution**

Add tests that use a mock `SessionPipeline`. The test helper stubs `ParallelLlmExecutor` to return canned JSON responses:

```java
@Test
void llmResolution_refinesEdgeType() {
    // Two born-in edges where LLM says "refine one to born-in-country"
    String darwin = store.addNode(
        new NodeInput("Charles Darwin", "person", "person", TENANT), TENANT);
    String shrewsbury = store.addNode(
        new NodeInput("Shrewsbury", "place", "person", TENANT), TENANT);
    String england = store.addNode(
        new NodeInput("England", "place", "person", TENANT), TENANT);

    store.addEdge(EdgeInput.of(darwin, shrewsbury, "born-in")
        .withConfidence(Confidence.stated(0.9, NOW)), TENANT);
    String generalEdgeId = store.addEdge(EdgeInput.of(darwin, england, "born-in")
        .withConfidence(Confidence.stated(0.8, NOW)), TENANT);

    // Stub LLM response: keep specific, refine general
    String llmResponse = """
        {"resolutions": [
          {"action": "KEEP", "targetNode": "Shrewsbury"},
          {"action": "REFINE", "targetNode": "England",
           "newEdgeType": "born-in-country", "reason": "Different specificity level"}
        ]}""";
    phase = new ContradictionResolutionPhase(store, stubPipeline(llmResponse));

    phase.run(TENANT, List.of());

    // born-in should now have only one edge (Shrewsbury)
    List<MindMapEdge> bornIn = store.neighbors(darwin, "born-in", TENANT);
    assertThat(bornIn).hasSize(1);
    assertThat(bornIn.getFirst().targetNodeId()).isEqualTo(shrewsbury);

    // born-in-country should exist for England
    List<MindMapEdge> bornInCountry = store.neighbors(darwin, "born-in-country", TENANT);
    assertThat(bornInCountry).hasSize(1);
    assertThat(bornInCountry.getFirst().targetNodeId()).isEqualTo(england);
}

@Test
void llmResolution_removesWithAuditTrail() {
    // LLM says one edge is incorrect
    String darwin = store.addNode(
        new NodeInput("Charles Darwin", "person", "person", TENANT), TENANT);
    String correct = store.addNode(
        new NodeInput("Correct Place", "place", "person", TENANT), TENANT);
    String wrong = store.addNode(
        new NodeInput("Wrong Place", "place", "person", TENANT), TENANT);

    store.addEdge(EdgeInput.of(darwin, correct, "born-at")
        .withConfidence(Confidence.stated(0.9, NOW)), TENANT);
    store.addEdge(EdgeInput.of(darwin, wrong, "born-at")
        .withConfidence(Confidence.stated(0.7, NOW)), TENANT);

    String llmResponse = """
        {"resolutions": [
          {"action": "KEEP", "targetNode": "Correct Place"},
          {"action": "REMOVE", "targetNode": "Wrong Place",
           "reason": "Incorrect attribution"}
        ]}""";
    phase = new ContradictionResolutionPhase(store, stubPipeline(llmResponse));

    phase.run(TENANT, List.of());

    List<MindMapEdge> bornAt = store.neighbors(darwin, "born-at", TENANT);
    assertThat(bornAt).hasSize(1);
    assertThat(bornAt.getFirst().targetNodeId()).isEqualTo(correct);

    // Audit trail on source node
    MindMapNode darwinNode = store.getNode(darwin, TENANT);
    assertThat(darwinNode.property("contradiction-resolved-born-at")).isPresent();
}

@Test
void llmCannotResolve_removesWeakerWithAuditTrail() {
    // LLM returns empty or error — fall back to confidence-based removal with audit
    String darwin = store.addNode(
        new NodeInput("Charles Darwin", "person", "person", TENANT), TENANT);
    String placeA = store.addNode(
        new NodeInput("Place A", "place", "person", TENANT), TENANT);
    String placeB = store.addNode(
        new NodeInput("Place B", "place", "person", TENANT), TENANT);

    store.addEdge(EdgeInput.of(darwin, placeA, "born-at")
        .withConfidence(Confidence.stated(0.9, NOW)), TENANT);
    store.addEdge(EdgeInput.of(darwin, placeB, "born-at")
        .withConfidence(Confidence.stated(0.5, NOW)), TENANT);

    // LLM returns nothing useful
    phase = new ContradictionResolutionPhase(store, stubPipeline("{}"));

    phase.run(TENANT, List.of());

    List<MindMapEdge> bornAt = store.neighbors(darwin, "born-at", TENANT);
    assertThat(bornAt).hasSize(1);
    assertThat(bornAt.getFirst().targetNodeId()).isEqualTo(placeA); // higher confidence kept

    // Audit trail records the removal and reason
    MindMapNode darwinNode = store.getNode(darwin, TENANT);
    assertThat(darwinNode.property("contradiction-removed-born-at")).isPresent();
    assertThat(darwinNode.property("contradiction-removed-born-at").get())
        .contains("llm-unresolvable");
}
```

The `stubPipeline` helper method returns a `SessionPipeline` that feeds the canned response through `ParallelLlmExecutor`. Implementation: a test-only inner class or standalone stub that records the query and returns the canned response via `AgentEvent.TextDelta`.

- [ ] **Step 2: Run tests to verify they fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl mindmap-intelligence -Dtest=ContradictionResolutionPhaseTest`
Expected: `llmResolution_*` and `llmCannotResolve_*` tests fail — `tryLlmResolution()` returns false.

- [ ] **Step 3: Implement tryLlmResolution()**

Add to `ContradictionResolutionPhase`:

1. **System prompt** — a static final String describing the contradiction resolution task with the JSON response schema (actions: KEEP, REFINE, REMOVE).

2. **buildContradictionPrompt()** — constructs the focused question from the cluster: source node name/type, all target node names/types/key properties, edge type, surrounding edges for context.

3. **invokeResolution()** — uses `ParallelLlmExecutor.execute()` with the same pattern as `EdgeInferencePhase.invokeEdgeInference()`: create a task `Consumer<AgentSession>`, stream the response, collect into buffer, parse JSON.

4. **parseResolution()** — parses the JSON response into a list of resolution actions. Each action has: `action` (KEEP/REFINE/REMOVE), `targetNode` (name), `newEdgeType` (for REFINE), `reason`.

5. **applyResolution()** — applies each action:
   - KEEP: do nothing
   - REFINE: `removeEdge()` the original, `addEdge()` with the new type preserving confidence/provenance
   - REMOVE: `removeEdge()`, record audit properties on source node

6. **Fallback** — when LLM returns no parseable resolution (empty JSON, malformed, etc.): remove the lowest-confidence edges, keep the highest, record `contradiction-removed-<type>: <targetName> (llm-unresolvable)` on the source node.

Also add the `stubPipeline()` test helper — follow the same test pattern used in `EdgeInferencePhaseTest`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl mindmap-intelligence -Dtest=ContradictionResolutionPhaseTest`
Expected: All tests PASS.

- [ ] **Step 5: Commit**

```bash
git add mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/consolidation/ContradictionResolutionPhase.java \
        mindmap-intelligence/src/test/java/io/casehub/neocortex/mindmap/intelligence/consolidation/ContradictionResolutionPhaseTest.java
git commit -m "feat(consolidation): ContradictionResolutionPhase Layer 2 — LLM re-extraction

Targeted LLM questions for remaining contradictions after mechanical
resolution. Structured JSON response parsing with KEEP/REFINE/REMOVE
actions. Unresolvable contradictions removed with audit trail properties.

Refs #1360"
```

---

## Batch 3: Wiring + quality gate

### Task 3: Wire into InceptionConsolidationFactory + DarwinGestationTest

**Files:**
- Modify: `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/consolidation/InceptionConsolidationFactory.java`
- Modify: `memory-seeding/src/test/java/io/casehub/neocortex/memory/seeding/engram/DarwinGestationTest.java`

**Interfaces:**
- Consumes: `ContradictionResolutionPhase` from Task 1-2
- Produces: Factory method + gestation pipeline integration with quality gate

- [ ] **Step 1: Add factory method to InceptionConsolidationFactory**

```java
public static ContradictionResolutionPhase contradictionResolution(MindMapStore store) {
    return new ContradictionResolutionPhase(store, null);
}
```

- [ ] **Step 2: Wire into DarwinGestationTest gestation pipeline**

Add after `schema` (Priority 26) and before `goalResolution` (Priority 35) in the phases list:

```java
var contradictionResolution = InceptionConsolidationFactory.contradictionResolution(mindMap);
```

Add to the `phases` list between schema and goalResolution with the comment `// @Priority(28)`.

- [ ] **Step 3: Run DarwinGestationTest to verify**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl memory-seeding -Dtest=DarwinGestationTest`

The existing `contradictionsDoNotIncrease` gate should still pass. Without an LLM in the test, only mechanical resolution runs — subsumption and temporal checks may reduce some contradictions from the Darwin dataset.

- [ ] **Step 4: Commit**

```bash
git add mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/consolidation/InceptionConsolidationFactory.java \
        memory-seeding/src/test/java/io/casehub/neocortex/memory/seeding/engram/DarwinGestationTest.java
git commit -m "feat(consolidation): wire ContradictionResolutionPhase into gestation pipeline

Add factory method and DarwinGestationTest integration at @Priority(28).
Mechanical resolution (no LLM) reduces subsumable contradictions.

Closes #1360"
```

---

## References

- [2026-12-12-contradiction-resolution-phase-design.md] — design spec this plan implements
- [MindMapAnalyzer.java:100] — `contradictions()` method
- [EdgeInferencePhase.java] — LLM interaction pattern via `ParallelLlmExecutor`
- [MergeDetectionPhase.java] — consolidation phase structure, property flagging
- [ConsolidationPhase.java] — SPI interface
- [DarwinGestationTest.java:475] — contradiction quality gate
- [InceptionConsolidationFactory.java] — factory wiring pattern
- [MindMapStore.java:36] — `removeEdge()` for edge removal
- [MindMapEdge.java] — edge confidence and properties
- [GitHub #1360] — focal issue
- [GitHub #1353] — parent epic
