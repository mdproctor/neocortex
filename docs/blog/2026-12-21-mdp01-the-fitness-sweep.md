---
layout: post
title: "The Fitness Sweep"
date: 2026-12-21
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [consolidation, pipeline, maintenance, convergence]
---

# The Fitness Sweep

The consolidation pipeline had been accumulating quiet problems. Priority collisions meant CDI couldn't guarantee execution order for five pairs of phases. Twelve of the thirty-seven phases ran without reporting any progress — invisible to the monitoring infrastructure. And the EngramSerializer was silently mangling attribute keys on round-trip, breaking the idempotency guards that prevent phases from re-processing already-graduated memories.

None of these individually caused a failure. Together they made the pipeline unreliable for the convergence loop that gestation depends on.

## Packed Priorities

The phases were numbered with single-digit gaps — 10, 11, 12, 14, 15, 16, 17, 17, 18, 19... Two phases at priority 17 meant CDI picked one arbitrarily. Same at 22, 25, 28, and 51. The collision at 51 was the worst: QualityInspectionPhase and QualityRemediationPhase both at the same priority, but remediation takes inspection as a constructor argument. If CDI happened to run remediation first, it would operate on stale data.

The fix was straightforward — renumber all thirty-seven phases at increments of ten, from 10 through 370. Each collision got resolved in the right direction (detect before adapt, infer structure before describing it, inspect before remediating). Nine empty slots between each phase means future phases can be inserted without cascading renumbers.

![Priority renumbering: packed to 10-wide spacing](images/2026-12-21-priority-renumbering.svg)

KnowledgeEnrichmentPhase got CDI annotations at the same time. It was factory-only — invisible to CDI discovery, running at `Integer.MAX_VALUE` (dead last) when injected. It belongs at priority 200, after SchemaDiscovery builds the type registry it depends on and before the description generation phases that should describe enriched content.

## Silent Phases

Twelve phases did substantive work — LLM calls, O(n²) comparisons, complex graduation pipelines — but reported nothing through the progress SPI. The pattern already existed in ConfidenceCalibrationPhase and EdgeInferencePhase: a volatile `ProgressScope` field, a setter override, `beginSubStage` calls wrapping logical stages. We added the same pattern to all twelve.

The interesting part was choosing what to report. ExperienceConsolidationPhase has a single "graduate" stage wrapping the candidate loop. BehavioralSynthesisPhase has a "synthesize" stage around the per-agent CAPS settle loop. MergeDetectionPhase has a "process" stage around the per-subgraph detect-and-merge loop. GoalPrioritizationPhase needed two stages — "prioritize" for active goals and "decay" for dormant/abandon checks. The substage boundaries follow the phase's own logical structure, not an arbitrary uniform pattern.

## The Serializer Round-Trip

This was the one that actually caused divergence. EngramSerializer converts memory attributes to JSON for the engram format. For known keys, it has an explicit mapping (`event-type` → `event_type`). For unknown keys — anything added by consolidation phases — it was applying `replace('-', '_')` as a fallback. The importer had no reverse mapping.

So `source-memory-id` became `source_memory_id` on round-trip. ExperienceConsolidationPhase checks for `source-memory-id` to know whether a memory was already graduated. After a serialize/reimport cycle, that guard was invisible. The pipeline re-graduated everything — 46,965 structural mutations where there should have been zero.

Two fixes: the serializer now preserves unknown keys as-is, and the importer has a catch-all that passes through any JSON field not in its structural fields set. The code review caught that `subject` was missing from the structural set — without it, the subject ID would leak into memory attributes on every cycle.

## SchemaDiscovery's False Mutations

SchemaDiscoveryPhase was the reason `totalMutations()` never reached zero. It unconditionally overwrote `schema.*` properties on type nodes every pass — reporting around 275 `nodesUpdated` even when every value was identical to what was already there. A `putIfChanged` guard that compares before writing was all it took. `totalMutations()` now converges alongside `structuralMutations()`.

## What This Opens Up

The convergence loop in the gestation pipeline depends on `totalMutations()` reaching zero — that's how it knows the graph has stabilised. With SchemaDiscovery's false mutations gone and the serializer preserving keys on round-trip, the loop can now converge reliably. The priority renumbering means new phases can be added to the pipeline without worrying about collisions or cascading renumbers. And the progress reporting makes the consolidation tick visible to any monitoring that hooks into the ProgressScope SPI.

The pipeline went from thirty-seven phases with five hidden ordering bugs, twelve invisible stages, a broken round-trip, and a convergence metric that lied — to a clean chain with verified ordering, full observability, and honest convergence tracking.
