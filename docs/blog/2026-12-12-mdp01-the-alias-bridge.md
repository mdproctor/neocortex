---
layout: post
title: "The Alias Bridge"
date: 2026-12-12
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [gestation, entity-resolution, merge-detection, alias, mindmap, quality]
series: issue-1351-gestation-pipeline-darwin
---

# The Alias Bridge

Continued from [Gestation Needs Gravity](2026-12-11-mdp05-gestation-needs-gravity.md).

That entry ended with a diagnosis: "Darwin", "Charles Darwin", and "Charles Robert Darwin" are three separate nodes in the graph, and the merge detection phase can't see they're the same person. The Jaro-Winkler similarity between "Darwin" and "Charles Robert Darwin" falls well below the 0.85 candidate threshold. But the structural problem runs deeper than string similarity.

## Invisible to Each Other

`MergeDetectionPhase` uses prefix bucketing to avoid O(n²) comparison across all nodes in a subgraph. Each node goes into a bucket keyed by the first three characters of its lowercase name. "Charles Robert Darwin" lands in bucket `cha`. "Darwin" lands in bucket `dar`. Nodes in different buckets are never compared — the algorithm doesn't even compute their similarity. They're invisible to each other.

This is the right optimisation when names are the only signal. But the extraction pipeline processes passages in isolation. A passage about Darwin's childhood calls him "Charles". A passage about his published work calls him "Darwin". A passage about his family says "Charles Robert Darwin". Three representations of one person, three prefix buckets, zero merge candidates.

![How alias-expanded bucketing solves the prefix separation problem](images/alias-aware-merge-detection.svg)

## Three Layers

The fix has three parts that build on each other.

**First, a way to retrieve aliases.** `MindMapStore` already had `addAlias()` and `resolveNode()` — you could register an alias and look up a node by it. But there was no `getAliases()` to ask "what aliases does this node have?" The merge phase needs that for bulk comparison. I added it to the SPI with a default empty-set return for backward compatibility, then implemented it in both the in-memory and SQLite stores.

**Second, alias registration during import.** `NodeImportPhase` already splits engram nodes into the graph. Now, for person-type nodes with multi-word names, it registers the last word as a surname alias and the first-plus-last as a short-form alias. "Charles Robert Darwin" gets aliases "Darwin" and "Charles Darwin". Single-word names get nothing — "Darwin" standing alone doesn't need an alias to itself.

**Third, alias-aware merge detection.** `MergeDetectionPhase` now loads aliases alongside neighbor sets during candidate detection. The prefix bucketing expands: a node appears in every bucket its aliases touch, not just its canonical name's bucket. "Charles Robert Darwin" with alias "Darwin" appears in both `cha` and `dar` buckets. The similarity computation takes the best Jaro-Winkler score across all name-and-alias pairs. And when any name or alias matches exactly (case-insensitive), the combined score floors at 0.9 — high enough for auto-merge when neighbours corroborate.

The thin-evidence guard — the existing safety net that blocks auto-merge when only one neighbour is shared and the name isn't exact — is suppressed for alias matches. An exact alias match is structural evidence. The alias exists because the import phase determined these are name variants of the same entity.

## The Surname Collision

Claude caught a defect in review that I'd missed. The alias map is a one-to-one mapping: each alias string points to exactly one node. When "Charles Darwin" registers alias "Darwin", and then "Emma Darwin" tries to register the same alias, the second `addAlias` silently overwrites the first. Charles loses his surname alias entirely, and merge detection stops seeing the connection.

The fix is a check-before-register guard: if `resolveNode("Darwin")` already points to a different node, skip the registration. The surname is ambiguous between two people in the same graph — it's not useful for merge detection anyway, and overwriting it actively harms the node that registered first.

This matters because biographical engrams frequently contain family members. Darwin's graph has Charles, Emma, Erasmus, and Robert Darwin. Without the guard, only the last-imported Darwin would retain the surname alias.

## What This Opens

Alias-aware matching is one piece of a larger entity resolution strategy. The remaining gaps from the gestation quality epic are now queued: contradiction resolution (123 contradictions still survive unchanged), LLM-driven gap-filling (mean gap intensity rising from 18.7% to 25.0%), and confidence calibration (confidence values static from import, not reflecting graph corroboration). After those, the target is replacing the Python extraction scripts with a Java generation pipeline — running the full arc from raw source material through gestation in one language, one repo, one test suite.

Darwin gets re-run through the complete pipeline as the validation gate. Franklin follows as the generalisation proof.
