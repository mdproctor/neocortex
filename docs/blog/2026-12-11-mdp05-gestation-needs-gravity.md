---
layout: post
title: "Gestation Needs Gravity"
date: 2026-12-11
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [gestation, quality, engram, consolidation, mindmap, entity-resolution]
series: issue-1351-gestation-pipeline-darwin
---

# Gestation Needs Gravity

Continued from [The Volume Trap](2026-12-11-mdp04-the-volume-trap.md).

That entry diagnosed the problem: gestation adds volume but not quality. 70% orphan ratio, 123 contradictions unchanged, gap intensity rising. The consolidation phases were creating nodes that floated in space — no edges connecting them back to the entities they describe.

The fix turned out to be conceptually simple. When a phase creates a node, it must also create at least one edge. Gate at creation time, not in a post-processing sweep.

## Two Phases, Same Defect

`ExperienceConsolidationPhase` graduates raw experience memories into semantic COGNITIVE nodes — the transition from "I observed Darwin looking worried" to a consolidated belief. It was calling `addNodes()` in batch, discarding the returned IDs, and moving on. No edges. Every graduated belief was born disconnected from the graph.

The source memories already carry the entity references. The `related-entities` and `mentioned-entities` attributes are comma-separated lists of entity names, set during engram import. We resolve each name to a graph node via text search and create `about` edges from the graduated node to each resolved entity. Names that can't be resolved get flagged with an `unresolved-entities` property — the node still enters the graph, but the gap is visible.

![Before and after inline gating](images/gestation-inline-gating.svg)

`BehavioralSynthesisPhase` has the same structural defect but an easier fix. When CAPS settles and crystallises an attractor pattern, the source COGNITIVE nodes are already in hand — their IDs are right there in the `NodeClassification` records. We create `crystallised-from` edges from each BEHAVIORAL attractor to its source COGNITIVE nodes. For strengthened attractors, existing edges are checked first to avoid duplicates.

## From Three Phases to Twelve

The gestation test was running three consolidation phases: experience graduation, behavioral synthesis, merge detection. The codebase has twenty-four. Most don't need an LLM — they do structural analysis, graph enrichment, or pattern detection using data already in the stores.

We wired nine more into the gestation pipeline through `InceptionConsolidationFactory` — plain-Java factory methods that construct each phase without CDI. Schema discovery finds property patterns across same-type nodes. Goal resolution prunes and merges the goal graph. Sub-thought consolidation graduates recurring sub-thought patterns. The retokenisation phase builds a `SurfaceFormTrie` from all entity names in the graph and tokenises memory text — linking every name mention to its canonical node.

The phases run in `@Priority` order, which matters: access frequency tracking happens first, experience graduation produces COGNITIVE nodes that behavioral synthesis then consumes, and merge detection runs after both to catch new duplicates.

## The Orphan Test

"The Volume Trap" left a disabled test — `orphanRatioDoesNotIncrease`, annotated as a FINDING with the exact diagnosis of what needed to change. That test is now re-enabled. We also added assertions that edge count increases after gestation, and measurement tests for edge type diversity and subgraph density.

The edge type test is particularly telling. Before this work, gestation produced exactly the edge types that import created. Now there are `about` edges from COGNITIVE nodes and `crystallised-from` edges from BEHAVIORAL nodes — edge types that only gestation creates.

## What's Left

Entity fragmentation is the next problem. "Darwin", "Charles Darwin", and "Charles Robert Darwin" are still three separate nodes because Jaro-Winkler similarity between "Darwin" and "Charles Robert Darwin" is 0.68 — well below the 0.85 auto-merge threshold. The merge detection phase needs alias-aware matching: if two nodes share an alias, that's a stronger signal than string similarity alone. The import pipeline should register name parts as aliases during node creation, giving merge detection something to work with.

Retokenisation is wired but its effectiveness depends on how many entity names the trie captures. With alias registration, the trie covers name variants — "Charles", "Darwin", "Charles Darwin" all resolve to the same canonical node. Without it, the trie only matches exact node names.

The quality gate tests will tell us whether these changes actually improved the orphan ratio. That requires the Darwin engram, which lives outside the repo. The structural assertions are in place; the numbers will follow when the engram test runs.
