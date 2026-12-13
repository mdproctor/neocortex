# Convergence Verification Design

**Issue:** #1374 (Re-ingestion and convergence), #1382 (Idempotency), #1383 (Polishing loop)
**Branch:** issue-1374-re-ingestion-convergence
**Date:** 2026-12-13

## Overview

Verify that iterative gestation is both safe (idempotent) and useful (convergent). An engram is a lesser connectome — they sit on the same enrichment continuum. "Re-ingestion" is not a separate pipeline; it is continuing to run gestation passes on the same stores. Each completed pass exports a numbered connectome.

Three layers, each enabling the next:

1. **PhaseOutcome** — mutation counting primitive for `ConsolidationPhase`
2. **Convergence-aware scheduler** — runs passes until settled
3. **DarwinGestationTest convergence test** — empirical verification

## Layer 1: PhaseOutcome

### API change

`ConsolidationPhase.run()` currently returns `void`. Change to return `PhaseOutcome`:

```java
// In mindmap-api (ConsolidationPhase.java)
record PhaseOutcome(
    int nodesAdded,
    int nodesUpdated,
    int edgesAdded,
    int nodesMerged,
    int nodesRemoved
) {
    public static final PhaseOutcome ZERO = new PhaseOutcome(0, 0, 0, 0, 0);

    public int totalMutations() {
        return nodesAdded + nodesUpdated + edgesAdded + nodesMerged + nodesRemoved;
    }

    public PhaseOutcome plus(PhaseOutcome other) {
        return new PhaseOutcome(
            nodesAdded + other.nodesAdded,
            nodesUpdated + other.nodesUpdated,
            edgesAdded + other.edgesAdded,
            nodesMerged + other.nodesMerged,
            nodesRemoved + other.nodesRemoved);
    }
}
```

Place `PhaseOutcome` in `mindmap-api` alongside `ConsolidationPhase` — it has no dependencies.

### Phase updates

Each of the 17 phases returns its mutation counts. Most already track these in local variables:

| Phase | Current tracking | Change needed |
|-------|-----------------|---------------|
| AccessFrequencyPhase | none | Count property updates as nodesUpdated |
| SurfacingAggregationPhase | none | Count node updates |
| RetokenisationPhase | `int updated` | Return nodesUpdated=updated |
| ExperienceConsolidationPhase | `formed.size()`, `strengthenings.size()` | Return nodesAdded=formed, nodesUpdated=strengthenings |
| SubThoughtConsolidationPhase | local counts | Return nodesAdded + edgesAdded |
| BehavioralSynthesisPhase | implicit via attractor creation | Count attractor nodes created |
| MergeDetectionPhase | `mergeCount` | Return nodesMerged=mergeCount |
| RecurringThoughtPhase | local counts | Return nodesAdded |
| SchemaDiscoveryPhase | implicit | Count schema nodes created |
| ContradictionResolutionPhase | local counts | Return nodesRemoved + nodesUpdated |
| GoalResolutionPhase | none | Count goal node updates |
| GoalAffectPhase | none | Count edge additions |
| GoalPrioritizationPhase | none | Count node updates |
| ConfidenceCalibrationPhase | `int updated` | Return nodesUpdated=updated |
| ConcernApplicationPhase | local counts | Return nodesRemoved |
| QualityInspectionPhase | findings count | Return ZERO (inspection is read-only) |
| QualityRemediationPhase | remediation outcomes | Return counts from remediation |

`QualityInspectionPhase` is a read-only analysis phase — return `PhaseOutcome.ZERO`. All other phases that modify node properties (including `AccessFrequencyPhase`) count those as `nodesUpdated`.

### Default implementation

Add a default method to `ConsolidationPhase` for backward compatibility:

```java
default PhaseOutcome run(String tenantId, List<String> subgraphPriority) {
    runLegacy(tenantId, subgraphPriority);
    return PhaseOutcome.ZERO;
}
```

This lets phases migrate incrementally. Remove the default once all phases are updated.

## Layer 2: Convergence-Aware Scheduler

### PassResult record

```java
// In mindmap-api
record PassResult(
    int passNumber,
    PhaseOutcome totalOutcome,
    Map<String, PhaseOutcome> perPhase,
    Instant completedAt
) {
    public int totalMutations() {
        return totalOutcome.totalMutations();
    }
}
```

### ConvergenceResult record

```java
record ConvergenceResult(
    List<PassResult> passes,
    boolean converged,
    int totalPasses,
    String reason  // "threshold_reached", "zero_mutations", "max_passes"
)
```

### Scheduler extension

Add to `ConsolidationScheduler`:

```java
public ConvergenceResult runToConvergence(
        String tenantId,
        List<String> subgraphPriority,
        int maxPasses,
        int mutationThreshold) {

    var passes = new ArrayList<PassResult>();

    for (int pass = 0; pass < maxPasses; pass++) {
        var passOutcome = PhaseOutcome.ZERO;
        var perPhase = new LinkedHashMap<String, PhaseOutcome>();

        for (var phase : phases) {
            phase.beginTick();
            var outcome = phase.run(tenantId, subgraphPriority);
            perPhase.put(phase.name(), outcome);
            passOutcome = passOutcome.plus(outcome);
        }

        passes.add(new PassResult(pass, passOutcome, perPhase, Instant.now()));

        if (passOutcome.totalMutations() <= mutationThreshold) {
            return new ConvergenceResult(passes, true, pass + 1, "threshold_reached");
        }
    }

    return new ConvergenceResult(passes, false, maxPasses, "max_passes");
}
```

### Divergence detection

After each pass, check whether mutations increased compared to the previous pass. If pass N has more mutations than pass N-1 by more than 20%, emit a warning via `ProgressScope`. This is an observation, not a halt condition — some phases may legitimately produce more work on early passes as new content creates new opportunities for downstream phases.

## Layer 3: DarwinGestationTest Convergence Test

### New nested test class: `ConvergenceVerification`

```java
@Nested
class ConvergenceVerification {

    @Test
    void mutationsDecreaseAcrossPasses() {
        // Already computed in @BeforeAll via runToConvergence
        for (int i = 1; i < convergenceResult.passes().size(); i++) {
            var prev = convergenceResult.passes().get(i - 1).totalMutations();
            var curr = convergenceResult.passes().get(i).totalMutations();
            // Allow transient increases but overall trend must decrease
        }
    }

    @Test
    void finalPassApproachesZeroMutations() {
        var last = convergenceResult.passes().getLast();
        assertThat(last.totalMutations())
            .as("last pass mutations should be near zero")
            .isLessThan(50);
    }

    @Test
    void noSustainedDivergence() {
        // No 3 consecutive passes with increasing mutation count
    }

    @Test
    void connectomesProducedPerPass() {
        // Each pass wrote a connectome-N.json
    }
}
```

### @BeforeAll changes

Replace the manual 3-pass loop:

```java
// Before (current):
for (int pass = 0; pass < CONSOLIDATION_PASSES; pass++) {
    for (var phase : phases) {
        phase.beginTick();
        phase.run(TENANT, List.of());
    }
}

// After:
convergenceResult = runPhasesToConvergence(phases, MAX_PASSES, MUTATION_THRESHOLD);
```

Where `runPhasesToConvergence` is a local test method (not the scheduler — the test doesn't use CDI). It:
1. Runs passes until mutations < threshold or maxPasses reached
2. After each pass, captures a `QualitySnapshot` and exports a connectome
3. Returns the full convergence result with per-pass metrics

### Constants

```java
private static final int MAX_PASSES = 10;
private static final int MUTATION_THRESHOLD = 0;
```

### Idempotency assertion

If convergence is reached (mutations = 0 on some pass N), run one more pass and assert zero mutations again. This is the idempotency proof: once settled, the graph stays settled.

```java
@Test
void settledGraphRemainsStable() {
    if (!convergenceResult.converged()) return; // skip if didn't converge
    // Run one additional pass on the already-converged graph
    // Assert zero mutations
}
```

## Connectome Versioning

Each pass writes `connectome-{pass}.json` to `biographies/darwin/`. The final converged connectome is also symlinked (or copied) as `connectome-latest.json`. The quality-baseline.json is updated with convergence metadata:

```json
{
  "convergence": {
    "passes": 7,
    "converged": true,
    "per_pass_mutations": [1247, 423, 89, 12, 3, 0, 0],
    "reason": "threshold_reached"
  }
}
```

## Testing Strategy

1. **Unit tests per phase**: verify each phase returns correct PhaseOutcome counts (not zero when mutations occur)
2. **Integration test (DarwinGestationTest)**: full convergence run with assertions
3. **LLM-eval test (DarwinFullGestationTest)**: convergence with KnowledgeEnrichment and QualityRemediation phases included — these LLM phases may not converge as cleanly due to non-determinism

## Scope Boundaries

**In scope:**
- PhaseOutcome record and ConsolidationPhase API change
- All 17 phase implementations updated
- Convergence-aware scheduler method
- DarwinGestationTest convergence test
- Connectome versioning
- Divergence detection (observational)
- Quality-baseline.json convergence metadata

**Out of scope:**
- Full re-generation with enriched vocabulary (#1375)
- Production convergence loop with LLM budget bounding (future work after empirical results)
- Concern registry hysteresis as thrashing prevention (already implemented in ConcernApplicationPhase)

## Risk

**Non-convergence:** Some phases may not converge — e.g., BehavioralSynthesisPhase creating new attractors from newly-consolidated content. If the graph doesn't settle within 10 passes, the investigation has answered its question: the current phases need idempotency fixes before a polishing loop is viable.

**Test duration:** 10 passes × ~5s per pass = ~50s. Acceptable for the existing test. LLM-eval convergence test will be slower.

## References

- `mindmap-intelligence/.../ConsolidationPhase.java` — current interface (void run)
- `mindmap-intelligence/.../ConsolidationScheduler.java` — current scheduler
- `memory-seeding/.../DarwinGestationTest.java` — existing 3-pass test
- `docs/specs/issue-468-cognitive-workbench/2026-10-09-pipeline-convergence-loop-design.md` — prior Python-era convergence design
- `docs/specs/issue-1373-concern-management/2026-12-13-concern-management-design.md` — thrashing prevention via concern registry
- `cognition-api/.../InspectionDelta.java` — existing per-category finding count delta
- #1370 — epic: end-to-end cognitive pipeline cycle
- #1382 — gestation idempotency
- #1383 — polishing loop design
