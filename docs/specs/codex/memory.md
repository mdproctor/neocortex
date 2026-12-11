# The CARMA Codex: Memory

How a synthetic remembers, forgets, and prepares. This is a book in
the CARMA Codex collection. See the [master codex](master.md).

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

*(planned)* Connectors as first-class knowledge graph entities with
affordance traits. Explore once, crystallise, retrieve by relevance,
reshape through experience. Different angles on the same connector
retrieved by active drive. See [Emergence §2](emergence.md) for the
discovery concept.

---

## 6. Prior Session Retrieval

Every prompt carries a tick and timestamp. All session transcripts are
indexed using the existing retrieval infrastructure — dense embeddings,
sparse search, hybrid fusion, cross-encoder reranking. The same
pipeline that retrieves documents retrieves past conversation context.

The synthetic's past is just another corpus. The retrieval
infrastructure doesn't care whether it's searching a research paper or
a transcript from tick 400.

### Three-tier retrieval

The synthetic retrieves the way a human recalls a meeting — try memory
first, check notes if memory is vague, pull up the recording if notes
don't cover it.

| Tier | Source | Fidelity | Lifespan | When to use |
|------|--------|----------|----------|-------------|
| **Memory** | Knowledge graph + consolidated memories | Gist, decayed | Permanent but lossy | Default — what has been internalised |
| **Summary** | Handoff / condensed prose | Structured, selective | Long-lived | When memory is thin |
| **Transcript** | Indexed session transcripts | Complete, no consolidation loss | Until eviction | When reasoning or specifics matter — "why did we decide X?" |

The retriever decides the source, not the cognitive layer. The
synthetic asks "what happened at tick 847?" and gets the best available
answer regardless of tier. Session boundaries are invisible to both the
synthetic and the human.

### Retrieval signals

| Signal | Retriever favours |
|--------|-------------------|
| Recent tick, high detail needed | Transcript — full fidelity |
| Older tick, gist sufficient | Memory — consolidated |
| Entity-specific question | Knowledge graph — structured, edges, traits |
| Emotional context | Affect trajectory + mood history |
| "What did I decide and why?" | Transcript — the reasoning, not just the conclusion |

### Eviction

Eventually transcripts are evicted — nobody keeps every recording
forever. Eviction policy is a design decision: keep high-significance
sessions longer, keep sessions that produced decisions longer than
sessions that were just chat. The retention scoring that exists for
memories applies to session transcripts too.

Tracks #1348.

---

## 7. Session-as-Consolidation-Participant

The consolidation pipeline (§4) doesn't have to treat past sessions as
dead text. It can treat them as consultants.

**Current model:** session ends → transcript indexed → consolidation
reads text → extracts what it can.

**Enhanced model:** session ends → consolidation ASKS the previous
session directly — "what was important?" "why did you make that
decision?" "what was the emotional significance of that exchange?"

Text extraction is lossy — it gets WHAT was said but loses WHY it
mattered, what the drive state was, what the appraisal produced, what
alternatives were considered. The session that lived it has all of
that in context. Asking it directly is debriefing someone who was in
the room, versus reading the meeting minutes.

| Consolidation task | From text (lossy) | From session (full) |
|---|---|---|
| Experience graduation | Infer significance from words | "What mattered most and why?" |
| Edge inference | Keyword co-occurrence | "You discussed X and Y — were they connected?" |
| Belief revision | Text comparison | "You seemed surprised — what changed?" |
| Capability prose | Extract from transcript | "Describe what SMS means to you now" |
| Emotional context | Guess from words | "What did the appraisal produce?" |

### Self-debriefing

When the user leaves a session or starts a new one, the old session
doesn't just die. It has idle time where it's still warm, context still
loaded. That is exactly when it should produce its own sleep artifacts
— consolidated memories, graduated experiences, capability prose —
while it still has full context.

The session becomes its own sleep worker. The consolidation isn't done
TO it by an external process — it does it itself, in the idle time
between the user leaving and the context being evicted. The context is
still warm. The drive states, appraisal results, reasoning chains are
all still loaded. This is the optimal moment for consolidation — full
fidelity, no extraction loss, no separate LLM call needed.

This is cleaner and cheaper than a separate pipeline reading
transcripts. The session that experienced the interaction produces the
sleep artifacts as its last act before going cold.

### Cross-session corroboration

Multiple past sessions can be queried. If two sessions independently
flag something as important, the graduation scorer weights it higher.
Corroboration across sessions is a consolidation signal — the same way
corroboration across experience memories strengthens graduation in the
current architecture.

Tracks #1349.

---

## References

- [Master Codex](master.md)
- [Cognition Book](cognition.md) — the loop that reads and writes memory
- [Emergence Book](emergence.md) — capability discovery concept
