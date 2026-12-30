# Trajectory Synthesis Phase for Biographical Gestation

**Issue:** #1509
**Branch:** `issue-1509-trajectory-synthesis`
**Scale:** M | **Complexity:** Med

## Problem

The Python pipeline runs `synthesize_trajectories.py` post-convergence to produce
longitudinal trajectories from enriched point estimates. The Java biographical pipeline
has no equivalent — after gestation, there's no trajectory data for the runtime cognitive
pipeline to consume.

## Design

### Phase: TrajectorySynthesisPhase

A single `ConsolidationPhase` implementation that runs 8 `TrajectoryExtractor`
implementations, each producing trajectory memories from enriched data.

Constructed via `InceptionConsolidationFactory.trajectorySynthesis(memory, mindMap, config)`.
Priority ~380 — runs after quality inspection and remediation, reading the final enriched state.

### TrajectoryExtractor SPI

```java
public interface TrajectoryExtractor {
    String type();
    List<TrajectoryResult> extract(CaseMemoryStore memory, MindMapStore mindMap, String tenantId);
}
```

Each extractor:
1. Scans memories for specific attributes (PAD values, defense mechanisms, etc.)
2. Groups data points by a key (entity name, mechanism type, belief text, etc.)
3. Sorts points by temporal period
4. Computes a trend (increasing/decreasing/stable)
5. Returns `TrajectoryResult` records

The phase stores each result as a memory with `domain="trajectory"` and attributes
encoding the trajectory data, matching the existing `TrajectoryImportPhase` schema.

### 8 Trajectory Types

| # | Type | Grouping key | Input attributes | Output |
|---|------|-------------|-----------------|--------|
| 1 | Habituation | Entity name | `habituation-novelty`, `habituation-score` | Direction (novel→habituated), span |
| 2 | Defense patterns | Mechanism type | `defense-mechanisms` (parsed) | Occurrence count, strength trend, triggers |
| 3 | Belief evolution | Belief text | `belief-text`, `belief-confidence`, `belief-direction` | Evolution type (revised/reinforced/stable) |
| 4 | Relationships | Other agent name | `quality-signal`, `trust-trajectory`, relationship domain memories | Quality, trust direction, interaction count |
| 5 | Theory of mind | Target person | `theory-of-mind` (parsed) | Accuracy trend, confidence trend |
| 6 | Affect/PAD | Entity name | `pleasure`, `arousal`, `dominance` (Memory PAD fields) | Slope per PAD dimension via least-squares |
| 7 | Drive | Drive name | `drive-impact` (parsed) | Intensity trend per drive |
| 8 | Goal progress | Goal name | Goal subgraph nodes + `goal-impacts` attribute | Completion trajectory |

### Data availability

Not all trajectory types have structured attributes in the Java pipeline yet.

| Type | Data source | Strategy |
|------|------------|----------|
| Habituation | `habituation-novelty`, `habituation-score` via LLM extra map | Direct attribute read |
| Affect/PAD | Memory PAD fields (`withPad`) | Direct field read |
| Drive | `drive-impact` via LLM extra map | Direct attribute read, parse `name:value` pairs |
| Goal progress | `goal-impacts` via LLM extra map + goal subgraph nodes | Direct attribute read + mindmap query |
| Defense patterns | No structured attributes yet | Keyword scan of memory text (like ConnectomeScorer dimensions) |
| Belief evolution | No structured attributes yet | Keyword scan of memory text |
| Relationships | `quality-signal` exists, rest unstructured | Hybrid: attribute where available, keyword scan otherwise |
| Theory of mind | No structured attributes yet | Keyword scan of memory text |

The keyword-scanning approach is proven — `ConnectomeScorer` dimensions use it successfully
for defense mechanisms, moral reasoning, and theory of mind. When #1512 (BiomlCompiler
canonical attributes) lands, keyword-scanning extractors can be upgraded to direct reads
without changing the trajectory output format.

### Configuration

```java
public record TrajectorySynthesisConfig(
    Set<String> enabledTypes,      // default: all 8
    int minPoints,                 // default: 2
    double trendThreshold,         // default: 0.1
    Map<String, GroupingStrategy> groupingStrategies  // per-type overrides
) {
    public static TrajectorySynthesisConfig defaults() {
        return new TrajectorySynthesisConfig(
            Set.of("habituation", "defense_patterns", "belief_evolution",
                   "relationships", "theory_of_mind", "affect_pad",
                   "drive", "goal_progress"),
            2, 0.1, Map.of());
    }
}
```

`GroupingStrategy` controls the experimental variable — how data points are bucketed
before trend computation:

```java
public enum GroupingStrategy {
    PER_ENTITY,          // one trajectory per entity (finest, default)
    PER_TYPE,            // one trajectory per category across entities
    PER_PERIOD_WINDOW    // bucket by time period windows
}
```

### Config recording

The config used is serialised into each trajectory memory's attributes:

```
trajectory-config-min-points=2
trajectory-config-trend-threshold=0.1
trajectory-config-grouping=PER_ENTITY
```

This means comparing two engrams tells you exactly what settings produced each
trajectory set.

### Trend computation

Shared utility matching the Python `_trend()` function:

```java
static TrendDirection trend(List<Double> values, double threshold) {
    if (values.size() < 2) return TrendDirection.INSUFFICIENT;
    int mid = values.size() / 2;
    double firstHalf = values.subList(0, mid).stream().mapToDouble(d -> d).average().orElse(0);
    double secondHalf = values.subList(mid, values.size()).stream().mapToDouble(d -> d).average().orElse(0);
    double diff = secondHalf - firstHalf;
    if (diff > threshold) return TrendDirection.INCREASING;
    if (diff < -threshold) return TrendDirection.DECREASING;
    return TrendDirection.STABLE;
}
```

### Period ordering

Memories carry a `period` attribute (e.g., "1830s", "Early career", "1859-1870").
The Python script extracts the earliest year via regex and sorts by that.
The Java phase reuses the same logic — extract numeric year, sort ascending,
unknowns last.

### Module placement

The phase and all extractors live in `mindmap-intelligence` under
`io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory`.
This follows the existing pattern — consolidation phases live in `mindmap-intelligence`.

The `TrajectorySynthesisConfig` and `GroupingStrategy` live in the same package.
`TrajectoryExtractor` and `TrajectoryResult` are package-private to the phase — no
external consumers need them.

### Wiring into GenerationPipeline

Add to `GenerationPipeline.runGestation()`:

```java
var trajectoryConfig = TrajectorySynthesisConfig.defaults();
var trajectorySynthesis = InceptionConsolidationFactory.trajectorySynthesis(memory, mindMap, trajectoryConfig);
```

Insert into the phase list at priority ~380, after remediation (370).

### What stays out of scope

- Pipeline-wide config framework (#1522) — this establishes the trajectory-specific
  pattern; #1522 generalises it
- Passage selection/filtering for experimental runs — also #1522
- Runtime trajectory consumption changes — existing `TrajectoryImportPhase` and
  `AffectTrajectoryAnalyzer` are unaffected

## References

- `biographies/scripts/synthesize_trajectories.py` — Python equivalent (5 types)
- `memory-seeding/.../TrajectoryImportPhase.java` — existing trajectory import
- `cognitive-index/.../AffectTrajectoryAnalyzer.java` — runtime PAD slope computation
- `mindmap-intelligence/.../consolidation/` — existing consolidation phase pattern
- `generation-pipeline/.../GenerationPipeline.java:310-395` — gestation loop
- GitHub #1509, #1522
