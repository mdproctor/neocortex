---
layout: post
title: "The Gap the LLM Can't Bridge"
date: 2026-12-29
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [bioml, pipeline, ambivalence, condensation, graph]
---

# The Gap the LLM Can't Bridge

The Darwin observation data had been nagging at me. 87.6% of lesser-known entities — anyone the model doesn't recognise from training data — had zero cognitive connections. No beliefs about them, no fears, no reflections. The well-known entities averaged 14.8 connections each. The lesser-known ones, 0.4.

The root cause turned out to be embarrassingly simple. We condense the entity inventory before passing it to generation prompts — strip it down to `{id, name, type}` to save tokens. For Darwin, Emma, FitzRoy, the LLM fills in the blanks from what it already knows. For Bartholomew Sulivan or John Stevens Henslow, it has nothing to work with. The significance description — one sentence per entity, explaining why they matter to the subject — was being thrown away at exactly the point where it mattered most.

![Condensation gap: before and after](images/2026-12-29-condensation-gap.svg)

The fix is three lines of production code across two condensers. Retain significance when present, skip when absent. The token cost is negligible — one sentence per entity — but the information asymmetry it eliminates is the difference between a connected biography and one where most of the cast exists as names on a page.

Both `BiomlGenerator.condenseInventory()` and `InventoryCondenser.condenseWithRelationships()` had the same gap. The orchestrator pipeline uses the second one, so fixing only the first would have left the production path broken.

## Closing the ambivalence stack

The rest of the session was about hardening the ambivalence pipeline — the approach/avoidance tension representation that landed last week. The original implementation got the data model right but left four gaps in the supporting infrastructure.

The validator didn't know about the new structure. `approach` and `avoidance` are sub-blocks with their own keys (`description`, `pad`), and tensions with poles need a `subject` field. Without validation, a tension with a missing subject passes silently through parsing and produces a null entity reference at compile time. We added the sub-block recognition, the key sets, and three semantic checks: subject required when poles are present, PAD must have exactly three values, and each value must be in [-1, 1].

The compiler had no upsert logic. Re-importing the same BioML created duplicate stance nodes — the graph accumulated orphans. The fix searches for existing stances by traits and subject-id before creating. I initially included the subgraph ID in the search query, which made it always miss — the second compile creates a new subgraph with a different ID, so the old nodes are invisible to the search. Dropping the subgraph filter fixed it. The trait + property combination is unique enough.

The merge phase concatenated tensions instead of deduplicating. When two scoped BioML documents contain the same tension, both copies survived into the merged document. We added `mergeAmbivalentTensionsById`, following the existing `mergeThemesById` pattern — group by id, last-wins for poles and subject.

![Ambivalence stack: four layers of defence](images/2026-12-29-ambivalence-stack.svg)

Each layer catches a different class of problem at a different point in the pipeline. Validation catches malformed input. Merge dedup catches cross-document duplication. Compiler upsert catches re-import duplication. The runtime detection phase — the capstone, next in the queue — will find emergent stance pairs that weren't authored explicitly.

## The parallel discovery fix

One other change worth noting: L0 period discovery in the orchestrated pipeline now runs in parallel across periods. The sequential loop was adding ~12 seconds of unnecessary latency for Darwin-scale subjects with five periods. The discovery calls are independent — they share the same condensed inventory but don't depend on each other's results. All event prose calls across all periods now also run in one parallel batch instead of per-period batches. The cross-layer barrier is unchanged: all L0 work completes before L1 discovery starts.

The parser also picked up the same multi-line description fix that events got last session. `parsePeriod`, `parseTheme`, and `parsePole` were all calling bare `value` instead of `parseMultiLine()`, silently truncating any description that wrapped across lines. Same root cause, same one-line fix, three sites.
