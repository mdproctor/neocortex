---
layout: post
title: "When the Graph Grades Itself"
date: 2026-12-13
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [quality, inspection, findings, remediation, consolidation, cognitive-graph]
series: issue-1376-pipeline-progress
---

# When the Graph Grades Itself

The cognitive pipeline builds a knowledge graph from raw passages. Nodes get created, edges form, contradictions get resolved, confidence values get calibrated. But after all that work, we have no structured answer to a basic question: is the graph any good?

`DarwinGestationTest` has been answering this with ad-hoc metric queries — orphan counts, contradiction counts, gap intensity means, density ratios. Each metric is computed separately, asserted separately, and understood only in the context of that specific test. There's no unified report, no machine-readable output, and critically, no way for the pipeline itself to act on what it finds.

## The missing feedback loop

The pipeline cycle is supposed to be generate → gestate → inspect → remediate → converge. We've built generate and gestate. Inspection is the next piece — and it's the one that makes the cycle a cycle rather than a straight line.

What makes this different from just running `MindMapAnalyzer` and counting things: every finding carries a **specific question** that an LLM can answer to fix it. An orphaned node isn't just "node X has no edges" — it's "Who is Charles Darwin's grandmother? What is her relationship to the subject?" A noise node isn't just "low confidence, single mention" — it's "Is 'the Beagle' a distinct entity or a reference to 'HMS Beagle'?"

The question is the bridge between detection and remediation. Without it, the pipeline can tell you something is wrong but can't tell a downstream LLM what to do about it.

## Eight categories, one framework

![Pipeline flow showing where quality inspection sits](images/2026-12-13-inspection-pipeline-flow.svg)

The design settled on eight finding categories, each wrapping an existing detector:

| Category | Detector | What the question asks |
|----------|----------|----------------------|
| Orphaned nodes | `MindMapAnalyzer.orphanNodes()` | Who is this? What connects them? |
| Noise nodes | Confidence + mention count | Is this a real entity or an extraction artifact? |
| Knowledge gaps | `InformationGapDetector` | What do we know about this missing property? |
| Unresolved contradictions | `MindMapAnalyzer.contradictions()` | Which of these conflicting claims is correct? |
| Weak edges | Unvalidated edge scan | Is this relationship actually supported? |
| Confidence clustering | Default-value grouping | How certain are we really about this entity? |
| Missing references | Surface form trie scan | Who or what is this unrecognised proper noun? |
| Structural anomalies | k-core decomposition | Should this isolated cluster be connected? |

Most of these are thin wrappers around code that already exists. The value isn't in the detection — it's in the typed `InspectionFinding` record that pairs each finding with an answerable question and enough context (node properties, edge lists, memory excerpts) for an LLM to actually answer it.

## The delta question

A single snapshot tells you the graph has problems. What you actually want to know is whether the problems are getting *better* or *worse* across consolidation passes. The sentinel node pattern — storing previous category counts on a `_quality-inspection-state` node, same approach `ExperienceConsolidationPhase` uses for graduation cursors — gives delta comparison without any new storage mechanism. Run once, you see counts. Run again, you see which categories improved and which didn't.

This is where the cycle starts to close. If orphan counts dropped from 15 to 8 after enrichment but contradiction counts went up from 2 to 5, the pipeline has the data to decide what to prioritise in the next remediation pass.

## The dependency that matters

The design for `QualityInspectionPhase` runs at `@Priority(50)` — after every content-producing, confidence-adjusting, and goal phase has had its turn. It has to: the inspection is meaningless if it runs before confidence calibration, because half the "noise node" findings would be false positives from uncalibrated defaults. The ordering is the design.

What comes next — LLM remediation (#1372) and concern management (#1373) — both consume the `InspectionReport` this phase produces. The report is the contract between "what's wrong" and "what to do about it." Getting the finding types right now saves rework later.

