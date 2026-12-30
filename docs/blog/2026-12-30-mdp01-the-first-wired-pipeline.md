---
layout: post
title: "The First Wired Pipeline"
date: 2026-12-30
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [biographical-pipeline, orchestrator, bioml, generation]
---

# The First Wired Pipeline

The biographical pipeline has five stages — Inventory, Authoring, Extraction,
Gestation, Assembly — and until today none of them were connected in production
code. The orchestrated BioML generator existed, fully tested, producing richer
output than the monolithic path. The extraction pipeline existed, consuming
passages and populating the mind map. But nothing called one and fed the result
to the other.

The class name was the first thing that tripped us up. `GenerationPipeline`
sounds like it generates something. It doesn't — it's the Extraction stage,
taking authored prose and pulling structured data out of it via LLM calls. The
Authoring stage, where BioML text is actually generated, was `OrchestratedBiomlGenerator`,
sitting in a different package with zero production callers.

The wiring itself was straightforward once the architecture was clear. A new
constructor accepts an `OrchestratedBiomlGenerator`. A new `generate()` overload
takes the authoring inputs — inventory JSON, period specs, source passages — and
chains three steps: the orchestrator generates BioML text, `BiomlParser` parses
it into a structured document, and `BiomlCompiler` compiles that document into
mind map nodes, edges, and memories. No LLM needed for extraction — the
orchestrator already produces structured BioML, and the compiler handles it
mechanically.

![Pipeline wiring before and after](images/2026-12-30-pipeline-wiring.svg)

The existing extraction path — raw passages in, `MindMapExtractor` out — stays
unchanged. The two paths serve different purposes: the orchestrator path generates
and compiles structured biographical content, while the extractor path pulls
entities from unstructured prose. Same class, different entry points, no
interference.

What this opens up is the first end-to-end biographical run that doesn't depend
on static `.bioml` files sitting on disk. Feed it an inventory and source
passages, and it generates, parses, compiles, and optionally gestates — all in
one call. The static-file path that `DarwinJavaPipelineTest` uses still works
and still matters for regression, but it's no longer the only way to populate
a biography.
