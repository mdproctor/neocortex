---
layout: post
title: "Does the Graph Settle?"
date: 2026-12-13
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [cognition, convergence, gestation, idempotency, pipeline-cycle]
series: issue-1380-pipeline-fitness-audit
---

# Does the Graph Settle?

The pipeline cycle vision says gestation should converge — run more passes, get fewer changes, eventually settle. That's the hypothesis. I wanted to know if it's true.

The question matters because the entire polishing loop design depends on it. If consolidation phases produce the same amount of work every pass regardless of graph state, there's no convergent loop — just an expensive treadmill. And if they create *more* work each pass (new synthesis creating new material for downstream phases to process), you get divergence. Neither would be fun.

## Counting Mutations

The first problem: `ConsolidationPhase.run()` returns `void`. Seventeen phases run in sequence, each modifying the graph, and nobody knows how much changed. The scheduler records timing and success/failure — not what happened.

We added `PhaseOutcome` — a record carrying typed mutation counts:

```java
record PhaseOutcome(
    int nodesAdded, int nodesUpdated, int edgesAdded,
    int nodesMerged, int nodesRemoved) {

    public int totalMutations() {
        return nodesAdded + nodesUpdated + edgesAdded
               + nodesMerged + nodesRemoved;
    }
}
```

Each phase now overrides `runWithOutcome()` to return its counts. Most already tracked changes in local variables — they just never returned them.

## The Empirical Answer

Ten passes. Darwin engram. Same stores, no export/import — just keep running gestation on the already-processed graph.

![Mutation count per gestation pass](images/convergence-curve.svg)

The graph converges. Fast. 7,463 mutations on pass zero, down to 281 by pass three — a 96% reduction in three iterations. Then it plateaus.

That plateau at ~280 is the interesting part. The graph never reaches zero. Some phases produce a fixed amount of work every pass: `AccessFrequencyPhase` updates a counter on every node it touches, `GoalPrioritizationPhase` recalculates priority for every active goal, `SurfacingAggregationPhase` recomputes aggregation scores. These are idempotent in effect — the values don't change — but the write happens regardless, so the counter ticks.

The fix is straightforward: compare before writing, only count when the value actually changed. That's a separate piece of work, but the shape of the curve tells us everything we need to know. The consolidation pipeline converges. The plateau is an implementation artefact, not a design flaw.

## An Engram Is Just a Lesser Connectome

This investigation quietly resolved an architecture question that had been open since the pipeline cycle epic. The original issue framed "re-ingestion" as a separate pipeline: export the enriched graph as an engram, re-import into fresh stores, re-gestate. Three options on the table — gestation-only, full re-generation, hybrid.

The answer turned out to be: there is no re-ingestion pipeline. An engram is just a connectome with less enrichment. They sit on the same continuum. "Re-ingestion" is continuing to run gestation passes on the same stores. The distinction was artificial.

Each pass exports a numbered connectome — `connectome-0.json`, `connectome-1.json`, and so on. The sequence is the convergence audit trail. The first one is what we used to call the "engram output." The last one is the settled graph. Same format, same stores, different point on the enrichment curve.

## What the Review Caught

Three phases were miscounting their mutations. `ExperienceConsolidationPhase` declared an edge counter but never incremented it — edges were silently uncounted. `GoalAffectPhase` counted every goal node as mutated even when the appraisal produced no emotions (early return, counter still ticked). `ConcernApplicationPhase` classified `KEEP_WITH_CAVEAT` outcomes as removals when they're actually updates.

None of these broke convergence detection — the trend was visible either way. But accurate counting matters for the idempotency work downstream, where the question becomes "which specific phase is preventing zero?"
