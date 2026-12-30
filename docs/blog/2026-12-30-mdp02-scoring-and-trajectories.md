---
layout: post
title: "Dead Weight and Live Data"
date: 2026-12-30
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [biographical-pipeline, scoring, trajectories, configuration]
---

# Dead Weight and Live Data

The biographical pipeline's gestation phase runs 28 consolidation passes over a
subject's mind map and memories. When it finishes, it produces an engram — but
until today it had no way to assess what it produced. The Python pipeline ran a
15-dimension richness scorer post-convergence. The Java pipeline didn't.

`ConnectomeScorer` already existed in the `cognition` module — 15 dimension
implementations covering affect, emotions, appraisal, action tendencies, drives,
goals, relationships, cognitive distortions, moral reasoning, defense mechanisms,
theory of mind, cultural context, sub-thoughts, and habituation. The problem was
dependency: `generation-pipeline` doesn't depend on `cognition`, and adding that
dependency would pull in the entire cognitive runtime for one scorer.

## The dead weight

We audited every dimension's actual runtime dependencies. The scorer takes a
`StoreContext` record that requires five fields: `MindMapStore`, `CaseMemoryStore`,
`CapsEngine`, `CognitiveDefaultsRegistry`, and `tenantId`. The audit found that
zero of the fifteen dimensions call `ctx.caps()` or `ctx.defaults()`. The scorer
reads nodes and memories, counts things, grades them. The two heavyweight fields
are dead weight — carried through every call site but never read.

![ConnectomeScorer before and after the move](images/scorer-move.svg)

The fix was clean once the dependency audit cleared the path. We created a slim
`ScoringContext(MindMapStore, CaseMemoryStore, String tenantId)` — just the three
things the scorer uses — and moved the entire scoring package to
`mindmap-intelligence`. That module already hosts consolidation phases with the
same dependency profile. `generation-pipeline` already depends on it. No new
dependency needed.

One surprise from the move: `mindmap-intelligence` has a `NoCitationInTextTest`
that scans all string literals for theory-owner initials. The scorer's dimension
detail messages used "OCC" and "SEC" abbreviations — theory-owner initials that
shouldn't appear in strings that could be recalled into prompts. We replaced them
with descriptive terms: "distinct emotion types" and "appraisal dimensions."

The wiring itself was three lines: create a `ScoringContext` at the end of
`runGestation()`, call the scorer, return the `ConnectomeReport` through
`GenerationResult`. Every biographical pipeline run now gets a 15-dimension
quality assessment as part of its output.

## Trajectory synthesis — from point estimates to life arcs

With scoring wired, we moved to the next gap: the Python pipeline synthesises
trajectories from enriched point estimates — how a subject's attributes evolve
over their biography. The Java pipeline has nothing equivalent.

The Python script produces five trajectory types. The original issue listed a
different five. We're building all eight unique types: habituation, defense
patterns, belief evolution, relationships, theory of mind, affect/PAD, drive
intensity, and goal progress.

What made the design interesting was a question about configurability. Not
which extractors to run — I want them all on, maximum data — but *how* they
group the data. Grouping is the real experimental variable: per entity gives
the richest trajectories but costs more computation. Per type across entities
is fast but loses the individual narrative. I want to run Darwin with one
grouping strategy, re-run with another, and compare the engrams knowing
exactly what produced each.

![Trajectory synthesis phase with 8 extractors](images/trajectory-extractors.svg)

This pushed the design toward a configurable phase where the settings travel
with the output. Each trajectory memory records the config that produced it
in its attributes — `trajectory-config-grouping=PER_ENTITY`,
`trajectory-config-trend-threshold=0.1`. Comparing two engrams tells you what
was different.

The data availability split turned out to be interesting: four trajectory types
(habituation, affect/PAD, drive, goal progress) have structured attributes
already populated by the LLM extraction pipeline. Four others (defense patterns,
belief evolution, relationships, theory of mind) don't — their Python equivalents
read nested JSON that the Java flat-attribute model doesn't support. Those four
will use keyword scanning of memory text, the same approach the
`ConnectomeScorer` dimensions use. When canonical memory attributes land
upstream, the keyword-scanning extractors can be upgraded to direct reads without
changing the trajectory output format.

## Configuration as a pipeline concern

The trajectory work surfaced a broader idea: every stage of the biographical
pipeline has speed-vs-quality tradeoffs that could be configurable. Extraction
parallelism, gestation convergence thresholds, authoring prompt variants — all of
these are knobs that someone running experiments would want to adjust and record.
The trajectory config is the first implementation of this pattern. A separate
issue captures the pipeline-wide vision: per-stage configuration objects, settings
recorded alongside output, and the ability to run experiments on shorter datasets
— select passages or specific periods of a subject's life — to test different
configurations cheaply before committing to a full run.

## What review caught

The implementation landed as designed — all eight extractors, the config
recording, the keyword-scanning fallback for unstructured types. Review found
one real bug: trajectory synthesis was wired inside the consolidation loop,
which runs three passes. Memories are append-only. Three passes, three copies
of every trajectory. The fix was to run it once after the loop converges,
which is what the spec intended anyway — read the final enriched state, not
participate in convergence.

Review also caught a naming mismatch: the extractor stored
`trajectory-type=relationships` but `TrajectoryImportPhase` normalises the
Python equivalent to `relationship-trajectories`. A consumer filtering by type
would see one but not the other. Small fix, the kind of thing that only
surfaces when you check consistency across two codepaths that produce the same
data shape.
