---
layout: post
title: "Let the LLM Write"
date: 2026-12-16
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [bioml, generation-pipeline, cognitive-model, narrative-psychology, architecture]
series: issue-1388-entity-first-generation
---

# Let the LLM Write

Continued from [Why Prose Is the Wrong Intermediate](2026-12-15-mdp01-why-prose-is-the-wrong-intermediate.md).

The previous entry argued that prose is the wrong intermediate between an entity inventory and a cognitive model. BioML — a structured markup language — would replace it: entities, events, psychological annotations, all in a custom indentation-based DSL that compiles deterministically to the connectome. No lossy extraction step.

I built the spike. Data model, parser, compiler, generator, inventory compiler. Ran it against Darwin. It worked — 330 entities parsed, compiled, 15 events with per-participant psych annotations, mechanism chains, grounds. The parser needed hardening three times for format deviations the LLM introduced, but the pipeline held.

Then I looked at the numbers honestly, and the design fell apart.

## The comparison that broke the argument

The prose biography was 961 words for the Beagle period. BioML was 7,659 words. BioML covered 18 of 18 key topics. The biography covered 8. I nearly reported this as "BioML covers more." But that's not a format comparison — it's a volume comparison. At eight times the word count, of course it covers more. The right question: would 7,659 words of prose have covered 18 topics too? Almost certainly.

The real advantages of BioML over prose are structural: no extraction step, explicit psych annotations, per-participant perspectives, machine-readable from the start. The coverage advantage was an artifact of unequal output volume.

## LLMs write prose, not markup

The deeper problem surfaced when I examined the generated BioML closely. The parser had to be hardened three times in one session: `confidence: documented` instead of `stated` (the LLM invented a value not in the spec), `novelty=extreme` instead of a number (qualitative where the format demanded quantitative), `version: 0.4` where the parser expected an integer. These aren't bugs — they're the LLM interpreting the format spec rather than following it. And a custom DSL it learned from a few hundred tokens of system prompt will never be as reliable as JSON, which it's seen millions of times in training.

The content quality tension is worse. When an LLM fills in `felt:`, `mechanism:`, `trigger:` fields, it's doing constrained generation — spending cognitive effort on format compliance that could go into richer content. By block thirty, the structured fields become a template it fills in rather than a framework it thinks within. The first few psych annotations are insightful. The fiftieth is mechanical.

Compare what the biography produced in 440 words of flowing prose: "He learned early to manage the expectations of others by compliance rather than confrontation — a strategy that would become his default response to conflict for the rest of his life." That's a life-spanning psychological insight woven naturally into narrative. BioML has no clean place for it. It's not one event, one relationship, or one reflection. It's a thread that connects everything.

## The literature already solved this

McAdams' life story model (1985, 1993) distinguishes four components of identity narrative: nuclear episodes (what happened), imagoes (characters), ideological setting (worldview), and thematic lines (recurring patterns). The critical insight: thematic lines are discovered retrospectively, not generated alongside episodes. You tell the events, then the themes emerge from the pattern across them.

Habermas and Bluck (2000) describe four types of global coherence in life narratives: temporal (when things happened), biographical (cultural template of a life), causal (how events caused development), and thematic (recurring ideas across high points and low points). Thematic coherence — the thing that makes a life story feel like it belongs to one person — is what you see when you look across events, not what you write alongside them.

This maps directly to a cycle architecture.

## Seed then cycles

![BioML cycle architecture](images/bioml-cycle-architecture.svg)

The seed generation writes labelled, entity-tagged prose. `@event`, `@period`, `@goal`, `@relationship` headers with dates and entity references provide navigation. The body is prose — the LLM writing at its best. No `felt:` fields, no `mechanism:` chains, no `computed` blocks. Just rich, exhaustive, natural text within a navigational scaffold.

Then gestation cycles add progressive resolution:

**Cycles 1–2** read all the events together and discover cross-cutting themes — compliance as strategy, the father's shadow, faith versus science. These are `@thread` blocks with `kind: wound` or `kind: muse`, spanning the full life, anchored to the events where they manifest. This loops until no new themes emerge.

**Cycle 3** annotates — reads each event's prose in context and adds the structural psychology: felt emotions, mechanism chains, appraisal values, participant perspectives. This is annotation, not extraction. The prose is right there in the same context window. The LLM isn't guessing what distant text meant — it's making the implicit explicit.

**Cycle 4** computes — CAPS weights, drive intensities, personality facets. Mathematical settling from the annotations. The transition from life record to running mind.

Each cycle produces a resolution layer. The seed is full-detail prose. Themes are abstractions. Annotations are structured metadata. CAPS values are computation. Each layer anchors to the one below it. Retrieval enters at whatever level is needed and can drill down to the original prose.

## Nothing is deleted

Consolidation merges and summarises but never removes. A consolidated summary supersedes the granular events it was derived from, but those events stay — pushed down in visibility, not deleted. Any current belief can be traced back through the consolidation chain to the specific prose block where it originated.

The principle: capture exhaustively, consolidate upward, anchor downward, delete nothing. The difference between a life record and an engram isn't the content — it's the zoom level.

The same lifecycle applies regardless of source. Historical literature, ongoing conversations, sensor data — the format doesn't care. A `@event` with entity references is structurally identical whether it came from Darwin's autobiography or a conversation five minutes ago. The source is just a field. That unification is for later, but the architecture doesn't preclude it.

What changed today: BioML is not a replacement for prose. It's the navigational scaffold around prose, with structure that builds incrementally through cycles of increasing abstraction — grounded in how narrative identity actually works.
