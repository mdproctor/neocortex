# PipelineProgress — Structured Progress Reporting

**Issue:** #1376
**Branch:** `issue-1376-pipeline-progress`
**Date:** 2026-12-12

## Problem

The generation pipeline and gestation consolidation phases log to `java.util.logging` with no structure. Callers — test harnesses, CLI tools, UIs — have no way to observe progress programmatically. With 14+ consolidation phases, multi-pass gestation, and phases that do LLM-backed discovery/resolution, a user watching in a UI should see what's happening: which stage, which item, how many succeeded/failed, estimated completion.

## Design

### Interfaces

Two types in `cognition-api`, package `io.casehub.neocortex.cognition.progress`:

```java
@FunctionalInterface
public interface PipelineProgress {
    PipelineProgress NOOP = (name, description, totalItems) -> ProgressScope.NOOP;

    ProgressScope beginStage(String name, String description, int totalItems);
}
```

```java
public interface ProgressScope extends AutoCloseable {
    ProgressScope NOOP = new ProgressScope() {
        @Override public void item(int current, int succeeded, int failed, String detail) {}
        @Override public ProgressScope beginSubStage(String name, String description, int totalItems) { return this; }
        @Override public void close() {}
    };

    void item(int current, int succeeded, int failed, String detail);
    ProgressScope beginSubStage(String name, String description, int totalItems);
    @Override void close();
}
```

`PipelineProgress` is the root entry point, held by orchestrators. `ProgressScope` is a tree node representing a stage in progress, held by phases. `NOOP` constants ensure zero cost when progress is unwired — `ProgressScope.NOOP` returns itself from `beginSubStage`, collapsing all nesting to no-ops.

### ConsolidationPhase integration

One new default method on `ConsolidationPhase`:

```java
default void setProgressScope(ProgressScope scope) {}
```

Follows the established setter injection pattern (`setSessionPipeline`, `setCognitiveJournal`, `setClock`). Phases that want fine-grained reporting override it, store the scope as a `volatile` field, and call `scope.beginSubStage(...)` / `scope.item(...)` during `run()`.

### Orchestrator wiring

**ConsolidationScheduler.runPhases()** — the existing per-phase loop already wraps each phase in timing, journal recording, and service injection. Progress scope creation slots in alongside:

```java
for (ConsolidationPhase phase : phases) {
    try (var phaseScope = gestationScope.beginSubStage(phase.name(), phase.name(), 0)) {
        phase.setProgressScope(phaseScope);
        phase.setSessionPipeline(pipeline);
        phase.setCognitiveJournal(journal);
        phase.run(tenantId, priority);
    }
}
```

`ConsolidationScheduler` receives `PipelineProgress` via a setter (matching its existing `setSessionPipeline` pattern) and creates the top-level consolidation scope in `runPhases()`.

**GenerationPipeline** — receives `PipelineProgress` as a new constructor parameter (nullable, defaults to `NOOP`). Two stages:

Passage loop:
```java
try (var gen = progress.beginStage("generation", "Processing passages", passages.size())) {
    for (int i = 0; i < passages.size(); i++) {
        Passage passage = passages.get(i);
        // ... annotate, extract, store memory ...
        gen.item(i + 1, succeeded, failed, passage.text().substring(0, 60));
    }
}
```

Gestation loop:
```java
for (int pass = 0; pass < config.consolidationPasses(); pass++) {
    try (var gestation = progress.beginStage("gestation", "Consolidation pass " + (pass + 1), phases.size())) {
        for (var phase : phases) {
            try (var phaseScope = gestation.beginSubStage(phase.name(), phase.name(), 0)) {
                phase.setProgressScope(phaseScope);
                phase.run(tenantId, List.of());
            }
        }
    }
}
```

Replaces the existing `LOG.info("Processing passage " + (i+1) + "/" + passages.size())` — the logging impl produces equivalent output with richer structure.

### Progress tree shape

A generation pipeline run produces this tree:

```
▶ Generation (10 passages)
  └ item 3/10 — "In the Galapagos Islands, Darwin observed..."
▶ Gestation Pass 1/3 (14 phases)
  ▶ Experience Consolidation
  ▶ Merge Detection
  ▶ Knowledge Enrichment
    ▶ Discover — found 42 gaps
    ▶ Resolve (42 items)
      └ item 3/42 — "HMS Beagle (place)"
  ▶ Contradiction Resolution
    ▶ Discover — found 8 contradictions
    ▶ Resolve (8 items)
      └ item 2/8 — "Darwin's birth year"
  ...
▶ Gestation Pass 2/3 (14 phases)
  ...
```

Phase-level tracking is automatic (orchestrator wraps `run()` in a scope). Sub-stage tracking (discovery/resolution) is opt-in per phase.

### Default implementations

**`PipelineProgress.NOOP` / `ProgressScope.NOOP`** — static constants, not separate classes. Zero allocation for the common case.

**`LoggingPipelineProgress`** — lives in `generation-pipeline` module. Returns `LoggingProgressScope` instances that emit structured log messages: `[generation 3/10] "In the Galapagos..."`. Nests sub-stages with indentation. For tests and debugging.

### Exemplar phase: KnowledgeEnrichmentPhase

The first phase to wire in fine-grained reporting, as a template for others:

```java
private volatile ProgressScope progressScope;

@Override
public void setProgressScope(ProgressScope scope) {
    this.progressScope = scope;
}

@Override
public void run(String tenantId, List<String> subgraphPriority) {
    var scope = progressScope != null ? progressScope : ProgressScope.NOOP;
    List<GapCluster> gaps;
    try (var discover = scope.beginSubStage("discover", "Scanning for knowledge gaps", 0)) {
        gaps = detector.findGaps(tenantId);
        discover.item(1, gaps.size(), 0, "found " + gaps.size() + " gaps");
    }
    try (var resolve = scope.beginSubStage("resolve", "Filling gaps", gaps.size())) {
        for (int i = 0; i < gaps.size(); i++) {
            // ... fill gap via LLM ...
            resolve.item(i + 1, succeeded, failed, gap.nodeName() + " (" + gap.type() + ")");
        }
    }
}
```

Other phases adopt this pattern incrementally — no need to wire all 14 at once.

### Platform integration (outside neocortex scope)

The hosting app provides a CDI producer that adapts `PipelineProgress` to the platform's `ProgressService`:

- `beginStage` → `ProgressService.attachChild(parentId, createRequest)`
- `item` → `ProgressService.updateState(id, jsonNode)`
- `close` → `ProgressService.complete(id)`
- `beginSubStage` → `ProgressService.attachChild(childId, createRequest)`

The adapter holds the `UUID` for each scope and maps calls. `ProgressUpdatedEvent` fires on every update — UI subscribes via CDI or SSE stream.

This is documented here for context but is not part of neocortex's implementation scope.

## Scope

| In scope | Out of scope |
|----------|-------------|
| `PipelineProgress` and `ProgressScope` interfaces in `cognition-api` | `ProgressService` adapter (hosting app) |
| `setProgressScope` default method on `ConsolidationPhase` | Wiring all 14 phases with sub-stages |
| Wiring in `GenerationPipeline` (passage + gestation loops) | UI rendering |
| Wiring in `ConsolidationScheduler.runPhases()` | REST/SSE endpoints |
| `LoggingPipelineProgress` in `generation-pipeline` | Persistence |
| `KnowledgeEnrichmentPhase` as exemplar with discovery/resolution sub-stages | |
| Tests for all of the above | |

## Decisions

- **D1:** Thin local interface, no dependency on `casehub-work-progress-api` — hexagonal architecture at the repo level
- **D2:** Scoped/AutoCloseable interface shape with nesting via `beginSubStage`
- **D3:** Interfaces live in `cognition-api` alongside `SessionPipeline` and `CognitiveJournal`
- **D4:** Phases receive pre-created `ProgressScope` (not root `PipelineProgress`) — orchestrator owns tree structure, phases own internal reporting
- **D5:** `NOOP` constants on interfaces + `LoggingPipelineProgress` in generation-pipeline

## References

- `ConsolidationPhase.java` — setter injection pattern (`setSessionPipeline`, `setCognitiveJournal`, `setClock`)
- `ConsolidationScheduler.java:331-383` — per-phase injection and timing loop
- `GenerationPipeline.java:68-91` — passage loop with existing LOG.info
- `GenerationPipeline.java:153-158` — silent gestation loop
- `InceptionConsolidationFactory.java` — offline phase creation
- `KnowledgeEnrichmentPhase.java` — discovery/resolution pattern
- `casehub-work-progress-api` JAR — `ProgressService`, `ProgressInstance`, `ProgressUpdatedEvent` surface
- Issue #1376 comments 1-3 — composite stage model, discovery/resolution pattern, platform progress system
- Issue #1377 — follow-up: document foundation-tier port/adapter convention
