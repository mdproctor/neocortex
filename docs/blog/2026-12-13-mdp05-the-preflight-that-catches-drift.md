---
layout: post
title: "The Pre-Flight That Catches Drift"
date: 2026-12-13
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [consolidation, pipeline, audit, quality, cdi, testing]
---

# The Pre-Flight That Catches Drift

The consolidation pipeline has 37 phases. Each one was correct when it landed. The question before the Darwin re-run was whether they were still correct together — whether the infrastructure around them had kept pace with the implementation.

It hadn't.

## What organic growth looks like from above

The pipeline grew fast over the past week. ConfidenceCalibration, QualityInspection, QualityRemediation, ConcernApplication — four substantial phases added in rapid succession, each with its own CDI constructors, factory methods, and test coverage. Each phase was reviewed and tested in isolation. Each passed.

But CDI wiring is a system property, not a local one. QualityRemediationPhase had a CDI constructor that hardcoded `concernWriter = null` — concerns from remediation were silently lost in any CDI-managed deployment. QualityInspectionPhase had a `setConcernWriter()` method that nothing in the CDI context ever called. DriveAdaptationPhase was missing `@ApplicationScoped` entirely — invisible to the container.

These aren't subtle bugs. They're the kind of thing that's obvious in hindsight and invisible in the moment, because each phase was tested through its programmatic constructor, not its CDI path.

![Pipeline audit heatmap — infrastructure state before the audit](images/2026-12-13-pipeline-audit-heatmap.svg)

The heatmap tells the story. The older phases — the ones that have been through multiple consolidation runs — are green. The newest phases cluster at the bottom in red and amber. Infrastructure trails implementation. The phases that landed most recently had the most gaps.

## The O(n*m) concern lookup

ConcernApplicationPhase had a performance bug that wouldn't matter in a test with 5 concerns but would crater in production. Three methods — `transitionToApplied`, `markStale`, and `updateConcernTimestamp` — each did a full 10,000-node store search to find a single concern node by name. Called per concern, inside a loop over all concerns.

The fix is a lookup map built once at the top of `run()`. One search, O(1) lookups. ConcernWriter had the same pattern — `writeConcerns()` was doing two identical store searches at the top, one for the concern map and one for node IDs. Combined into a single pass.

## Nine silent phases

The ConsolidationScheduler wraps every phase in a `beginSubStage` call, so there's always top-level visibility. But nine LLM-using phases — the ones calling `ParallelLlmExecutor` or `SessionPipeline` — had no internal progress reporting. During a consolidation run, they appeared as opaque blocks: started, finished, nothing in between.

The pattern to fix this was already established by ConfidenceCalibrationPhase and QualityRemediationPhase. A volatile `ProgressScope` field, a `setProgressScope` override, and `beginSubStage` calls wrapping the LLM execution. The simple phases needed one sub-stage each. The complex ones — EdgeInferencePhase with its discover/infer/persist pipeline, DriveDescriptionGenerationPhase with its two executor batches, ContradictionResolutionPhase with its per-cluster iteration — needed structure that matched their actual execution flow.

## DarwinGestationTest coverage

The integration test ran 13 of the 29 mindmap-intelligence phases. The four newest — ConfidenceCalibration, ConcernApplication, QualityInspection, QualityRemediation — were absent. Each had a factory method ready. Each had been tested in isolation. Nobody had wired them into the full loop.

Adding them revealed a test ordering flake in the ConcernLifecycle nested class, where two tests sharing `@TestInstance(PER_CLASS)` stores could interfere depending on execution order. The fix was `@TestMethodOrder` — ensure the application test runs before the suppression test creates its own concerns.

## Priority collisions — the false alarm

Six pairs of phases shared the same `@Priority` value. CDI doesn't guarantee ordering for equal priorities. This looked like a problem until I read each pair's `run()` method. Every collision was between phases that touch different data — different subgraph types, different node traits, different stores. SurfacingAggregation and Retokenisation at priority 12 don't share a single data dependency. The collisions are genuinely order-independent.

## The pattern

The audit found three CDI wiring bugs, one performance issue, nine silent phases, and four missing test integrations. All in a pipeline that compiled cleanly and passed every existing test.

The pattern is consistent: code arrives faster than its infrastructure. CDI annotations, progress reporting, test integration — these are second-order concerns that trail behind the primary implementation. Each phase is correct in isolation. The system-level properties — does CDI actually wire this? does the test actually run this? can you see what this phase is doing? — only emerge when someone stops building and starts checking.

The pipeline is ready for the Darwin re-run.re
