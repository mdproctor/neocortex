---
layout: post
title: "The Session That Remembers Itself"
date: 2026-12-11
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [carma, memory, consolidation, subconscious, session-retrieval]
---

# The Session That Remembers Itself

The consolidation pipeline — the subconscious that runs during sleep —
already works. Experience graduation, behavioural synthesis, edge inference,
curiosity prose generation, merge detection. It produces pre-rendered
cognitive artifacts so the LLM doesn't have to reason from raw data. That
part is built and tested.

What I realised today is that it's working from the wrong source.

## The transcript problem

When a session ends, the consolidation pipeline processes text. Indexed
transcripts. It reads WHAT was said and tries to extract WHAT mattered —
significance, relationships, emotional context. Text extraction is lossy.
It gets the words but loses the reasoning, the drive state, the appraisal
results, the alternatives that were considered and rejected.

It's the difference between reading someone's meeting notes and asking the
person who was in the room.

## The session IS the room

The key insight: when a user leaves a session, the old session doesn't
immediately die. It has idle time where the context is still warm — drive
states loaded, appraisal results in memory, reasoning chains intact. That
window is the optimal moment for consolidation. Not because a separate
pipeline should process the transcript, but because the session should
consolidate itself.

The session that lived the interaction produces its own sleep artifacts.
Not text extraction — self-debriefing. It knows what mattered because it
was there. It knows what the appraisal produced because it ran it. It
knows what alternatives were considered because it considered them.

| Consolidation task | From transcript (lossy) | Self-debriefing (full) |
|---|---|---|
| Experience graduation | Infer significance from words | "This was significant because..." |
| Edge inference | Keyword co-occurrence | "These topics connected because..." |
| Belief revision | Text comparison | "My understanding changed when..." |
| Capability prose | Extract from transcript | "What I learned about SMS is..." |

## Three tiers of recall

This extends the memory model. A synthetic remembers the way a human
recalls a meeting:

![Three-Tier Retrieval](images/three-tier-retrieval.svg)

**Tier 1 — Memory.** Try to remember. Fast, decayed, gist only.
Consolidated knowledge in the connectome.

**Tier 2 — Notes.** Check the handoff or summary prose. Structured,
selective, longer-lived. Written by the session during self-debriefing.

**Tier 3 — Recording.** Pull up the full session transcript. Complete,
no consolidation loss, but eventually evicted. Searchable via the same
RAG pipeline that retrieves documents — dense embeddings, sparse search,
hybrid fusion, cross-encoder reranking.

The retriever decides the tier, not the synthetic. The synthetic asks
"what happened at tick 847?" and gets the best available answer. Session
boundaries are invisible.

A human never hears "that must have been in a prior session." The
synthetic responds as if it has continuous memory — because it does, just
distributed across tiers.

## Cross-session corroboration

Multiple past sessions can be queried. If two sessions independently flag
something as important — one through self-debriefing, another through the
graduation scorer processing corroborating experiences — the signal
strengthens. This parallels how the existing experience consolidation
already works: corroboration across memories gates graduation. The same
principle applies across sessions.

## Graceful degradation

The session is temporary. Eventually it goes cold and the context is
lost. Eventually the transcript is evicted. What must survive is the
consolidated output — memories, knowledge graph nodes, graduated
experiences, capability prose. The self-debriefing doesn't replace
consolidation. It makes consolidation better by running it while full
context is still available.

The three tiers degrade in sequence:

1. **Session warm** — query directly (full fidelity, temporary)
2. **Session gone, transcript indexed** — RAG search (complete, until eviction)
3. **Transcript evicted** — consolidated memories only (gist, decayed, permanent)

The self-debriefing's job is to make tier 3 as rich as possible while
tier 1 is still alive. The session knows what mattered, what the
reasoning was, what the emotional significance was. It writes that into
the stores — not as raw transcript, but as structured memory with
salience, relationships, and knowledge graph integration. When both the
session and the transcript are gone, the memories carry the signal.

## What this changes

The consolidation pipeline doesn't need to get smarter at text extraction.
It needs to get out of the way and let the session that lived the
experience do the work while it still has context. Cleaner, cheaper,
higher fidelity.

The eviction policy becomes a design decision rather than a limitation.
Keep high-significance sessions longer. Keep sessions that produced
decisions longer than sessions that were idle chat. The retention scoring
already applied to memories applies naturally to session transcripts.

Two issues track this: #1348 for prior session retrieval (the three-tier
model) and #1349 for session-as-consolidation-participant (the
self-debriefing). They're distinct mechanisms — #1348 is about the current
session retrieving from the past, #1349 is about the past session
producing better consolidation artifacts — but they share the same
infrastructure: inter-session communication and indexed transcripts.
