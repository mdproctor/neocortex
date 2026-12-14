---
layout: post
title: "Why the Graph Was Half Orphans"
date: 2026-12-14
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [extraction, llm, quality, generation-pipeline, multi-pass]
---

# Why the Graph Was Half Orphans

The generation pipeline extracts a cognitive graph from biographical text — entities, relationships, affect, cognitive content — by sending each passage through an LLM. One prompt, one call, everything at once. The resulting graph had a 51.6% orphan ratio. More than half the nodes had zero edges. The LLM was finding entities but not connecting them.

The extraction prompt asked for twelve entity types, relationships with cross-type guidance, contradictions against existing graph state, mention tracking with pronoun resolution, PAD affect scores, and cognitive classification — all in a single system prompt. The LLM spread its attention across all of these concerns and did none of them well. Relationship extraction suffered most, because it requires the most reasoning: you have to identify two entities and infer how they relate. Everything else is essentially labelling.

## The fix: each prompt does one thing

We split the monolithic prompt into three focused passes per passage:

**Pass 1 — Structure.** Entities and relationships only. The prompt is explicit: "every entity MUST connect to at least one other entity via a relationship. An isolated entity with no relationships is a failure." No properties, no affect, no cognitive types. Just who exists and how they connect.

**Pass 2 — Enrichment.** Given the entities from Pass 1, extract properties, PAD affect, and cognitive content (beliefs, fears, intentions). The LLM now has entity context — it knows who's in the passage — and can focus entirely on depth. It also sees existing graph state for each entity, so contradictions are detected against what's already there, not in a vacuum.

**Pass 3 — Synthesis.** After all 26 passages are processed, one final call receives all entity names and asks for relationships that span passages. Darwin mentioned in passage 2, Henslow in passage 5 — their mentorship relationship is invisible to per-passage extraction. Synthesis catches it.

![Single pass vs multi-pass extraction](images/multi-pass-extraction.svg)

The cost is roughly 2x LLM calls per passage (53 total vs 26), plus one synthesis call. For a generation pipeline that runs infrequently — once per subject, not per request — this is an easy trade.

## The measurement problem

Before we could claim multi-pass extraction improved quality, we had to solve a subtler problem: the quality baseline drifted between runs. I ran the same pipeline on the same data twice and got 1369 nodes one time, 1370 the next. 18,235 edges vs 18,303. The LLM is non-deterministic — `KnowledgeEnrichmentPhase` and `QualityRemediationPhase` both call an LLM during gestation, and their outputs vary.

If the noise floor is 68 edges, claiming a prompt change improved edge count by 50 is indistinguishable from randomness.

We built a variance envelope: run the pipeline N times on the same input, compute the spread for each metric, and only claim improvement when the delta exceeds 2σ of the combined standard error. The pinned `quality-baseline.json` stays committed to git as the reference. Each test run writes a separate `generation-latest.json` that isn't committed — the latest is the observation, the baseline is the floor.

## What this opens up

The multi-pass architecture is the foundation, not the destination. Each prompt can now be iterated independently — a better structure prompt doesn't risk regressing enrichment quality, and vice versa. The variance envelope gives us a statistical test to distinguish real improvement from noise. And the cross-subject comparison framework is ready for when Franklin goes through the pipeline — same infrastructure, different data, different quality profile.

The 51% orphan ratio was the signal that something fundamental was wrong with the extraction approach. Splitting attention across too many concerns in a single prompt is the LLM equivalent of asking someone to simultaneously drive, navigate, and write a shopping list. They can do any one of those well. All three at once, and you get lost.
