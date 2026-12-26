---
layout: post
title: "What You Don't Ask For, You Don't Get"
date: 2026-12-26
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [bioml, generation, pipeline, cognitive-modelling]
---

# What You Don't Ask For, You Don't Get

BioML already had schema support for `@wound`, `@tension`, `@drive`, and `@muse` blocks. The parser handled them. The compiler stored them as reflection memories. The cognitive pipeline could retrieve them. But the generation prompt never asked for them — so the LLM never produced them.

The fix was embarrassingly simple: add items 8–11 to the system prompt's "What to produce" list, with descriptions of what each type captures. Wounds are formative injuries that shape psychology. Tensions are unresolved internal conflicts. Drives are deep motivational currents. Muses are sources of sustained inspiration. Each gets a description, manifests-in references, related entities, and a psych block.

![BioML generation layers — before and after](images/2026-12-26-generation-layers.svg)

The prompt change also revealed a gap in the compiler test suite. `BiomlCompiler.compileTheme()` had been silently working since it was written — no test had ever verified that wound, tension, drive, or muse blocks actually compiled to reflection memories with correct kind attributes. We added two tests: one verifying all four theme types produce correctly-tagged reflection memories, another verifying that psych sub-blocks on themes produce additional mood and mechanism memories. Both passed immediately against the existing compiler code, which is exactly the point — the machinery was there, untested, waiting for the prompt to start feeding it.

## The Parametric Recall Problem

The bigger issue is upstream of the prompt. When the generation pipeline asks an LLM to produce an entity inventory or write BioML content, it relies entirely on parametric recall — what the model learned during training. This systematically over-represents public achievements, famous relationships, and institutional affiliations. It under-represents private doubts, failed relationships, abandoned ideas, and relationships with non-famous people. For well-documented subjects like Darwin, the coverage is decent. For lesser-known subjects, it's thin enough to be a problem.

We added source text injection to both generators. `EntityFirstGenerator.generateInventory()` and `BiomlGenerator.generateBioml()` each gained an overload accepting `List<Passage>`. When passages are provided, they're appended to the user prompt with guidance to focus on entities and dimensions that parametric recall tends to miss. When no passages are available, the existing no-argument methods delegate with an empty list — behaviour preserved exactly.

The injection framing matters. We don't tell the LLM "here are passages to summarise." We tell it these passages exist to supplement what its own recall misses — especially lesser-known associates, private relationships, and internal conflicts. The LLM still brings its full knowledge; the passages cover the gaps.

## The Mode Separation Spike

The third piece was a spike for the mode-separation architecture. The current pipeline makes one large BioML generation call per life period — the LLM spreads its attention budget across dozens of events, goals, and relationships. The hypothesis: a targeted brief for one situation, handed to a fresh call with no prior context, would produce richer psychological annotations because the model's full attention budget goes to that single event.

We built the infrastructure to test this. `SituationBrief` captures the golden brief pattern — who each participant is to the subject, what happened, and the emotional context. `SituationBriefAssembler` builds a brief from compiled BioML data for a specific event, resolving entity names, pulling relationship context, and collecting relevant beliefs and themes. The spike test generates the Darwin-FitzRoy slavery confrontation both ways and counts psych annotations, participants, and mechanisms.

The spike needs an LLM call to actually run. The interesting design question it sets up: if brief-assembled calls produce richer content per situation, the pipeline architecture shifts from "one call per period" to "orchestrator assembles N briefs from compiled data, dispatches N fresh calls, merges results." The brief is code-assembled — no LLM needed to build it, since the entity inventory and BioML data are already compiled. The LLM's job becomes focused generation rather than recall-plus-generation.

That question waits on a run with model access. The infrastructure is ready.
