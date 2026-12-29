# Emergent Ambivalence Detection

**Issue:** #1503 — AmbivalenceDetectionPhase: emergent detection from cross-subgraph affect signals
**Parent:** #1439 — F7: Ambivalence representation in the graph model
**Date:** 2026-12-29

## Problem

The existing `AmbivalenceDetectionPhase` discovers ambivalence only from **authored** stance pairs — nodes with the `evaluative-stance` trait that were created during BioML seeding. It cannot discover new ambivalence that emerges from accumulated memories, beliefs, and experiences carrying conflicting affect about the same entity.

For example, if consolidation creates multiple belief nodes about "publishing" — some with positive PAD (scientific ambition) and some with negative PAD (social dread) — the phase cannot detect this as emergent ambivalence because no stance nodes exist yet.

## Design

### Algorithm: Entity-Centric Scan

Extend `AmbivalenceDetectionPhase.run()` with a second pass after the existing authored stance detection. The emergent pass:

1. **Collect PAD-carrying source nodes** — iterate all cognitive subgraph nodes that have non-null PAD values and are NOT stance nodes (trait `evaluative-stance` absent). Nodes without `agent-id` are skipped.

2. **Follow edges to entities** — for each PAD-carrying node, call `store.neighbors(nodeId, tenantId)` to get all connected edges. `neighbors()` crosses subgraph boundaries, resolving the cross-subgraph entity resolution concern from #1503. For each edge, resolve the other node as the potential entity target.

3. **Build entity signal map** — `Map<EntityKey(entityId, agentId), List<AffectSignal>>` where `AffectSignal` carries the source node's PAD triple and confidence.

4. **Classify signals** — positive pleasure (> 0) classifies as approach; negative pleasure (< 0) classifies as avoidance. Zero pleasure is excluded (neutral affect carries no evaluative direction).

5. **Aggregate per side** — confidence-weighted average PAD for approach-classified signals, same for avoidance-classified signals. Intensity is the PAD vector magnitude (`AmbivalenceComputation.intensity()`).

6. **Threshold check** — if both aggregate approach intensity and aggregate avoidance intensity exceed `minimumSignalThreshold`, AND no authored stances exist for this entity/agent pair, create emergent stances.

7. **Update existing emergent stances** — if emergent stances from a previous run already exist for this entity/agent, update their PAD values to the new aggregate rather than creating duplicates.

8. **Decay** — if signals converge (only approach or only avoidance signals remain above threshold), reduce the opposing stance's confidence by `decayRate`. When below `resolutionThreshold`, supersede via `store.supersede()`. If new opposing signals appear later, reinstate via `store.reinstate()`.

### Skip Rule: Authored Stances Take Precedence

Before creating emergent stances for an entity/agent, check whether authored stances (`ambivalence-source=authored`) already exist for the same entity and direction. If so, skip — authored stances have higher confidence and were explicitly authored during BioML seeding.

### Emergent Stance Node Shape

Same convention as authored stances (from #1439 design):

**Traits:** `[evaluative-stance, approach]` or `[evaluative-stance, avoidance]`

**Properties:**
- `subject-id` — id of the entity node
- `subject-name` — name of the entity (denormalised)
- `agent-id` — the agent whose evaluation this is
- `ambivalence-source` — `emergent` (vs `authored`)
- `source-node-ids` — comma-separated ids of the contributing PAD-carrying nodes (audit trail)
- `description` — generated summary: "Emergent [approach/avoidance] evaluation of [entity name] from [N] affect signals"

**PAD:** confidence-weighted aggregate of contributing signals' PAD values.

**Confidence:** minimum confidence of contributing source nodes (lower than typical authored confidence).

**Provenance:** `emergent-detection`

**Edges:** `evaluates` edge from stance to entity node, same as authored.

**Cardinality:** at most one approach and one avoidance emergent stance per entity per agent (same constraint as authored).

### Decay Lifecycle

Emergent stances are transient — they exist only as long as the underlying affect signals support them:

| Condition | Action |
|-----------|--------|
| Both approach and avoidance signals exceed threshold | Create or update emergent stances |
| Only one side exceeds threshold | Decay opposing stance by `decayRate` per consolidation run |
| Opposing stance drops below `resolutionThreshold` | Supersede via `store.supersede()` |
| Opposing signals reappear above threshold | Reinstate via `store.reinstate()` |
| Authored stance appears for same entity/agent/direction | Supersede emergent stance |

### TensionSnapshot Integration

Emergent stances produce `TensionSnapshot`s identical to authored stances:
- `tensionType = "approach-avoidance"` (same as authored)
- `elementAId / elementBId` = approach/avoidance stance node ids
- `elementAText / elementBText` = stance descriptions

Downstream consumers (`DissonanceTickParticipant`, `AmbivalencePromptSection`) see no difference. The prompt rendering is the same: "You feel torn about [subject]..."

### Configuration

No new config fields. The existing `AmbivalenceDetectionConfig` fields serve both authored and emergent detection:
- `minimumSignalThreshold` (default 0.3) — minimum intensity for each side
- `decayRate` (default 0.1) — per-run reduction when signals converge
- `resolutionThreshold` (default 0.15) — supersede when below this

### Module Impact

| Module | Changes |
|--------|---------|
| `cognition` | Extend `AmbivalenceDetectionPhase.run()` with emergent detection pass; add helper methods for signal collection, aggregation, and decay |
| `cognition-api` | None — `StanceConstants.SOURCE_EMERGENT` and `AmbivalenceComputation` already exist |
| `mindmap-api` | None — uses existing `neighbors()`, `addNode()`, `updateNode()`, `supersede()`, `reinstate()` |

### Performance

The emergent pass runs during consolidation (infrequent, not per-tick). For each cognitive subgraph node with PAD, one `neighbors()` call. Cognitive subgraphs are typically hundreds of nodes, not thousands. The signal map is in-memory and discarded after the run.

## References

- `cognition/src/main/java/io/casehub/neocortex/cognition/ambivalence/AmbivalenceDetectionPhase.java` — existing phase to extend
- `cognition-api/src/main/java/io/casehub/neocortex/cognition/ambivalence/AmbivalenceComputation.java` — intensity and Griffin formula
- `cognition-api/src/main/java/io/casehub/neocortex/cognition/ambivalence/StanceConstants.java` — stance traits and properties
- `cognition-api/src/main/java/io/casehub/neocortex/cognition/ambivalence/AmbivalenceDetectionConfig.java` — config record
- `mindmap-api/src/main/java/io/casehub/neocortex/mindmap/MindMapStore.java:76` — `neighbors()` crosses subgraphs
- `docs/specs/issue-1439-ambivalence-representation/2026-12-29-ambivalence-representation-design.md` — parent design spec
