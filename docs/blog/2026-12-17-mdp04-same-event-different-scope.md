---
layout: post
title: "Same Event, Different Scope"
date: 2026-12-17
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [bioml, dedup, pipeline, design]
series: issue-1402-bioml-duplicate-detection
---

# Same Event, Different Scope

BioML generates content per scope — overlapping thematic slices of a subject's life. The design decision D13 deliberately permits overlap: a scope covering "early career" and another covering "formative relationships" will both generate events about the same period, sometimes the same incident. That's intentional. The overlapping scopes produce richer coverage than non-overlapping ones would.

The problem arrives at merge time. Two scopes independently generate an event for the slavery argument at Bahia in 1833 — same participants, same date, slightly different IDs, slightly different descriptions. Without dedup, both compile to the connectome. The character remembers the argument twice.

We split this into two layers: a mechanical pre-filter that finds candidate pairs without any LLM calls, and a reviewer interface where the LLM makes the actual judgment.

The pre-filter uses four strategies depending on block type. Events need overlapping dates *and* either shared participants or similar IDs — date overlap alone isn't enough, since plenty of unrelated events happen in the same year. Entities match on canonical name or alias intersection, case-insensitive. Cognitive blocks (beliefs, goals, fears) match on same kind plus Jaccard word similarity above 0.5 on their content. Themes (wounds, tensions, drives) match the same way but across both ID and description fields, taking whichever scores higher.

The interesting design choice was what *not* to send to the LLM. The pre-filter is cheap — O(n²) pairwise comparison within each block type, but n is small (a biographical document has tens of events, not thousands). Every pair that survives costs an LLM call. So the pre-filter needs to be aggressive enough to avoid flooding the reviewer with false candidates, but not so aggressive that it misses genuine duplicates hiding behind different wording. The 0.5 Jaccard threshold turned out to be the right boundary: "slavery argument at bahia" and "slavery argument in bahia" score well above it; "arrival at bahia" and "departure from england" score well below.

The `LlmMergeReviewer` is a pure SPI — one method, takes two blocks, returns Merge (with the canonical ID) or KeepBoth. The host provides the implementation. The separation means the mechanical pre-filter and merge logic are fully testable without any LLM dependency.

The merge logic itself is where D11's supersession anchors get written. When the reviewer says merge, `BiomlMerger` produces two blocks: a canonical one with `replaces: [other-id]` carrying the union of both blocks' content (participants, relates, grounds, sources — everything list-shaped gets merged, scalar fields prefer the canonical), and a superseded one with `superseded-by: canonical-id` that stays in the document unchanged. The compiler skips superseded blocks, so only the canonical reaches the connectome. But the superseded block remains in BioML as a permanent record — the format never forgets, even when it deduplicates.

The block reference format for supersession anchors follows the parser's own type prefixes: `event:slavery-argument`, `entity:darwin`, `belief:natural-selection`, `wound:self-doubt`. Cognitive and theme blocks use their kind as the prefix, not a generic "cognitive:" — which matches how the parser enforces within-type ID uniqueness.

The last piece is the targeted fix pre-filter for D16. When Cycle 3 identifies a gap and generates a new event to fill it, that event needs checking against the existing document before it's added. `checkEventDuplicate` runs the same scoring logic against all non-superseded events and, if a candidate scores, asks the reviewer. If it's a duplicate, the caller gets the merge result instead of adding a new block. This prevents gap-filling from silently re-introducing content the dedup phase already handled.

The whole dedup pipeline — find candidates, review, merge, apply to document — runs on parsed `BiomlDocument` objects. `deduplicateDocument` is the single entry point: hand it a document and a reviewer, get back a new document with supersession anchors in place. The document rebuild walks the nested period tree (periods contain events, entities contain periods) replacing each block with its post-merge version. Both canonical and superseded blocks stay in their original positions — no structural rearrangement, just metadata updates.
