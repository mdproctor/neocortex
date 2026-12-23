---
layout: post
title: "Aliases With No Audience"
date: 2026-12-23
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [gestation, entity-resolution, alias, retokenisation, consolidation, wiring]
---

# Aliases With No Audience

Back in [The Alias Bridge](2026-12-12-mdp01-the-alias-bridge.md) we added alias registration for person-type nodes and wired it into merge detection. "Charles Robert Darwin" gets aliases "Darwin" and "Charles Darwin", MergeDetectionPhase uses those to find duplicates across prefix buckets. It worked well for dedup. What I hadn't checked was whether anything else in the pipeline actually consumed those aliases.

It didn't.

## Four Dead Ends

An audit of every phase that does entity name resolution turned up four gaps. `RetokenisationPhase` builds a `SurfaceFormTrie` for entity tokenisation in memory text — the mechanism that turns plain "Darwin" into `{{person-1:full:Darwin}}` so downstream phases know it's an entity reference. The trie is built from `EntityIdentity.surfaceForms()`, which already has an aliases parameter. The phase was passing `Set.of()`. Every alias registered since the merge detection work was invisible to the tokeniser.

`ExperienceConsolidationPhase` creates edges between graduated experience nodes and entity nodes. It resolves entity names from memory attributes via full-text search and substring matching — never calling `resolveNode()`, which is the alias-aware lookup. So "RSL" in a memory about the Royal Society would find nothing, even though "RSL" was a registered alias.

`EdgeInferencePhase` builds co-occurrence counts — how often two entities appear together in memories — to find relationship candidates for the LLM. It matched against node names only. Aliases weren't in the lookup set. Two entities mentioned by alias in the same memory wouldn't register as co-occurring.

And `EntityEnrichmentPhase` was the source gap: the LLM extraction identifies aliases ("the Beagle" for "HMS Beagle", "Wallace" for "Alfred Russel Wallace") and stores them as a property string. But it never called `addAlias()`. The richest alias data — the stuff the LLM identifies that no rule-based strategy can derive — was written to metadata and read by nothing.

![Before this work: aliases registered but invisible to 4 out of 5 consumers](images/2026-12-23-alias-wiring-gaps.svg)

## Registration and Wiring

The fix is two-sided: extend alias registration beyond person nodes, and wire every consumer to actually read them.

For registration, each entity type now has its own strategy. Organisations drop leading "The", strip common suffixes (Ltd, Company, Society, Corporation), and generate acronyms from capitalised words — filtering out stop words so "The Royal Society of London" produces "RSL", not "TRSL". Places strip qualifier prefixes ("City of Edinburgh" → "Edinburgh"). Concepts strip article-qualifier prefixes ("the theory of natural selection" → "natural selection"). Projects strip trailing version patterns. Activities get no rule-based aliases — gerund detection without NLP is unreliable, so they rely on LLM-extracted aliases from the enrichment phase.

For the consumer wiring: `RetokenisationPhase` now bulk-loads aliases per subgraph (the same pattern `MergeDetectionPhase` already uses) and passes them to `EntityIdentity.of()`. One line changed in the identity construction; the existing `surfaceForms()` method already knew what to do with aliases. `ExperienceConsolidationPhase` tries `resolveNode()` first — which checks aliases, then falls back to the existing FTS path. `EdgeInferencePhase` adds aliases to the name lookup set, mapping each alias back to its canonical node ID so co-occurrences mentioned by alias are counted correctly. And `EntityEnrichmentPhase` now iterates the alias array and registers each via the collision guard.

The collision guard from the original alias work — `registerIfUnambiguous` — was extracted to a shared utility so both `NodeImportPhase` and `EntityEnrichmentPhase` can use it. Same rule: if an alias already resolves to a different node, skip it. No silent overwrites.

## The Review Catch

Claude caught a subtlety in the code review that I'd overlooked. `EdgeInferencePhase` builds `CandidatePair` records with what the record calls `nodeIdA` and `nodeIdB`. The original code was putting lowercase names there, not actual node IDs. This worked in isolation but broke dedup between co-occurrence and embedding candidates — `runFor` builds `existingPairKeys` from `nodeIdA|nodeIdB` and checks them against real node IDs from embedding candidates. The two sets used different key types. They'd never match.

The fix: pair keys are now actual node IDs throughout. Aliases resolve to their owning node's ID before entering the pair map, so "Darwin" and "Charles Robert Darwin" in the same memory contribute one co-occurrence against the canonical node, not two phantom entities.

## What Changed

The alias infrastructure went from one producer and one consumer to two producers and five consumers. Every phase that resolves entity names by text — tokenisation, edge creation, co-occurrence counting — now checks aliases first. The entity reference coverage gap the issue targeted (66% for named entities on Darwin) has the wiring it needs to close. How much it actually closes depends on the next full pipeline run.
