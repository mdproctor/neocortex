---
layout: post
title: "What the Gap Detector Was Actually Measuring"
date: 2026-12-13
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [cognition, quality, gap-detection, psyche, naming]
series: issue-1380-pipeline-fitness-audit
---

# What the Gap Detector Was Actually Measuring

We ran Darwin through the full Java gestation pipeline — all eighteen consolidation phases, three passes, including the LLM-dependent enrichment and remediation phases wired to Anthropic Vertex. Orphan ratio dropped from 51% to 33%. Singleton contradictions went from one to zero. 504 behavioral attractors crystallised. The pipeline works.

But the gap intensity metric went the wrong way: 25% pre-gestation to 70% post. That looked like the pipeline was making the graph worse. It wasn't.

## The measurement artifact

The `InformationGapDetector` applies Loewenstein's information-gap theory — curiosity arises when you know something about a thing but not everything. It scores every node using entropy of its structural completeness multiplied by a salience weight derived from connectivity. High connectivity × partial knowledge = high gap intensity. Sounds right.

The problem: it was scoring every node the same way, regardless of what kind of node it was. Behavioral attractors, cognitive schemas, graduated experiences — all synthesis outputs — were being measured against the same expectations as imported biographical entities. A behavioral attractor that represents "Darwin's tendency toward methodical observation" doesn't have knowledge gaps. It *is* what it is. It was synthesised from patterns in the memory store. There's nothing missing.

The fix was to invert the approach: instead of maintaining a blocklist of synthesis types, define an allowlist of entity types that have meaningful gap expectations — PERSON, PROJECT, CONCEPT, GOAL, ACTIVITY, PLACE, ORGANISATION. Everything else gets excluded. With that change, mean gap intensity went from 25% to 43%, with zero high-intensity gaps above 0.5. The metric now measures what it should: real gaps in real-world knowledge, not the absence of properties on abstract patterns.

![Gap detector entity-type filtering](images/2026-12-13-gap-detector-filtering.svg)

## Naming the runtime brain

A question surfaced that had been dodged: what do you call the runtime instance after gestation? The vocabulary has been consistent in the neuroscience register — engram for input, inception for the pipeline, connectome for the portable snapshot — but the live thing had no name. `CognitiveWorld` was what the code used. It sounded like an RPG.

I tried several. "Mind" overclaims — we're not building minds. "Brain" is honest about being machinery but too casual. "Cortex" mirrors the repo name but names the organ, not what it produces. "Psyche" landed — the totality of a cognitive agent's mental life: personality, memories, knowledge, drives, mood, goals. Not claiming consciousness, not pretending to be infrastructure.

The vocabulary chain is now: engram → inception → connectome → psyche. The connectome is how you save the psyche. The engram is what seeds it. And the cerebrum is the structural substrate within the psyche — the knowledge graph wiring that the entity-type allowlist in the gap detector now cleanly delineates.

## The polishing loop

The more interesting discovery was about convergence. The gestation pipeline enriches the graph, but the original engram is read-only — improvements stay in the stores. If you export the enriched entity nodes back as an engram-v2, you have a richer starting point for the next cycle. Each cycle polishes a bit more. Eventually the deltas shrink below a threshold and it settles into consensus.

Two constraints make this non-trivial. LLM non-determinism means you can never reach strict idempotency — each cycle will produce slightly different synthesis. And the concern pipeline creates a thrashing risk: synthesis creates a node, inspection flags it as noise, concern application removes it, next cycle synthesis recreates it. The concern registry needs to serve as hysteresis — synthesis phases consulting removal history before recreating what was deliberately removed.

The entity-type distinction is load-bearing here. The entity layer (biographical knowledge) is the stable core that converges. The synthesis layer (behavioral attractors, cognitive schemas) is volatile — stripped between cycles and re-derived from the richer entity base. By separating these concerns, LLM non-determinism only affects one cycle's synthesis at a time, while the entity knowledge ratchets forward.

This is what the pipeline cycle vision from #1370 was reaching for. Not a linear pipeline with a beginning and end, but a loop that converges.
