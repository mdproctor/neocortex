# Wire ConnectomeScorer into biographical pipeline

**Issue:** #1508
**Branch:** `issue-1508-connectome-scorer-bio`
**Scale:** S | **Complexity:** Med

## Problem

`ConnectomeScorer` (15-dimension richness scoring) exists in `cognition/psyche/scoring/`
but is not called from `GenerationPipeline.runGestation()`. The Python pipeline runs
`dimensional_richness.py` post-convergence. The Java biographical pipeline has no
equivalent quality assessment after gestation.

## Design

### Move scorer to `mindmap-intelligence`

Move the entire `psyche.scoring` package (18 production classes, 5 test classes) from
`cognition` to `mindmap-intelligence` under `io.casehub.neocortex.mindmap.intelligence.scoring`.

**Why `mindmap-intelligence`:** The scorer is purely data-analytic — reads nodes, edges,
and memories, counts things, grades them. No cognitive runtime state. `mindmap-intelligence`
already hosts consolidation phases with the same dependency profile (`MindMapStore` +
`CaseMemoryStore`), and `generation-pipeline` already depends on it.

### Slim context record

Replace `StoreContext` usage with a new `ScoringContext`:

```java
public record ScoringContext(
    MindMapStore mindMap,
    CaseMemoryStore memory,
    String tenantId
) {}
```

Fork audit confirmed zero dimensions call `ctx.caps()` or `ctx.defaults()`.
`StoreContext` stays in `cognition.psyche.review` for the review system — untouched.

### Classes to move

**Production** (`cognition/src/main/java/.../psyche/scoring/` → `mindmap-intelligence/src/main/java/.../intelligence/scoring/`):
- `ConnectomeScorer` — orchestrator
- `ConnectomeDimension` — SPI interface
- `ScoringHelper` — shared utilities
- `ConnectomeReport`, `DimensionScore`, `RichnessGrade`, `ReportSummary` — result types
- `ComparisonMatrix` — comparison utility
- 15 dimension implementations (`AffectDimension` through `HabituationDimension`)

**Test** (`cognition/src/test/java/.../psyche/scoring/` → `mindmap-intelligence/src/test/java/.../intelligence/scoring/`):
- `ConnectomeScorerTest`
- `ConnectomeComparison`
- `ConnectomeComparisonTest`
- `DimensionScoreTest`
- `AffectDimensionsTest`

### Wire into GenerationPipeline

At the end of `runGestation()`, after all consolidation passes complete:

```java
var scoringCtx = new ScoringContext(mindMap, memory, tenantId);
var report = new ConnectomeScorer().score(scoringCtx, config.subjectName());
```

Change `runGestation()` return type from `int` to `ConnectomeReport`.
Add `ConnectomeReport` to `GenerationResult`.

### Changes to `ConnectomeDimension` SPI

```java
@FunctionalInterface
public interface ConnectomeDimension {
    DimensionScore score(ScoringContext ctx);
}
```

All 15 implementations: change `StoreContext` → `ScoringContext` in `score()` method
signature and all `ctx.mindMap()` / `ctx.memory()` / `ctx.tenantId()` calls (identical
method names — mechanical replacement).

### Module dependency check

`mindmap-intelligence` already depends on `mindmap-api` and `memory-api`. The scorer
uses `MindMapStore`, `MindMapQuery`, `CaseMemoryStore`, `MemoryScanRequest`, `Memory` —
all from these API modules. No new dependency needed.

`generation-pipeline` already depends on `mindmap-intelligence`. No new dependency needed.

### What stays in `cognition`

- `StoreContext` — used by `psyche.review` package, unchanged
- `InceptionPipeline` — unchanged, but its review dimensions that call `ConnectomeScorer`
  (if any) would need updating

### Config

`GenerationConfig` needs a `subjectName()` accessor for the scorer's `subject` parameter.
If not present, derive from the tenant ID or pass through from the caller.

## References

- `cognition/src/main/java/.../psyche/scoring/ConnectomeScorer.java` — scorer source
- `cognition/src/main/java/.../psyche/review/StoreContext.java` — current context record
- `generation-pipeline/src/main/java/.../GenerationPipeline.java:310-394` — gestation loop
- `biographies/scripts/dimensional_richness.py` — Python equivalent
- Fork audit of 15 dimensions — none use `ctx.caps()` or `ctx.defaults()`
