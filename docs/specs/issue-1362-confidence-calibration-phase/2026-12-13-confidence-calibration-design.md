# ConfidenceCalibrationPhase — Corroboration-Based Confidence Adjustment

**Issue:** #1362
**Branch:** `issue-1362-confidence-calibration-phase`
**Date:** 2026-12-13

## Problem

Confidence values on graph nodes arrive from extraction and remain static. A node mentioned in 10 memories with 15 edges should have higher confidence than one mentioned once with zero edges. Currently there is no mechanism to adjust confidence based on corroboration evidence in the graph.

## Design

### Phase structure

`ConfidenceCalibrationPhase implements ConsolidationPhase` in `mindmap-intelligence`, `@Priority(44)` — late in the pipeline, after all content-producing phases. Constructor takes `MindMapStore` and `CaseMemoryStore`.

### Configuration

```java
public record ConfidenceCalibrationConfig(
    int edgeSaturation,       // default 10 — edges beyond this don't increase score
    int mentionSaturation,    // default 5 — memory mentions beyond this don't increase score
    int sourceSaturation,     // default 3 — source passages beyond this don't increase score
    double edgeWeight,        // default 0.4
    double mentionWeight,     // default 0.4
    double diversityWeight    // default 0.2
) {}
```

### Signal collection

**Memory mention cache (once per tick):** Scan all experience memories via `memoryStore.scan(...)`. For each memory, parse the `related_entities` attribute (comma-separated names) and increment a count per name. Result: `Map<String, Integer>` — entity name → mention count. Built once, reused for all nodes.

**Per-node signals:**
- **Edge count:** `store.neighbors(nodeId, tenantId).size()`
- **Memory mentions:** `mentionCache.getOrDefault(node.name(), 0)`
- **Source diversity:** `node.property("source-passages").map(s -> s.split(",").length)` — absent (not zero) for generation-pipeline nodes that don't have this property

### Scoring formula

Weighted normalized sum with linear saturation:

```
edgeScore      = min(1.0, edgeCount / edgeSaturation)
mentionScore   = min(1.0, mentionCount / mentionSaturation)
diversityScore = min(1.0, sourceCount / sourceSaturation)  // or absent
```

When source diversity is absent for a node, redistribute weights proportionally:

```
totalWeight    = edgeWeight + mentionWeight
corroboration  = (edgeWeight / totalWeight) * edgeScore
               + (mentionWeight / totalWeight) * mentionScore
```

When present:

```
corroboration  = edgeWeight * edgeScore
               + mentionWeight * mentionScore
               + diversityWeight * diversityScore
```

### Origin-aware application

| Origin | Rule |
|--------|------|
| STATED | `newValue = max(original, corroboration)` — never lowered, only raised by strong corroboration |
| INFERRED | `newValue = corroboration` — adjusted freely |
| SPECULATED | `newValue = corroboration` — adjusted freely |
| UNKNOWN | `newValue = corroboration` — adjusted freely |

Only update nodes where the new value differs from the original. Every updated node gets `confidence-calibrated=true` property via `NodeUpdate.withPropertiesToSet(Map.of("confidence-calibrated", "true"))`.

### Execution flow

1. Build memory mention cache (full scan, once)
2. Iterate all subgraphs → all nodes
3. For each node: collect signals, compute corroboration score, apply origin-aware rule
4. Update node confidence and set provenance property

### Progress reporting

Overrides `setProgressScope` (from #1376) with two sub-stages:
- **discover:** scan nodes, count how many need calibration
- **resolve:** apply calibration updates, report per node

### Factory wiring

Add to `InceptionConsolidationFactory`:

```java
public static ConfidenceCalibrationPhase confidenceCalibration(
        MindMapStore store, CaseMemoryStore memory) {
    return new ConfidenceCalibrationPhase(store, memory,
            new ConfidenceCalibrationConfig(10, 5, 3, 0.4, 0.4, 0.2));
}
```

Wire into `GenerationPipeline.runGestation()` phase list at position after `enrichment` (the last content-producing phase).

Wire into `ConsolidationScheduler` via CDI `@Priority(44)`.

## Scope

| In scope | Out of scope |
|----------|-------------|
| `ConfidenceCalibrationPhase` with 3-signal scoring | Adding `source-passages` to generation pipeline |
| `ConfidenceCalibrationConfig` record | Confidence decay over time |
| Memory mention cache | UI visualisation of confidence changes |
| Origin-aware application rules | Bayesian scoring models |
| Factory method and pipeline wiring | |
| Progress reporting via `ProgressScope` | |
| Provenance property (`confidence-calibrated=true`) | |
| Tests for all of the above | |

## Decisions

- **D1:** Source diversity — use when present (`source-passages` property), skip when absent (generation-pipeline nodes). Edge count and memory mentions provide sufficient corroboration signal.
- **D2:** Scoring formula — weighted normalized sum with configurable saturation thresholds. Simple, interpretable, matches existing `GraduationScorer` pattern.
- **D3:** Memory mention counting — full scan with per-tick cache. O(memories) once, not O(memories × nodes). Established pattern from `ExperienceConsolidationPhase`.

## References

- `ExperienceConsolidationPhase.java` — corroboration counting pattern, `GraduationContext.corroboratingCount`
- `NodeImportPhase.java` — sets `source-passages` property (comma-separated passage IDs)
- `MindMapNode.java` — `confidence()`, `properties()`, `property(key)`
- `NodeUpdate.java` — `withConfidence()`, `withPropertiesToSet()`
- `MindMapStore.java` — `neighbors()`, `nodesIn()`
- `CaseMemoryStore.java` — `scan()`, `Memory.attributes()` `related_entities` format
- `Confidence.java` — record with `origin`, `value`, `decayReference`
- `ConfidenceOrigin.java` — STATED, INFERRED, SPECULATED, UNKNOWN
- `MindMapConfidenceDefaults.java` — default confidence values per origin
- `InceptionConsolidationFactory.java` — factory wiring pattern
- Issue #1362 — acceptance criteria
- Issue #1376 — PipelineProgress/ProgressScope for progress reporting
