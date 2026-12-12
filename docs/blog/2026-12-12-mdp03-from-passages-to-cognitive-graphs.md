---
layout: post
title: "From Passages to Cognitive Graphs"
date: 2026-12-12
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [generation-pipeline, knowledge-enrichment, mindmap, extraction, cognitive-graph]
---

# From Passages to Cognitive Graphs

The Python extraction pipeline was always a prototype. It got us through the first Darwin run and proved the architecture worked, but it lived outside the JVM, couldn't share the entity tokeniser or the consolidation phases, and every improvement meant maintaining two codebases. The generation pipeline replaces it entirely with Java, and the design turns out to be cleaner than the prototype ever was.

## Two passes, one graph

The pipeline takes raw text passages and produces a populated cognitive graph in two passes. Pass 1 is incremental: for each passage, scan an Aho-Corasick surface-form trie for known entities, run Jaro-Winkler fuzzy matching against graph nodes for unmatched proper nouns, track co-occurrence across a sliding window, then hand the enriched `AnnotatedPassage` to `MindMapExtractor` for LLM-backed entity and relationship extraction. The trie rebuilds after every passage so entities extracted from passage 3 are findable in passage 4.

Pass 2 is gestation — the same consolidation phases that run in the cognitive pipeline. Retokenisation, experience consolidation, merge detection, contradiction resolution, behavioural synthesis, goal resolution. The graph that comes out of Pass 1 has early-passage blind spots where entities hadn't been seen yet. Gestation repairs those gaps.

![Generation pipeline two-pass architecture](images/generation-pipeline-flow.svg)

## The annotator is the bridge

`PassageEntityAnnotator` is a pure function — no CDI, no LLM, no state. It composes three signals into an `AnnotatedPassage`: trie matches (exact hits with offsets), Jaro-Winkler candidates (fuzzy matches above 0.80 similarity), and co-occurrence entity names from recent passages. The extractor's LLM call receives all three, so it disambiguates rather than discovers. When the graph already has "HMS Beagle" and the passage mentions "Beagle", the LLM knows it's the same ship — it doesn't need to guess.

One subtlety caught during review: the original implementation searched all 500 graph nodes inside the proper-noun loop, re-querying per match. With 8 proper nouns in a passage, that's 8 identical store queries. We hoisted it outside the loop. The co-occurrence window was also passing raw node UUIDs to the LLM instead of entity names — the LLM was receiving `a1b2c3d4` instead of "Charles Darwin". Both were genuine bugs, not premature optimisation.

## Knowledge enrichment fills the gaps

The generation pipeline creates the graph. But well-known subjects like Darwin have information the source text never mentions — birth dates, institutional affiliations, the names of siblings. The `KnowledgeEnrichmentPhase` uses `InformationGapDetector` to find nodes with partial knowledge, then asks an LLM to fill in what it knows. It groups gap-nodes by subgraph type, includes the type schema so the LLM knows which fields are expected, and lists the actual missing field names — not just a count.

The interesting constraint: everything the LLM adds gets `ConfidenceOrigin.INFERRED`, never `STATED`. The extraction prompt says to use INFERRED, and a `forceInferred()` safety net rewrites any STATED confidence before the results hit the graph. Provenance tracking (`source=llm-enrichment`) marks every node the phase touches, so downstream consumers can distinguish corpus-sourced knowledge from LLM-inferred knowledge. The distinction matters — an LLM confidently stating Darwin's birth year is different from a source document saying it.

## What it opens up

The generation pipeline and the enrichment phase together close the loop I've been thinking about since the epic started: text in, cognitive graph out, with quality gates at every stage. The next piece is `ConfidenceCalibrationPhase` — normalising confidence scores across the graph so that a node with three corroborating sources reads differently from one with a single LLM inference. The confidence model is the substrate that everything downstream depends on: behavioural synthesis, goal prioritisation, contradiction resolution all weight their decisions by confidence. Getting it right here propagates everywhere.
