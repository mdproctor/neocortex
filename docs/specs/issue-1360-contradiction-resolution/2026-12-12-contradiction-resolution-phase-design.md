# ContradictionResolutionPhase — Design

**Issue:** casehubio/neocortex#1360
**Epic:** casehubio/neocortex#1353 (Gestation quality)
**Date:** 2026-12-12

## Problem

The Darwin gestation audit found 123 contradictions surviving import and gestation unchanged. `MindMapAnalyzer.contradictions()` detects nodes with multiple outgoing edges of the same type — conflicting claims that gestation should resolve.

These contradictions are extraction quality signals: the first broad-sweep extraction produced ambiguity because it lacked focus. Rather than deleting losing edges, the phase constructs precise, targeted questions for LLM re-extraction — giving the LLM a second chance to provide the missing detail that resolves the ambiguity.

## Design

### Two-Layer Resolution

**Layer 1 — Mechanical (no LLM required):**

Before involving the LLM, resolve what can be determined from graph structure alone:

1. **Subsumption check:** If target A is an ancestor of target B in the graph (connected via edges like `located-in`, `part-of`), the edges aren't contradictory — they're at different levels of specificity. Keep the more specific edge; remove the general one (it's derivable from the graph).

2. **Temporal separation:** If edges have non-overlapping `validFrom`/`validUntil`, they represent sequential facts, not conflicts. Flag as temporally resolved and leave both.

3. **Cardinality awareness:** Some edge types naturally allow multiple targets (`participated-in`, `influenced-by`, `studied`). These aren't contradictions. The phase maintains a set of multi-cardinality edge type patterns and skips them.

**Layer 2 — Targeted LLM re-extraction:**

Each contradiction that survives mechanical checks becomes a focused question. The prompt includes:

- The source node (name, type, properties, traits)
- All conflicting target nodes (names, types, key properties)
- The edge type in conflict
- Surrounding graph context (other edges from the source node for broader context)

The question is specific: *"This entity has multiple [edge-type] relationships to [target-A] and [target-B]. What is the precise relationship? Should one edge type be refined? Are these at different levels of specificity? Is one incorrect?"*

The LLM response is parsed into structured actions:
- **KEEP** — edge is correct, leave it
- **REFINE** — edge type should be changed (e.g., `born-in` → `born-in-country`)
- **REMOVE** — edge is incorrect
- **ADD** — new edge or node needed to represent the relationship correctly

The resolution might produce new edges, refined edge types, or additional structural nodes — not just fewer edges. The contradiction count drops because the graph becomes more precise, not because data was thrown away.

### Unresolvable Contradictions

When the LLM cannot determine the correct resolution:

1. Remove the lower-confidence edges (or arbitrarily if equal confidence)
2. Record on the source node what was removed and why:
   - `contradiction-removed-<edgeType>`: target node name
   - `contradiction-resolution`: `llm-unresolvable`
   - `contradiction-removed-at`: timestamp
3. These properties serve as an audit trail — analogous to recording what wasn't included in extraction coverage

### No-LLM Fallback

When no `SessionPipeline` is available, the phase runs only Layer 1 (mechanical checks). It does not attempt confidence-based deletion as a fallback. Contradictions that need LLM resolution stay unresolved until a pipeline is available.

## Module Placement

`mindmap-intelligence` — alongside existing consolidation phases. Same package: `io.casehub.neocortex.mindmap.intelligence.consolidation`.

## Class Structure

```
ContradictionResolutionPhase
├── @ApplicationScoped @Priority(28)
├── implements ConsolidationPhase
├── Dependencies:
│   ├── MindMapStore (required)
│   └── Instance<SessionPipeline> (optional — graceful degradation)
├── run(tenantId, subgraphPriority)
│   ├── iterate subgraphs in priority order
│   ├── MindMapAnalyzer.contradictions() per subgraph
│   ├── Layer 1: mechanical resolution
│   │   ├── subsumption check via graph traversal
│   │   ├── temporal separation check
│   │   └── cardinality skip
│   ├── Layer 2: LLM re-extraction (when pipeline available)
│   │   ├── batch contradictions per source node
│   │   ├── construct focused prompt per batch
│   │   ├── parse structured response
│   │   └── apply resolution actions
│   └── Unresolvable: remove + audit trail
├── beginTick() — clears pending signals
├── signals() — returns contradiction-resolved signals
└── name() → "contradiction-resolution"
```

## Priority Ordering

`@Priority(28)` — after MergeDetection (24) and SchemaDiscovery (26):
- Merges can introduce new contradictions → resolve after merging
- Schema discovery enriches type information → better context for LLM prompts
- Before CommunitySummary (30) → summaries should reflect resolved state

## Configuration

```properties
# Max contradictions to process per consolidation pass
casehub.mindmap.consolidation.contradiction-resolution.max-per-pass=20

# Edge type patterns that naturally allow multiple targets (comma-separated)
casehub.mindmap.consolidation.contradiction-resolution.multi-cardinality-patterns=participated,influenced,studied,contributed,attended,visited
```

## InceptionConsolidationFactory

Add factory method for test/inception use without CDI:

```java
public static ContradictionResolutionPhase contradictionResolution(MindMapStore store) {
    return new ContradictionResolutionPhase(store, null);
}
```

## DarwinGestationTest Integration

The existing `contradictionsDoNotIncrease()` gate asserts `post ≤ pre`. With this phase active:
- Mechanical resolution reduces contradictions where graph structure permits
- LLM resolution reduces them further when a pipeline is available
- The gate should be tightened: post-gestation contradictions should be **strictly fewer** than pre-gestation when an LLM was available

Add a new assertion: when SessionPipeline was provided, `postQuality.contradictionCount < preQuality.contradictionCount` (strict decrease).

## Testing

1. **Mechanical resolution tests** (no LLM):
   - Subsumption: two edges where targets are ancestor/descendant → specific one kept
   - Temporal: edges with non-overlapping validity → both kept, flagged as resolved
   - Cardinality: multi-target edge types → skipped, not treated as contradictions

2. **LLM resolution tests** (with mock pipeline):
   - LLM refines edge type → original removed, refined edge created
   - LLM says "both valid" → both kept, contradiction marker cleared
   - LLM says "remove one" → removed with audit properties
   - LLM cannot resolve → removed with `llm-unresolvable` audit trail

3. **No-LLM fallback test:**
   - No SessionPipeline → only mechanical resolution runs
   - Contradictions requiring LLM stay unresolved

4. **DarwinGestationTest integration:**
   - Wire into gestation pipeline
   - Verify contradiction count decreases

## References

- `mindmap-core/src/main/java/io/casehub/neocortex/mindmap/runtime/MindMapAnalyzer.java:100` — contradictions() method
- `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/consolidation/MergeDetectionPhase.java` — pattern for consolidation phase structure, property flagging, subgraph iteration
- `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/consolidation/ConsolidationPhase.java` — SPI
- `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/consolidation/EdgeInferencePhase.java` — pattern for LLM-driven consolidation with SessionPipeline
- `mindmap-api/src/main/java/io/casehub/neocortex/mindmap/MindMapStore.java:36` — removeEdge() for unresolvable cases
- `mindmap-api/src/main/java/io/casehub/neocortex/mindmap/MindMapEdge.java` — edge confidence and properties
- `memory-seeding/src/test/java/io/casehub/neocortex/memory/seeding/engram/DarwinGestationTest.java:475` — contradiction quality gate
