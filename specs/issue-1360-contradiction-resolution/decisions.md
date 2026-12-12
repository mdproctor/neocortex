# Decisions — ContradictionResolutionPhase (#1360)

## D1: Resolution philosophy — enrich rather than delete

**Choice:** Contradictions are extraction quality signals, not cleanup targets. The phase uses contradictions to construct precise, targeted questions for LLM re-extraction rather than mechanically deleting losing edges.
**Alternatives:**
- Confidence-based deletion — highest confidence wins, losers removed. Simple but destroys valid data; "just delete everything" disguised as resolution.
- Keep all edges, mark losers — no data loss but contradictions persist in the graph, defeating the purpose.
**Rationale:** The first extraction was a broad sweep. When you come back with a specific question ("you said Darwin was born in both Shrewsbury and England — what's the actual relationship?"), the LLM focuses on that one detail and typically provides richer, more precise information. Contradictions are question-finding mechanisms, not deletion targets.
**Trade-offs:** Requires SessionPipeline (LLM) for full resolution. Without it, contradictions stay unresolved.
**Sources:** User design direction; MindMapAnalyzer.contradictions() API; DarwinGestationTest quality gate
**Exploration:** quick
**Status:** captured

## D2: Two-layer resolution — mechanical first, then targeted LLM

**Choice:** Layer 1 resolves what can be resolved mechanically (subsumption, temporal separation, cardinality). Layer 2 constructs precise LLM questions from remaining contradictions.
**Alternatives:**
- LLM-only — send everything to the LLM. Wasteful when mechanical checks can resolve trivially.
- Mechanical-only — no LLM. Misses the main value: focused re-extraction that recovers missing detail.
**Rationale:** Mechanical analysis isn't the fix — it's the question-finding mechanism. Each detected issue that survives mechanical checks becomes a precise, answerable question for the LLM. "Darwin has two born-in edges — one to Shrewsbury, one to England" is a question the LLM can answer well. "Review Darwin's graph" is vague.
**Trade-offs:** More complex implementation than a single-pass approach. Mechanical checks need graph traversal for subsumption.
**Sources:** MindMapStore.neighbors() for graph traversal; EdgeTypeDefinition for cardinality metadata
**Exploration:** quick
**Status:** captured

## D3: Unresolvable contradictions — remove with audit trail

**Choice:** When the LLM cannot resolve a contradiction, remove the weaker edges but record what was removed and why on the source node as properties.
**Alternatives:**
- Leave unresolvable contradictions in place — preserves data but the graph stays ambiguous indefinitely.
- Record in memory store — richer but scattered across the memory store rather than on the entity.
**Rationale:** Analogous to recording what wasn't included in extraction coverage. You're still losing data, but you're recording that you lost it and why. Node properties keep the audit trail with the entity it's about, visible in graph inspection. Matches how MergeDetectionPhase flags candidates via node properties.
**Trade-offs:** Data is still lost for unresolvable cases; the property is the audit record, not a full reproduction of the removed edge.
**Sources:** MergeDetectionPhase property-flagging pattern; extraction coverage justification pattern
**Exploration:** quick
**Status:** captured

## D4: No-LLM fallback — skip, don't guess

**Choice:** When no SessionPipeline is available, skip the phase entirely. Do not attempt mechanical confidence-based deletion as a fallback.
**Alternatives:**
- Confidence-based fallback — resolve what we can mechanically even without LLM. But this is the "delete everything" approach the design rejects.
**Rationale:** A heuristic that picks winners by confidence is exactly the data-destruction pattern this design avoids. Better to leave contradictions for a future pass when an LLM is available than to silently destroy information.
**Trade-offs:** Contradictions persist when no LLM is available. The DarwinGestationTest gate (`contradictionsDoNotIncrease`) still passes since we don't add new ones.
**Sources:** D1 rationale
**Depends on:** D1 (Resolution philosophy)
**Exploration:** quick
**Status:** captured
