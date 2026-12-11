---
layout: post
title: "The Volume Trap"
date: 2026-12-11
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [gestation, quality, engram, consolidation, mindmap, caps]
series: issue-1351-gestation-pipeline-darwin
---

# The Volume Trap

I had a hypothesis: gestation should improve engram quality because it can see the whole graph. The extraction pipeline processes passages in isolation — it doesn't know that "Darwin" and "Charles Robert Darwin" are the same person, can't infer relationships from co-occurrence, can't spot contradictory confidence values. Gestation loads the full graph into memory, runs consolidation phases, and should produce something better than the sum of its parts.

We built a test to find out. Import Darwin's engram (208 nodes, 575 edges, 438 memories), run CAPS settling from the derived disposition, then three passes of consolidation — experience graduation, behavioral synthesis, merge detection. Measure everything before and after.

The numbers looked impressive at first. 788 nodes became 1,302. 438 memories became 874. 142 raw experiences graduated to COGNITIVE beliefs. 501 behavioral attractors crystallised from CAPS settling. The personality model advanced 37 generations of learned weights.

Then I looked at quality.

## What the Numbers Actually Said

![Gestation quality delta](images/gestation-quality-delta.svg)

The orphan ratio — nodes with zero edges connecting them to anything — went from 51% to 70%. Every one of those 514 new nodes was disconnected from the graph. Gestation produced 142 graduated beliefs about Darwin's life with no edges linking them to the entities they describe. 501 behavioral attractors floating in space, unmoored from the situations that produced them.

Contradictions: 123 before gestation, 123 after. Gestation didn't fix a single one.

Mean gap intensity rose from 18.7% to 25.0%. More gaps, not fewer.

The only metric that improved was trait coverage — 503 nodes had traits before, 874 after. Structural type assignment works. Everything else either stagnated or got worse.

## The Architectural Insight

The problem isn't that the consolidation phases are broken. `ExperienceConsolidationPhase` correctly identifies experiences worth graduating. `BehavioralSynthesisPhase` correctly settles CAPS attractors. The problem is that they create nodes without connecting them to the graph. A graduated belief about Darwin's voyage on the Beagle should have edges to "HMS Beagle", "Charles Darwin", and "voyage" — but the phase doesn't create them. It writes the node and moves on.

The fix is architectural: quality must be gated at node creation time, not in a post-processing sweep. If a phase creates a node, it must create at least one edge connecting it to the existing graph. An unconnected node is a defect at the phase level. Catching it in a quality scan afterward means you've already polluted the graph.

This extends to entity resolution. The extraction pipeline leaves "Darwin", "Charles Darwin", and "Charles Robert Darwin" as three separate nodes because Jaro-Winkler similarity between "Darwin" and "Charles Robert Darwin" is 0.68 — well below the merge threshold. Memory text is full of unresolved references like "Charles" that never get linked to a node. The entity tokenisation system exists (`SurfaceFormTrie`, `EntityTokeniser`) but isn't wired into gestation at all.

## What This Means for Franklin

I was about to start commissioning Benjamin Franklin — the first synthetic with real-world connectors. High diversive curiosity, natural networker, polymath pattern. The kind of character that would exercise every dimension of the cognitive model.

But running Franklin through the same pipeline would just produce another engram with 70% orphan nodes and 123 unresolved contradictions. I deferred Franklin until the pipeline is fixed. The quality improvements need to land first: inline gating, entity resolution, contradiction resolution, and the missing consolidation phases that need an LLM.

There's a larger question too. The Python extraction pipeline is a prototype — always intended to become Java eventually. If generation and gestation share entity resolution code, the same quality gates apply at both stages. A name mention unresolved at extraction time gets caught immediately, not discovered during gestation. That migration argument is stronger now than it was before this test existed.

The gestation test stays. It measures 12 quality dimensions with pre/post comparison, and the orphan ratio assertion is disabled as a FINDING — a test that documents what should be true but isn't yet. When the fix lands, the test enables. That's TDD for infrastructure: write the assertion first, then make it pass.
