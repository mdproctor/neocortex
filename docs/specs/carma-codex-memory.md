# The CARMA Codex: Memory

How a synthetic remembers, forgets, and prepares. This is a book in
the CARMA Codex collection. See the [master index](carma-codex-master.md).

---

## 1. Three Layers of Memory

| Layer | What it holds | Persistence |
|-------|-------------|-------------|
| **Episodic** | What happened, how I felt, what I concluded | Per-tenant, domain-partitioned, supersession-aware |
| **Semantic** | Entities, relationships, beliefs, goals, traits | Knowledge graph with PAD, confidence decay, temporal validity |
| **Procedural** | Past cases, solutions, outcomes, adapted plans | Feature-vector similarity, outcome-weighted retrieval |

---

## 2. Confidence Decay

*To be written.* Use-dependent forgetting. Half-life grows with
origin (stated > inferred > speculated) and storage strength
(frequently accessed memories decay slower). Stored value never
overwritten — decay computed on read.

---

## 3. Memory Hygiene

*To be written.* Retention scoring: recency/use base weighted by
importance and trust. Forgetting via supersession (not erasure —
reinstatable, audit trail kept). Consolidation via summarisation.
Experience retirement.

---

## 4. The Subconscious: Consolidation as Preparation

Sleep is not downtime — it is the subconscious doing preparation
work so that consciousness (the next tick) has what it needs.

The consolidation pipeline runs during sleep and idle, producing
pre-rendered cognitive artifacts:

| Phase | What it produces | How consciousness uses it |
|-------|-----------------|-------------------------|
| Experience graduation | COGNITIVE nodes from raw experiences | "What did I learn?" |
| Behavioural synthesis | Crystallised BEHAVIORAL attractors | "How do I tend to react?" |
| Curiosity prose | Four-channel curiosity descriptions | "What am I curious about?" |
| Community summaries | LLM summaries of knowledge clusters | "What do I know about this area?" |
| Edge inference | Inferred relationships | "These things relate" |
| Merge detection | Duplicate candidates | "These might be the same thing" |
| Goal management | Pruned, expanded, merged goal graph | "What matters now?" |
| Goal affect | PAD on goal nodes | "How do I feel about my progress?" |
| Schema discovery | Property patterns across entity types | "What do entities of this type look like?" |
| Belief revision | Tensions resolved, beliefs updated | "What do I now believe?" |
| Recurring thought detection | Fixation/obsession/rumination assessments | "Am I stuck on something?" |

The pattern: **the subconscious generates prose and structures during
sleep; the conscious tick retrieves them when relevant.** The LLM
never has to compute these from scratch.

This is the solution to LLM shallowness. The model does not need to
deeply reason about every cognitive signal from raw data. The
consolidation pipeline has already done the reasoning. The model
receives the conclusions.

---

## 5. Capability Awareness

*To be written.* Connectors as first-class knowledge graph entities
with affordance traits. Explore once, crystallise, retrieve by
relevance, reshape through experience. Different angles on the same
connector retrieved by active drive. See
[Identity Book §6.1](carma-codex-identity.md) for the concept.

---

## 6. Prior Session Retrieval

Every prompt carries a tick and timestamp. All session transcripts are
indexed using the existing retrieval infrastructure — dense embeddings,
sparse search, hybrid fusion, cross-encoder reranking. The same
pipeline that retrieves documents retrieves past conversation context.

Two-tier retrieval:

| Tier | Source | Fidelity | When to use |
|------|--------|----------|-------------|
| **Fast path** | Knowledge graph + consolidated memories | Summarised, decayed | Default — what has been internalised |
| **Full path** | Indexed session transcripts | Complete, no consolidation loss | When fast path returns nothing or low confidence |

The synthetic asks. The retriever resolves. Session boundaries are
invisible to the cognitive layer.

Tracks #1348.

---

## References

- [Master Codex](carma-codex-master.md)
- [Cognition Book](carma-codex-cognition.md) — the loop that reads and writes memory
- [Identity Book](carma-codex-identity.md) — capability awareness concept
