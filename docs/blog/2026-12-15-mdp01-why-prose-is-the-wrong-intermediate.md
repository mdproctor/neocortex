---
layout: post
title: "Why Prose Is the Wrong Intermediate"
date: 2026-12-15
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [bioml, generation-pipeline, cognitive-model, format-design, knowledge-graph]
series: issue-1388-entity-first-generation
---

# Why Prose Is the Wrong Intermediate

Continued from [What the LLM Forgot to Mention](2026-12-14-mdp09-what-the-llm-forgot-to-mention.md).

The entity-first experiments proved the inventory approach works — a merged inventory captures 45% more entities than any single approach. But the inventory-guided prose experiment hit a wall: 96.5% entity coverage alongside zero hallucination protection. Forcing 85 entities into narrative creates pressure to fabricate details about each one to justify inclusion. Coverage measures inclusion, not accuracy.

That led to a question that turned out to be more fundamental than the experiments: why is prose in the pipeline at all?

## Both writer and reader are LLMs

The generation pipeline writes prose biography, then extracts entities and relationships from it. The writer is an LLM. The reader is an LLM. Neither benefits from narrative connective tissue, paragraph structure, or literary flow. What the downstream consumer needs is typed entities, directed relationships, psychological primitives, and provenance. What prose gives it is a dense, ambiguous surface to parse.

Prose is an intermediate representation optimised for neither end of the pipeline.

## BioML

BioML is a structured markup language designed for LLM consumption. Indentation-based, no curly braces, with `@entity`, `@event`, and `@period` blocks, inline relationship syntax, and psychological annotations that map to the cognitive pipeline's subsystems:

```
@entity sulivan
  type: person
  canonical: "Bartholomew James Sulivan"
  confidence: stated
  source: beagle-diary

  @period beagle-voyage (1831-1836)
    > friend-of darwin
    > colleague-of darwin

    psych
      felt: respected, relaxed, safe
      pattern: secure-attachment
      mechanism: practical-competence → mutual-respect
      trigger: shared-physical-work

      computed
        appraisal: conduciveness=0.7 control=0.6
        emotion: admiration(0.6)
        caps-input: low-threat, social-reward
        evidence-weight: declared
```

The `psych` block has two layers. The human-readable layer (`felt`, `pattern`, `mechanism`) is what the LLM generates — natural language it's good at. The `computed` overlay is what the pipeline reads — SEC dimensions, OCC emotions, CAPS input nodes. The compiler maps one to the other. No interpretation step, no ambiguity.

Events are top-level and multi-entity. The slavery argument at Bahia involves both Darwin and FitzRoy — described once, with per-participant psychological perspectives, instead of duplicated under each person's entry.

## The architecture that survived adversarial challenge

I started with the assumption that BioML and the connectome would be isomorphic — the same information in two representations. Claude challenged this: the cognitive model is deliberately lossy. Nodes merge. Memories get retired. Confidence decays. An agent's mind is shaped by what it has forgotten as much as by what it remembers. BioML wants to be complete. The cognitive model wants to forget. They can't be the same document.

What emerged is cleaner. BioML is the life record — persistent, append-mostly, never forgets. The connectome is the current mind — ephemeral, compiled from BioML, deliberately lossy. They serve different purposes with different lifecycles.

![BioML architecture](images/bioml-architecture.svg)

The connection between them is selective enrichment. When the agent lives, significant events and useful computed data stream back to BioML: CAPS attractors, trust values, graduated experience propositions, evidence weight. Not a full connectome dump — that would capture degraded state and try to undo the cognitive model's own forgetting on recompile. Just the parts that help BioML produce a higher-fidelity agent next time it's compiled.

## Evidence weight and path dependence

A slowly-learned CAPS connection resists change differently than a freshly-compiled one. That's path dependence — the journey matters, not just the destination. BioML captures this through an evidence weight continuum: declared (heuristic from source quality, for biographical entries), partially computed (after import loop gestation), fully computed (from lived experience with real CAPS precision).

The question that clarified the whole architecture: can BioML alone restore a behaviorally equivalent agent without a connectome snapshot? The answer, once you think it through, is yes. CAPS weights are reproducible from BioML annotations if those annotations use the pipeline's own vocabulary — and biographical seeding already initialises CAPS from declarative descriptions. Lived experience captured through stream updates produces the same kind of annotations, just more precise. The connectome snapshot becomes an optimisation for exact numerical replay, not a necessity.

The calibration loop — measuring divergence between recompiled and lived connectomes, then adjusting what BioML captures — is itself a research question. It reveals which cognitive state is load-bearing for behaviour and which is implementation noise.

## Multi-resolution memory

BioML's core is structured and always loaded. Linked prose supplements provide depth on demand — factual narratives for deeper appraisal when the structured annotations aren't enough. This maps to Psyche's consolidation hierarchy: entity-level patterns are behavioural attractors, event descriptions are graduated cognitive nodes, prose supplements are the raw experience memories the connectome has consolidated away but BioML preserves.

The prose didn't go away. It moved from the primary representation — the thing we extract from — to the supplemental expansion — the thing we reach for when depth is needed. Structure first, prose second.

## What the spike needs to prove

Nine design decisions captured, a spec written, and a plan ready. The spike generates BioML for the Darwin Beagle SA entities from the existing inventory, compiles it to a connectome, and measures against the prose-extracted baseline. The key empirical question: does BioML-compiled output match or exceed what 53 LLM calls of prose extraction produce? The format design says it should. The numbers will say whether it does.
