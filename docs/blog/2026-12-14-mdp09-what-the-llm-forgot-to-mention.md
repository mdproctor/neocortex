---
layout: post
title: "What the LLM Forgot to Mention"
date: 2026-12-14
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [generation-pipeline, entity-first, llm-completeness, knowledge-graph, literature-review]
series: issue-1388-entity-first-generation
---

# What the LLM Forgot to Mention

The generation pipeline writes a biography, then extracts entities from it. This is backwards. The extraction step re-discovers entities the authoring step already knew — and it misses half of them. The question that started this session: what if we enumerate the entities first, then write prose that covers them?

## The inventory spike

I asked the LLM a different question. Not "write a biography of Darwin" but "list every entity associated with Darwin — every person, place, event, concept, goal, organisation. Be exhaustive."

One LLM call. No biography text. Pure enumeration.

It produced 274 entities with 336 relationships. The existing extraction pipeline — 53 LLM calls processing 26 passages of biography text — found 137 entities. The inventory found 95 people; the biography names about 30. Joseph Parslow, Darwin's butler for 30 years. Syms Covington, his daily companion through the most transformative five years of his life. Fanny Owen, the early romantic disappointment most scientific biographies skip. Jemmy Button, York Minster, Fuegia Basket — the Fuegians. All 10 Darwin children by name.

These aren't obscure trivia. They're psychologically significant relationships the biography author — the LLM writing prose — didn't think to include.

![Current pipeline vs entity-first pipeline](images/inventory-vs-extraction.svg)

## Why the comparison is unfair (and why it matters anyway)

The 274 vs 137 comparison is apples to oranges. The inventory draws from world knowledge — everything the LLM knows about Darwin, unconstrained. The extraction finds entities in a specific text — it can only discover what the biography author chose to write about. Of course the inventory finds more.

But that asymmetry IS the point. The gap between what the LLM knows and what it chooses to include in prose is the coverage deficit. The biography is the bottleneck. The extraction pipeline downstream can only find what the author put in — and the author, writing narrative prose, satisfices. The prose feels complete. It tells a coherent story. But it silently drops sixty people Darwin interacted with because they don't serve the narrative flow.

## The noise problem

More entities isn't automatically better. An audit of the 274 entities found 7 that are pure noise — Gregor Mendel (Darwin almost certainly never read him), Karl Marx (a polite acknowledgment of a received book, no psychological impact), Nora Barlow (born three years after Darwin's death). That's a 97.4% signal rate, which is good. But another 52 entities are contextual rather than psychologically significant — Beagle ports of call Darwin barely remembers, organisations he was passively a member of.

The harder question: does over-inclusion create noise in the cognitive model? A statue named after Darwin in some town has no impact on his personality. A respected biographer's analysis of his motivations — even published decades after his death — could provide real insight into his beliefs and patterns. The filtering criteria need to be: does this entity have causal impact on the subject's inner life? And separately: is this an authoritative retrospective source that provides insight into how they thought and felt?

Those criteria sounded right until I had them challenged.

## What the literature says

I went looking for prior work on getting LLMs to produce exhaustive, structured output. The specific combination — entity inventory as a coverage checklist for biography authoring — doesn't exist in the literature. But the component techniques are well-studied.

**What works:**

Dimension splitting — separate LLM calls for entities and relationships — improved extraction recall from 70% to 95% in one study. The intuition: asking for one thing at a time lets the LLM focus. This is what we already do with the multi-pass extraction, and it's what the inventory takes to its extreme — pure enumeration, zero narrative burden.

Iterative discovery loops — multi-pass pipelines where later passes catch what earlier ones missed — increased entity counts by 51.7% and relation coverage from 41.3% to 74.3% in an ontology-driven construction pipeline. Each pass uses competency questions as coverage targets; the loop terminates when improvement falls below a threshold.

Multi-run union — running the same prompt multiple times and taking the union — works because LLM output is stochastic. What one run skips, another catches.

**What doesn't work:**

Intrinsic self-correction. Asking an LLM "review your output — what did you miss?" does not reliably improve completeness. A critical survey in TACL 2024 found that no prior work demonstrates successful self-correction from prompted LLMs alone on knowledge tasks. The bottleneck is feedback quality — the LLM can't reliably identify its own gaps without external verification. Code execution, search engines, structured validators — those provide real feedback. "Look harder" does not.

But there's a different question that does work: "what did you deliberately exclude and why?" That's not self-correction — it's self-reporting. The LLM isn't trying to find its own blind spots; it's declaring the scope decisions it already made. The existing AAJ pipeline does exactly this: the Author produces an omissions manifest alongside the biography, recording what was intentionally left out with reasons and affected dimensions. The Judge can then challenge the rationale. For the inventory, the same applies — ask the LLM to declare what it considered but excluded. The exclusion manifest is auditable provenance. The gap between "deliberately omitted" and "never considered" is where the real blind spots live — and that gap is what the Adversary, or the entity inventory, is for.

![What the literature says works and doesn't](images/failure-modes-techniques.svg)

## What the challenges found

I launched four independent agents — clean context, no knowledge of my conclusions — each tasked with stress-testing one hypothesis. None survived intact.

**The filtering criteria were wrong.** "Lived experience" as the inclusion test conflates interaction mode with causal significance. Darwin never met Lamarck, but Lamarck's transmutation theory was a persistent cognitive object — Darwin argued against it, defined himself relative to it, felt anxiety about being confused with it. That IS psychological causation. The revised test: was this entity causally active in the subject's psychological processes? That captures indirect influence through reading, cultural absorption, and even absence — Annie Darwin shaped her father's theology for decades after her death.

**"Entities first" is not proven.** The ordering challenge argued that chronological context aids entity recall — when you prompt "1831-1836, voyage," it triggers recall of FitzRoy, Jemmy Button, specific ports. Flat enumeration hits a ceiling; contextual cueing extends it. The prediction: entities-first finds more concepts and institutions (categorical thinking), chronology-first finds more people and places (contextual cueing). The failure modes are complementary. Run both and merge.

**Template accumulation is a noise ratchet.** I'd proposed a template library that grows across subjects — categories discovered during Darwin carry forward to help with Napoleon and Frida. The challenge: after 50 subjects you have hundreds of categories, 80% irrelevant for any given subject. Darwin's "expedition crew" doesn't help with Kahlo. The per-subject utility is flat or declining. The useful abstraction is dimension headings (people, places, events, works) — universal categories, not domain-specific templates.

**The three-pass structure isn't justified.** The proposed pipeline — unstructured inventory, then template classification, then template validation — can be collapsed into a single structured pass with dimension headings plus an open tail, followed by one adversarial gap-check. Two calls, not three.

## What survived

The core insight holds: separating enumeration from narration lets the LLM be more exhaustive at each. The inventory as a coverage checklist — where any entity not found is a measurable gap — is a genuinely useful tool. The 274-entity inventory, even with noise, surfaces people and relationships the biography silently drops.

What changed is the architecture around it. Instead of a rigid entity-first pipeline with an evolving template library, the evidence points toward:

1. Run both entity-focused and chronology-focused inventories independently — their failure modes don't overlap
2. Merge and deduplicate mechanically
3. Filter by psychological causation, not by interaction mode
4. Use the inventory as a coverage checklist for biography authoring — diff inventory against prose to find what's missing
5. Use dimension headings (universal) not domain-specific templates (noise ratchet)

The chronological index — a structured outline of the subject's life with entity assignments per period — is the natural bridge. It says: in this period of Darwin's life, these entities should appear. If the biography passage about Cambridge doesn't mention Henslow, the inventory flags it as a gap. That's the mechanical coverage verification the current pipeline doesn't have.

The filtering criteria need more work. "Psychological causation" is the right test but it's hard to operationalise — an LLM still has to decide whether Lamarck's ideas were causally active in Darwin's psychology, and that's a judgment call. Authoritative retrospective sources add another dimension: a serious biography published posthumously can provide insight the subject never articulated. These aren't graph entities — they're evidence for enrichment. But the boundary between "entity that influenced the subject" and "source that explains the subject" is blurry. Darwin's autobiography is both.

## Where external feedback actually comes from

The literature says self-correction needs external feedback to work. The question is: what external feedback do we actually have in an automated pipeline?

The answer turned out to be the LLM's own confidence. If the inventory records per-entity confidence — STATED for things the LLM is certain about, INFERRED for things it believes, SPECULATED for things it's unsure of — then confidence becomes the trigger for external verification. High-confidence entities proceed directly. Low-confidence entities get a web search to verify or reject. Omissions flagged "insufficient knowledge" get a web search to resolve.

This is the ODKE+ pattern: gap detection → evidence retrieval → grounding. But the gap detector isn't a separate system scanning the graph — it's the LLM reporting its own uncertainty in the same call that produces the inventory. The inventory prompt now also asks for aliases (every name, nickname, title) and an omissions manifest — what was deliberately excluded and why. The omissions are provenance, not self-correction. They declare scope decisions rather than trying to find blind spots.

None of this is validated. Every claim here is a hypothesis that needs empirical testing — run the pipeline, compare the resulting graph, see whether the cognitive model is actually better. The spike showed the inventory finds more. The next question is whether more is better.
