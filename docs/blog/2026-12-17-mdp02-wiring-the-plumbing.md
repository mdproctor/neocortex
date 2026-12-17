---
layout: post
title: "Wiring the Plumbing"
date: 2026-12-17
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [bioml, data-model, parser, compiler, generation-pipeline]
series: issue-1388-entity-first-generation
---

# Wiring the Plumbing

Continued from [The Schema Learns](2026-12-17-mdp01-the-schema-learns.md).

The adversarial review found gaps between decisions — supersession syntax that didn't exist, theme blocks the parser silently dropped, convergence detection that couldn't work because nothing produced the data it needed. Ten implementation issues came out of that review. This session implements the first seven: the data model foundation that everything else builds on.

## BlockMeta and the supersession model

The central design question was where to put layer and supersession metadata. Every block that can be addressed by a block-id (`type:name`) needs to carry three things: which pipeline layer produced it, what superseded it (if anything), and what it replaces (if it's a consolidated version).

Three fields on five record types would have made every constructor unwieldy. A `BlockMeta` record keeps it clean — one additional component per record, with a static `NONE` for blocks that don't participate in supersession. Sub-blocks (Participant, Psych, Computed, Relationship) never carry metadata; they inherit a default `meta()` through the sealed interface.

```java
default BlockMeta meta() { return BlockMeta.NONE; }

record BlockMeta(Integer layer, String supersededBy, List<String> replaces) {
    static final BlockMeta NONE = new BlockMeta(null, null, List.of());
}
```

The interface default means any code that asks `block.meta()` gets a safe answer regardless of block type. The compiler checks `meta().supersededBy() != null` and skips — superseded content exists in the document for provenance but produces nothing in the connectome.

![BioML data model before and after](images/2026-12-17-bioml-data-model-layers.svg)

## Theme blocks and the convergence fix

The parser was silently eating `@theme` blocks. The else branch in `parseDocument()` called `ctx.next()` on anything it didn't recognise — which included every theme-class marker the LLM would produce in cycles 1-2. The convergence detector counts theme blocks across consecutive layers. Zero theme blocks (because the parser dropped them) looks identical to genuine convergence — the pipeline exits after one discovery cycle regardless of output quality.

The fix follows the existing `Cognitive` pattern: one `Theme` record with a `kind` field distinguishing `@theme`, `@wound`, `@tension`, `@drive`, and `@muse`. The else branch now logs a warning for genuinely unknown markers instead of swallowing them. The convergence detector will get real data to work with.

## parseMultiLine — a one-line fix with a subtle cause

`parseMultiLine` terminated on any line matching `KNOWN_KEYS` regardless of indentation depth. Prose containing "source: the autobiography records his fury" would truncate at "source:" because it's a known key. But the `KNOWN_KEYS` check was redundant — the while loop already requires `indent >= contentIndent`, which means only continuation-depth lines enter the loop. Sibling keys at the block's own indent level exit naturally via the indent check. Removing the `isKeyValue` guard was the entire fix. The dead `KNOWN_KEYS` set and `isKeyValue` method went with it.

## Phantom entities and the typo problem

`resolveEntityNode()` was creating new PERSON-subgraph nodes when entity references couldn't be resolved — a typo like "darwen" instead of "darwin" silently manufactured a phantom entity in the connectome. Now it logs a warning and returns null; callers skip edge creation for unresolved references. The test fixture needed a declared `@entity darwin` to make relationship edges resolve properly — exposing that the original fixture was itself depending on phantom creation.

## What this opens up

The remaining three issues in the queue — `BiomlSchemaValidator`, duplicate detection, and Seed Restructure — are the components that make the pipeline self-correcting. Schema validation strips unknown fields mechanically and catalogs deviations for schema evolution. Duplicate detection finds timeline/entity overlap across overlapping BioML scopes. Seed Restructure merges them, writing the supersession anchors that this session's data model now supports.

The plumbing is in. The interesting work starts next.
