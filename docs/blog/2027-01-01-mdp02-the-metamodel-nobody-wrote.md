---
layout: post
title: "The Metamodel Nobody Wrote"
date: 2027-01-01
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [bioml, metamodel, narrative-identity, mcadams, conway, literature, design]
series: issue-1545-bioml-metamodel-overhaul
---

# The Metamodel Nobody Wrote

BioML started as a practical fix: stop encoding knowledge into prose and then decoding it back into structured data. Two lossy steps where one deterministic one would do. The format works — it compiles to a connectome, it diffs, it reviews, it converges through gestation cycles.

But what is it, exactly? We'd never checked whether the structure we arrived at had precedent — whether event ontologies or narrative psychology or agent memory architectures had already formalised what BioML does. The answer matters for two reasons: publishability and completeness. If someone has already done this, we need to cite them. If nobody has, we need to know why, and whether we're missing something they found.

Nobody has. Not the combination, anyway.

## The landscape

I went looking across event ontologies, autobiographical memory models, narrative identity psychology, and agent memory architectures. The closest neighbours each cover a slice:

![Literature landscape — BioML sits at the intersection of temporal structure and psychological depth](images/bioml-literature-landscape.svg)

**CIDOC-CRM** has the richest temporal hierarchy in event ontology — `Period → Event` with participant roles. Bio CRM extends it for biographical data. But it has no inner life. No felt states, no psychological mechanisms, no characteristic adaptations. It models what happened to cultural artefacts, not what people experienced.

**Conway and Pleydell-Pearce** (2000) gave us the three-level autobiographical memory hierarchy: lifetime periods → general events → event-specific knowledge. This maps directly to BioML's `@period → @event → psych` nesting — and it's empirically grounded in how humans actually organise autobiographical memory. But Conway's model is a retrieval architecture, not a content model. It says nothing about what memories contain.

**McAdams** is the richest vein. His narrative identity model (1993, 2001, 2006) classifies life episodes into high-points, low-points, and turning-points. It scores events on agency themes (self-mastery, empowerment) and communion themes (love, belonging). It tracks redemption sequences — where suffering leads to growth — and contamination sequences, where good collapses into bad. It has imagoes — idealised self-characters like "the scientist" or "the survivor." All psychologically deep, all empirically studied with published coding manuals. But none of it is computational. McAdams' "schema" is interview questions and qualitative coding dimensions. There's no formal metamodel, no compilation step, no structured representation.

**Hindsight** (2025) is the closest thing to BioML's ambition in the agent memory space. Four networks: facts, experiences, summaries, and an opinion network with confidence scores. It has personality conditioning. But the temporal model is flat — no period→event hierarchy, no developmental stages. And there are no psychological observations on events.

**Kumiho** (2026) has the most interesting single idea: prospective indexing. At write time, generate hypothetical future scenarios where the memory would be relevant, and index those alongside the memory. The cue-trigger semantic gap — where a query looks nothing like the stored memory — is a real retrieval problem. Also: formal AGM belief revision, which CaseHub's `supersededBy` approximates but doesn't formalise.

## What BioML combines that nothing else does

The gap is the combination. Hierarchical temporal structure (CIDOC-CRM territory) plus psychological observations on events (McAdams territory) plus characteristic adaptations distinct from events, with temporal scope but no temporal moment (nobody's territory) plus a computed appraisal overlay that compiles to a runtime connectome (nobody has done this at all).

That last point is the real novelty. Event ontologies are static knowledge graphs. Narrative identity is qualitative coding. Agent memory systems *are* the runtime. BioML is a versioned, diffable, reviewable document format that *compiles* to a runtime cognitive architecture. The calibration loop — measuring divergence between a recompiled connectome and one that lived — is a research contribution in itself.

## Three kinds of content, three temporal semantics

The literature clarified something I'd been circling around: BioML contains three fundamentally different kinds of content, and they have different relationships to time.

![Three kinds of biographical content with their temporal semantics](images/bioml-memory-hierarchy.svg)

**Events** — episodes and the psychological observations attached to them. These have temporal *moments*. "Darwin felt ecstatic wonder" is about the Bahia landing on 29 February 1832. The psych block inherits its date from the enclosing event, which inherits from its enclosing period. Conway's hierarchy at work.

**Characteristic adaptations** — goals, beliefs, fears, coping strategies (McAdams Level 2). In BioML these are `@cognitive` blocks. They have temporal *scope*, not temporal *moment*. "Slavery is a moral abomination" was held from childhood through death. "Establish myself as a serious geologist" persisted across the Beagle years. Forcing a date on an adaptation implies event semantics on non-event content — the absence of a date is itself the correct signal. Imagoes (Level 3 self-characters) are also `@cognitive` blocks and share this temporal behaviour.

**Thematic lines** — cross-cutting narrative patterns that manifest across events and periods. Agency, communion, redemption sequences. These aren't bound to any one event; they're patterns a reader sees across the whole life story. McAdams' Level 3.

This distinction — events get dates, adaptations don't, thematic lines span — was what the initial canonical attribute work (the issue that started this) was getting wrong. Every memory was going to get a `period` attribute. After the literature review, adaptations and thematic lines correctly have none.

## Classify at the right stage

The biggest design decision came from putting the review findings together with the pipeline philosophy.

![Classification responsibilities across pipeline stages](images/classify-at-right-stage.svg)

I'd initially planned to have the authoring LLM classify McAdams dimensions — tag each event with its narrative role, score agency and communion themes, identify redemption sequences. An adversarial review challenged this from multiple angles: McAdams' coding system was designed for trained human coders, not LLMs. Narrative sequences are sequence properties, not event properties — a single event with a positive outcome isn't redemption; redemption requires prior suffering in the sequence. And the authoring LLM should be focused on producing rich psychological content, not doing categorical tagging.

The principle that emerged: **classify at the stage that can see what it needs.**

The **compiler** classifies what the document structure already encodes — event-type from block type, period from hierarchy, entities from `relates` and `participants`, developmental-period from birth year and date. This is deterministic and fast.

The **consolidation phase** classifies what requires judgment and context — narrative significance, thematic dimensions, valence arcs across event sequences. It can see the whole life story. It can be measured for reliability. And it applies uniformly across both authored biographical memories and live agent memories.

The **authoring LLM** classifies nothing. It produces rich content. The less structural overhead it carries, the better the psychology.

## What we borrowed, what we invented

The full provenance is in `docs/research/2027-01-01-bioml-metamodel-literature.md`, but the short version:

**Borrowed:** Conway's three-level hierarchy (the structural skeleton). McAdams' nuclear episode taxonomy, agency/communion themes, redemption/contamination sequences, imagoes, generativity scripts (the classification vocabulary). CIDOC-CRM's temporal hierarchy pattern (independent convergence — we arrived at the same structure for the same reasons).

**Invented:** Psych blocks as structured observations on events (felt states, mechanisms, triggers, patterns — nobody does this computationally). Adaptation temporal scope via structural nesting (a cognitive that contains periods). Compilation from a biographical document to a runtime connectome. The "classify at the right stage" principle itself.

The vocabulary is defined. The attribute keys exist. The serialiser maps them. The compiler will emit the structural classifications. The McAdams classifications wait for a consolidation phase that can see event sequences in context — that's the follow-on.

What makes this work is that every classification axis we pre-compute is a semantic index the LLM doesn't have to re-derive during gestation. The richer the index, the more precise the reasoning. A memory tagged as a turning-point with empowerment themes and a redemption sequence tells the consolidation phases exactly what they're looking at — without reading the prose to figure it out.
