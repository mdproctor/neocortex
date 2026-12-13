# QualityInspectionPhase — Structured Findings with LLM Questions

**Issue:** #1371
**Branch:** `issue-1371-quality-inspection`
**Date:** 2026-12-13

## Problem

After gestation, graph quality is assessed by ad-hoc metric queries scattered across test code (`DarwinGestationTest.QualitySnapshot`). There is no unified inspection that produces **typed, machine-readable findings** where each finding carries a **specific question** that an LLM can answer to remediate it. The existing `MindMapAnalyzer` detects structural issues but doesn't produce actionable remediation prompts.

## Design

### Finding extension

Extend the existing `Finding` record in `cognition` module (`io.casehub.neocortex.cognition.world.review.Finding`) with two nullable fields:

```java
public record Finding(
        String dimension,
        Severity severity,
        String description,
        List<String> affectedEntities,
        @Nullable String suggestedFix,
        @Nullable String question,
        @Nullable Map<String, String> context
) {}
```

- `question` — a specific, answerable question for LLM remediation (e.g. "Who is [name]? What is their relationship to [subject]?")
- `context` — key-value pairs providing the LLM with enough data to answer (node properties, edge lists, memory excerpts). Keys: `entityName`, `entityType`, `properties`, `edges`, `memoryExcerpts`, `subgraphType`, etc.
- Existing constructors remain valid — `question` and `context` default to null for backward compatibility.

### FindingCategory enum

```java
public enum FindingCategory {
    ORPHANED_NODE,
    NOISE_NODE,
    KNOWLEDGE_GAP,
    UNRESOLVED_CONTRADICTION,
    WEAK_EDGE,
    CONFIDENCE_CLUSTERING,
    MISSING_REFERENCE,
    STRUCTURAL_ANOMALY
}
```

Lives in `cognition` module alongside `Finding`. The `Finding.dimension` field carries the category name.

### Phase structure

`QualityInspectionPhase implements ConsolidationPhase` in `mindmap-intelligence`, `@Priority(50)` — after all content-producing, confidence-adjusting, and goal phases. Constructor takes `MindMapStore`, `CaseMemoryStore`, and `QualityInspectionConfig`.

### Configuration

```java
public record QualityInspectionConfig(
    double noiseConfidenceThreshold,     // default 0.2 — nodes below this with single mention are noise
    double weakEdgeConfidenceThreshold,  // default 0.3 — edges below this are weak
    double gapIntensityThreshold,        // default 0.5 — gap intensity above this is a finding
    int maxGapsPerPass,                  // default 50 — cap on knowledge gap findings per inspection
    double clusteringDefaultRatio,       // default 0.5 — if >50% of nodes share the same confidence value, clustering detected
    int kCoreMinK,                       // default 2 — minimum k for structural anomaly detection
    int maxFindingsPerCategory           // default 100 — cap per category to prevent report explosion
) {}
```

### Detection categories

#### 1. Orphaned nodes (`ORPHANED_NODE`)

Nodes with zero edges and no memory references. Uses `MindMapAnalyzer.orphanNodes()` per subgraph. Cross-references against the memory mention cache (same pattern as `ConfidenceCalibrationPhase.buildMentionCache()`).

**Question template:** "Who is {name}? What is their relationship to the subject?"
**Context:** `entityName`, `subgraphType`, `properties` (all node properties).

#### 2. Noise nodes (`NOISE_NODE`)

Low confidence (below `noiseConfidenceThreshold`), single memory mention, no corroboration. These are nodes that may be extraction artifacts rather than real entities.

**Question template:** "Is {name} a distinct entity or a reference to another entity?"
**Context:** `entityName`, `confidence`, `mentionCount`, `edgeCount`, `properties`.

#### 3. Knowledge gaps (`KNOWLEDGE_GAP`)

High-intensity gaps from `InformationGapDetector.detectGaps()`, filtered by `gapIntensityThreshold`. Capped at `maxGapsPerPass`.

**Question template:** "What do we know about {name}'s {missingProperty}?"
**Context:** `entityName`, `subgraphType`, `gapType`, `completeness`, `missingFields`.

#### 4. Unresolved contradictions (`UNRESOLVED_CONTRADICTION`)

Contradictions detected by `MindMapAnalyzer.contradictions()` that survived `ContradictionResolutionPhase`. These are genuine conflicts the LLM couldn't resolve automatically.

**Question template:** "Sources say both {targetA} and {targetB} about {entity} via {edgeType} — which is correct and why?"
**Context:** `entityName`, `edgeType`, `conflictingTargets`, `properties`.

#### 5. Weak edges (`WEAK_EDGE`)

Edges with confidence below `weakEdgeConfidenceThreshold`. Uses `MindMapAnalyzer.unvalidatedEdgeRatio()` per subgraph for ratio, then examines individual edges. Focuses on UNVALIDATED provenance edges.

**Question template:** "Is the relationship '{edgeType}' between {source} and {target} supported?"
**Context:** `sourceEntity`, `targetEntity`, `edgeType`, `edgeConfidence`, `edgeProvenance`.

#### 6. Confidence clustering (`CONFIDENCE_CLUSTERING`)

Detects when too many nodes share the same default confidence value, indicating the confidence calibration phase couldn't differentiate them. Groups nodes by confidence value, reports clusters where the count exceeds `clusteringDefaultRatio` * total nodes.

**Question template:** "How certain are we about {name}'s information? What evidence supports or contradicts it?"
**Context:** `entityName`, `confidence`, `clusterSize`, `totalNodes`, `properties`.

#### 7. Missing references (`MISSING_REFERENCE`)

Proper nouns in memory text that are not tokenised as entity references. Builds a surface form trie from graph nodes (same pattern as `RetokenisationPhase.buildTrieFromGraph()`), then scans memory text for capitalised multi-word sequences (proper noun heuristic). Sequences not matching any trie entry that appear in 2+ memories are reported as missing references.

**Question template:** "Who or what is '{surfaceForm}' in this context?"
**Context:** `surfaceForm`, `memoryExcerpt`, `nearbyEntities`.

#### 8. Structural anomalies (`STRUCTURAL_ANOMALY`)

Disconnected components and low-k-core clusters using `MindMapAnalyzer.kCores()`. Reports subgraphs where the densest k-core has k < `kCoreMinK`, or where disconnected components exist.

**Question template:** "Should {isolatedCluster} be connected to the main graph? What relationships are missing?"
**Context:** `clusterNodeNames`, `clusterSize`, `subgraphType`, `mainGraphSize`.

### InspectionReport

```java
public record InspectionReport(
    String tenantId,
    java.time.Instant inspectedAt,
    List<Finding> findings,
    Map<FindingCategory, CategorySummary> summaries,
    @Nullable InspectionDelta delta
) {}
```

```java
public record CategorySummary(
    FindingCategory category,
    int count,
    Map<Severity, Integer> severityDistribution
) {}
```

```java
public record InspectionDelta(
    Map<FindingCategory, Integer> previousCounts,
    Map<FindingCategory, Integer> currentCounts,
    java.time.Instant previousInspection
) {}
```

The report is returned as a `ConsolidationArtifact` from `artifacts()` for callers to consume.

### Delta comparison via sentinel node

The phase reads/writes a sentinel node named `_quality-inspection-state` in the first subgraph. Properties stored:

- `last-inspection` — ISO-8601 timestamp
- `finding-count-{category}` — count per category from the previous inspection (8 properties)

On each run:
1. Read sentinel → build `InspectionDelta.previousCounts`
2. Run all detectors → produce findings
3. Build `InspectionDelta.currentCounts` from findings
4. Write updated counts back to sentinel
5. Log delta summary (category: previous → current, improving/worsening)

### Progress reporting

Overrides `setProgressScope` with sub-stages:
- **detect:** One sub-stage per category (8 total), reporting found count per category
- **summarise:** Builds report and delta comparison

### Factory wiring

Add to `InceptionConsolidationFactory`:

```java
public static QualityInspectionPhase qualityInspection(
        MindMapStore store, CaseMemoryStore memory) {
    return new QualityInspectionPhase(store, memory,
            new QualityInspectionConfig(0.2, 0.3, 0.5, 50, 0.5, 2, 100));
}
```

Wire into `GenerationPipeline.runGestation()` phase list at the end, after `goalPriority` (the last current phase). Wire into `ConsolidationScheduler` via CDI `@Priority(50)`.

### Execution flow

1. Build memory mention cache (once, shared across categories)
2. Build surface form trie from graph nodes (once, for missing references)
3. For each subgraph:
   a. Run orphan detection
   b. Run noise node detection
   c. Run knowledge gap detection
   d. Run contradiction detection
   e. Run weak edge detection
   f. Run confidence clustering detection
   g. Run missing reference detection
   h. Run structural anomaly detection
4. Build category summaries
5. Read sentinel → compute delta
6. Update sentinel with current counts
7. Build and return `InspectionReport`

## Scope

| In scope | Out of scope |
|----------|-------------|
| `QualityInspectionPhase` with 8 detection categories | LLM remediation (blocked by this — #1372) |
| `FindingCategory` enum | Concern file generation (#1373) |
| `InspectionReport`, `CategorySummary`, `InspectionDelta` records | UI visualisation of findings |
| `QualityInspectionConfig` record | Historical trend tracking across sessions |
| `Finding` extension with `question` and `context` | Automated threshold tuning |
| Delta comparison via sentinel node | |
| Factory method and pipeline wiring | |
| Progress reporting via `ProgressScope` | |
| Tests for all detection categories | |
| DarwinGestationTest can call phase via factory and inspect InspectionReport | |

## Decisions

- **D1:** Extend existing `Finding` record with nullable `question` and `context` fields
- **D2:** Phase lives in `mindmap-intelligence` consolidation package
- **D3:** ConsolidationPhase with `@Priority(50)` — after all content-producing phases
- **D4:** All 8 finding categories implemented in this issue
- **D5:** Sentinel node for delta comparison (established pattern from ExperienceConsolidationPhase)

## References

- `MindMapAnalyzer.java` — `orphanNodes()`, `contradictions()`, `lowConfidenceCluster()`, `unvalidatedEdgeRatio()`, `kCores()`
- `InformationGapDetector.java` — `detectGaps()` for knowledge gap findings
- `Finding.java` — existing finding record to extend
- `DimensionGrade.java`, `QualityReport.java`, `GateResult.java` — existing review infrastructure
- `DarwinGestationTest.java:QualitySnapshot` — ad-hoc quality metric pattern being replaced
- `ConnectomeScorer.java` — multi-dimension scoring pattern
- `RetokenisationPhase.java` — `buildTrieFromGraph()` for surface form matching
- `ExperienceConsolidationPhase.java` — sentinel node pattern (`_consolidation-state`)
- `ConfidenceCalibrationPhase.java` — `buildMentionCache()` pattern for memory scanning
- `ConsolidationScheduler.java:342-408` — phase lifecycle, ProgressScope wiring
- Issue #1371 — acceptance criteria
- Issue #1370 — Epic: end-to-end cognitive pipeline cycle
- Issue #1372 — LLM quality remediation (blocked by this)
- Issue #1373 — Concern management (blocked by this)
