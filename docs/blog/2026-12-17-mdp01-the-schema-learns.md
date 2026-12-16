---
layout: post
title: "The Schema Learns"
date: 2026-12-17
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [bioml, schema-evolution, generation-pipeline, cognitive-model, design-review]
series: issue-1388-entity-first-generation
---

# The Schema Learns

Continued from [Let the LLM Write](2026-12-16-mdp01-let-the-llm-write.md).

The previous entry described a design pivot: BioML moved from a full structured DSL to lightweight prose with navigational headers. The LLM writes rich content within `@event`, `@period`, `@belief` blocks — prose bodies, not structured fields. Psychological annotations come later, in Cycle 3, when a focused LLM pass reads the prose in context and adds the vocabulary CAPS needs.

The design felt right. It also felt suspiciously neat — six decisions (D10–D16) that all agreed with each other, made in one session, by one person. So I ran an adversarial review to find the holes.

## What the review found

The design held. No decision was overturned. But the review found real gaps — the kind that would have caused rework if they'd surfaced during implementation.

**Convergence was undefined.** D12 said cycles 1-2 loop "until settled." Settled how? The reviewers pressed: what's the stopping criterion? The answer turned out to be mechanical: zero new `@theme`-class blocks in the most recent iteration, bounded at four iterations max. Not an LLM judgment — a block count. Obvious in retrospect, but the spec didn't say it.

**Themes had no home.** D15 said themes emerge in cycles 1-2. D6 defined the format. Neither defined a `@theme` block type. The parser's else branch silently dropped unknown `@` markers — so cycle 1-2 output would vanish. The convergence detector would see zero theme blocks (because the parser ate them), report "converged," and the pipeline would exit after one cycle. A compound failure that only appears when you trace across three components.

**Supersession had no syntax.** D11 described layered consolidation — content is permanent, understanding is layered, old blocks are superseded not deleted. But the BioML format had no way to mark a block as superseded. No `superseded-by:` field. No block-id addressing scheme. The concept existed; the mechanism didn't.

These are exactly the kind of gaps adversarial review is for. Each decision was internally consistent. The problems lived in the spaces between decisions — where one assumed a capability another hadn't defined.

## The format question that led somewhere

The review settled the gaps, but a conversation about format stability led to something more interesting.

The cognitive pipeline already uses blocks to structure LLM prompts. `[PERSONALITY]`, `[MOOD]`, `[BELIEFS]`, `[GOALS]` — navigational labels that tell the LLM what kind of content it's reading, with prose inside. The parallel with BioML's `@event`, `@theme`, `@belief` markers was obvious: same design principle, different direction. The prompt blocks are input to the LLM; the BioML blocks are output from it.

This raised a question: should BioML metadata fields use YAML? The current `key: value` syntax is YAML-shaped anyway. Making it explicit would give us YAML tooling for free.

The answer was no, and the reason was instructive. YAML is something LLMs know well — too well. Given free-form YAML, they get creative with it. Anchors, complex nesting, multiline string styles, comments. Each variant is valid YAML but creates parser surface area. The current closed-key-set approach is *simpler than YAML on purpose*. The constraint is a feature.

But that leaves a real problem: what happens when the LLM writes a field that isn't in the schema? `significance: high` on an event. `emotional_weight: strong` on a participant. The parser's `KNOWN_KEYS` set rejects it, but then what?

## D17: Let the LLM invent, then learn from it

The conventional approach would be mid-stream correction — catch the invalid field, inject feedback, make the LLM fix it. But you can't inject tokens into an ongoing LLM generation. The context window is the LLM's memory. Within a single call, it won't forget what it's doing mid-document, and it won't hear your correction until the call is over.

So: let it write. A mechanical Java validator sits between the LLM output and the parser. It strips unknown fields — simple state machine with a closed key set per block type. The stripped fields go to a deviation catalog: block type, field name, value, frequency.

![BioML schema enforcement pipeline](images/bioml-schema-enforcement.svg)

The interesting part is what happens to the catalog over time. Each biography commissioned through the pipeline produces deviations. Darwin's deviations seed the catalog. Franklin's add to it. If the LLM writes `significance: high` for Darwin alone, that's noise — maybe a Darwin-specific artifact. If it writes `significance` for Darwin AND Franklin AND Frida, across different eras and domains and source material, that's the LLM telling you the schema is missing something about how minds categorize experiences.

Cross-subject patterns are schema evolution signals. Known patterns get mechanical fix scripts — `catalyst_for` maps to `relates:`, `emotional_weight` merges into `felt:`, `significance` gets dropped. Novel deviations go to a fresh-context review that either writes a new fix script or proposes a schema change.

The schema converges toward what LLMs naturally want to express about minds. Early subjects are expensive in deviations; later subjects benefit from accumulated fix scripts. The deviation rate drops as the schema learns.

This is the same generate → inspect → remediate pattern the pipeline already uses for content quality. The format compliance problem isn't special — it's just another quality dimension where mechanical detection feeds LLM-assisted resolution.

## What it looks like from here

The design has been pressure-tested. The format gaps are filled — themes, supersession, pipeline status tracking, convergence criteria. The schema enforcement architecture means format stability isn't a constraint we enforce on the LLM; it's a signal we learn from it.

The implementation path is ten issues deep, ordered by dependency: data model first, then parser, then compiler, then the new components. The first item — adding `layer` and `supersededBy` fields to `BiomlBlock` — is small enough to pick up cold. The last — the Seed Restructure phase — ties everything together.

The pipeline has been thrashing for a while. I think this is the design that sticks.
