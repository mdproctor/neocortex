---
layout: post
title: "Letting the Pipeline Talk Back"
date: 2026-12-12
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [generation-pipeline, progress-reporting, consolidation, architecture, hexagonal]
series: issue-1376-pipeline-progress
---

# Letting the Pipeline Talk Back

The generation pipeline runs 14 consolidation phases across multiple gestation passes, and until today none of them reported what they were doing. The passage loop had a `LOG.info` with an index counter. The gestation loop was silent. If you watched it from a UI, you'd see a progress bar stuck at 0% for ten minutes, then jump to 100%.

The fix is `PipelineProgress` and `ProgressScope` — two interfaces in `cognition-api` that let the pipeline report structured, tree-shaped progress. `PipelineProgress` is the entry point: `beginStage("generation", "Processing passages", 10)` returns a `ProgressScope`. The scope is `AutoCloseable` — try-with-resources handles stage completion, so there's no manual `stageCompleted()` call to forget when an exception interrupts. `ProgressScope.beginSubStage()` nests arbitrarily deep, returning another scope. The tree structure matches the pipeline's natural shape: generation → passages, gestation → passes → phases → discovery/resolution.

```java
try (var gen = progress.beginStage("generation", "Processing passages", passages.size())) {
    for (int i = 0; i < passages.size(); i++) {
        // ... annotate, extract, store ...
        gen.item(i + 1, succeeded, failed, passage.text().substring(0, 60));
    }
}
```

## Who owns the tree

The interesting design decision was what to inject into consolidation phases. The obvious choice — give each phase the root `PipelineProgress` and let it call `beginStage()` — creates the wrong tree. A phase calling `progress.beginStage("knowledge-enrichment", ...)` produces a sibling of the gestation stage, not a child. For correct nesting, you'd need implicit scope stacking — which is fragile, thread-unsafe, and hides the tree structure.

The better answer: the orchestrator creates the per-phase scope and injects it. Phases receive a `ProgressScope` via the same setter pattern as `SessionPipeline` and `CognitiveJournal` — a default no-op method on `ConsolidationPhase`. The orchestrator wraps each `run()` in a try-with-resources scope, so every phase gets automatic start/complete tracking for free. Phases that want finer-grained reporting — like `KnowledgeEnrichmentPhase` with its discover-then-resolve pattern — override the setter and call `beginSubStage()` within their scope.

![Progress scope injection model](images/progress-scope-injection.svg)

## The pattern underneath

The design conversation surfaced something broader. `SessionPipeline` for LLM access, `CognitiveJournal` for event recording, `Clock` for deterministic time, and now `PipelineProgress` for structured reporting — these all follow the same shape. Each is a thin interface defined in neocortex's own domain language, with a no-op default, injected by the orchestrator, backed by whatever the hosting app provides. The hosting app writes a CDI producer that maps `PipelineProgress` calls to the platform's `ProgressService` — `beginStage` becomes `attachChild`, `item` becomes `updateState`, `close` becomes `complete`. Neocortex never sees the platform type.

This isn't a convention to formalise into a shared abstraction — it's just hexagonal architecture at the multi-repo level. Each foundation repo owns its ports. The hosting app owns the adapters.
