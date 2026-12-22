---
layout: post
title: "The Compiler That Forgot to Remember"
date: 2026-12-22
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [bioml, generation-pipeline, memory-extraction, engram]
series: issue-1415-regen-darwin-baseline
---

# The Compiler That Forgot to Remember

The Java generation pipeline was supposed to replace the Python extraction pipeline. More structured source material, explicit entity references, psychometric annotations — everything the Python prose extraction had to guess at, the BioML format specifies directly.

So when I ran the full pipeline end-to-end and got 57 memories versus the Python baseline of 438, something was clearly wrong.

## The Blind Spot

The BiomlCompiler had been written to handle events with participants. Each `@event` block with a `@participant` produces one experience memory — the event description plus the participant's felt emotions and mechanisms. That worked correctly and covered the simplest case.

But BioML captures far more than events. A Darwin BioML file contains period descriptions spanning years of formative experience, psych blocks with felt states, behavioural patterns, psychological mechanisms, and triggers. It has cognitive entries — beliefs, goals, fears, relationships — each with structured content. And themes: wounds, tensions, drives that shaped a character's inner life.

None of that was being turned into memories.

The compiler processed all of it — creating nodes, applying PAD values, linking edges. The *knowledge graph* was correct. But the *memory store* only received content from one extraction path: event participants. Everything else was structurally present in the graph but invisible to consolidation, which works from memories.

![BioML content to memory domain mapping](images/bioml-memory-extraction.svg)

## The Fix

Each BioML content type maps to a specific memory domain. Period descriptions become experience memories. Felt states become mood memories. Patterns, mechanisms, and triggers become reflection memories. Behavioural observations become experience memories. Cognitive entries route to reflection or relationship depending on their kind. Themes produce reflection memories with their psych blocks generating mood entries.

The result: 57 → 377 memories from the same two BioML files. A 6.6× improvement from wiring that was already half-built.

## What Else Surfaced

Running the full pipeline — inventory compilation, BioML compilation, engram serialization, import, gestation — exposed three more issues.

The `EngramSerializer` was writing `"type"` as the JSON key for node subgraph types. The importer reads `"subgraph_type"`. Every node that round-tripped through the serializer lost its type and arrived as "concept." A one-character fix that had been silently corrupting data since the serializer was written.

The `BiomlParser` was rejecting BioML files with multiple `@relationship` blocks sharing the same holder. Darwin's file has five relationship blocks all starting with `@relationship charles-darwin` — one for each major relationship (FitzRoy, Henslow, Hooker, etc.). The duplicate-ID check was treating the holder as the block identity. Relationships are naturally many-from-one; the check was wrong.

Code review caught two more: the parser was conflating `role:` and `description:` into the same Period field, so "second lieutenant, HMS Beagle" was being stored as an experience memory. And entity sub-period events were silently dropped because the event compilation didn't recurse into sub-periods.

## The Gap That Remains

Even with 377 memories from the Java pipeline, the gestation results don't match the Python baseline. The inventory gives 330 entities (versus Python's 208 — better coverage), but the BioML files only cover the Beagle period. The Python pipeline extracted from 26 passages spanning Darwin's entire life.

The harder problem is entity reference coverage. The Python engram's prose naturally embeds canonical names — "Darwin challenged FitzRoy over slavery" — which the entity tokenisation trie can match. The BioML compiler's memory text uses entity IDs in structured references, not canonical names. Entity coverage is 6% versus the Python baseline's 24%.

Three things block parity, all compiler issues:

1. **Entity dedup** — the inventory and BioML compilation create duplicate nodes for the same entities. Merge-detection finds ten near-duplicates per gestation pass and never settles. Convergence fails.
2. **Entity reference rendering** — the BioML format *has* the canonical names, the compiler just doesn't render them into memory text. It writes entity IDs where it should write "Darwin challenged FitzRoy."
3. **Personality profile** — the Python pipeline derived OCEAN, MBTI, disposition axes, and AMPD facets from the biography. The Java pipeline has no equivalent. Without a personality profile, CAPS never initialises and personality-dependent gestation phases produce nothing.
