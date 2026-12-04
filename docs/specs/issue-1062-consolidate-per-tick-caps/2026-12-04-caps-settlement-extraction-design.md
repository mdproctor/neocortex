# Extract CAPS Settlement to Independent Tick Participant

**Issue:** casehubio/neocortex#1062
**Branch:** issue-1062-consolidate-caps-settlements
**Supersedes:** 2026-11-30-consolidate-per-tick-caps-design.md (mechanical improvements retained; ownership restructuring added)

## Problem

The per-tick CAPS settlement is conceptually an independent computation — it answers "what does the personality network settle to given this situation?" — but it is owned by `EmotionRegulationTickParticipant`, a consumer that interprets the settlement for one specific purpose (choosing a regulation strategy).

The prior spec (2026-11-30) addressed the mechanical symptoms: redundant `loadState` calls in coping, missing engine cache, missing journal entry. Those improvements are already implemented and retained. What remains is the structural problem:

1. **Gate coupling.** The settlement runs only when regulation decides to act. If the agent feels only mild positive emotion (discrepancy = 0) or regulation is disabled, no settlement happens. Situational personality gets empty CAPS data even though the personality network should respond to all situations.

2. **Dependency inversion.** Regulation produces the settlement; situational personality depends on regulation via an `AppraisalAccessor` indirection. But regulation and situational personality are peers — both consumers of the same underlying computation.

3. **Future consumer coupling.** Any new consumer of the settlement (prompt sections, tick-time behavioral analysis) must depend on regulation — the dependency fan-out grows from the wrong node.

## Design

### New Class: `CapsSettlementParticipant`

A `CognitionTickParticipant` registered in the DERIVED phase, before `EmotionRegulationTickParticipant`.

**Package:** `io.casehub.neocortex.cognition.settlement`

**Responsibilities:**
1. Assemble the full situation input map (classifier inputs + social context)
2. Settle the CAPS network once per fresh appraisal
3. Publish the result as a tick artifact
4. Journal `CognitiveEntry.CapsSettled`

**Gate:** Runs on any fresh appraisal (`appraisalParticipant.freshResult()` present), unconditionally — not gated by regulation conditions (discrepancy, emotion presence, etc.). This is a deliberate behavioral change: on neutral ticks (zero emotions, no discrepancy), the settlement now fires where it previously did not. This provides real CAPS activations to situational personality on ticks where it previously received empty maps — correcting a data gap caused by regulation's gate, not introducing a new signal.

### Tick Artifact: `TickCapsSettlement`

**Module:** `cognition-api` (alongside `CapsSettlingResult`, `CognitiveEntry.CapsSettled`, `CognitionTickContext` — the precedent for cross-module cognitive data types). The participant stays in `cognition`; only the data record crosses the SPI boundary, enabling future consumers outside `cognition` to read it without implementation dependencies.

```java
public record TickCapsSettlement(
    EventRef eventRef,
    Map<String, Double> inputs,
    Map<String, Double> activations,
    Map<String, Double> rest,
    List<CapsAttractor> attractors,
    int iterations,
    String convergenceType,
    double saturationRatio
) {}
```

Stored per-agent in a `ConcurrentHashMap<String, TickCapsSettlement>` inside `CapsSettlementParticipant`. Published via:

```java
public Optional<TickCapsSettlement> currentSettlement(String agentId, String tenantId)
```

Freshness is presence-implies-fresh: the participant clears its per-agent cache at the start of `tick()`, so a non-empty value means it was computed this tick. The `EventRef` is carried for journaling and documentation, not as the operational freshness signal. This matches the existing `settleSituation` pattern (line 180: `settledSituations.remove(key)`).

### Social Context Assembly Moves

`assembleSocialContextInputs()` moves from `EmotionRegulationTickParticipant` to `CapsSettlementParticipant`. The method is a pure read of shared services — none of its inputs depend on regulation state:

| Input source | Service | Regulation-dependent? |
|---|---|---|
| Classifier situation inputs | `AppraisalTickParticipant.currentInputActivations()` | No |
| Trust (relational or social-inference) | `MindMapStore`, `SocialBeliefs` | No |
| Distress trajectories | `RegulationTracker` | No (reads history, not current-tick regulation) |
| Felt dominance | `MoodOrchestrator` | No |
| Interaction dynamics inputs | `InteractionDynamics.capsInputs()` | No |
| Social beliefs inputs | `SocialBeliefs.capsInputs()` | No |

The helper `resolveRelationalSchema()` also moves, as it serves social context assembly.

### Dependencies

```
CapsSettlementParticipant
  ├── AppraisalTickParticipant     (classifier inputs)
  ├── CapsEngine                   (loadState, settle)
  ├── MindMapStore                 (relational schema resolution)
  ├── RegulationTracker            (distress trajectory history)
  ├── MoodOrchestrator             (felt dominance)
  ├── InteractionDynamics          (irritation/patience CAPS inputs)
  ├── SocialBeliefs                (suspicion/betrayal CAPS inputs)
  ├── CognitiveJournal             (CapsSettled entry)
  └── Clock                        (timestamp)
```

All nullable except `AppraisalTickParticipant`, `CapsEngine`, and `CognitiveJournal`. The nullable pattern matches the existing convention in `EmotionRegulationTickParticipant` — the participant gracefully degrades when optional services are absent.

### Consumer Changes

#### EmotionRegulationTickParticipant

**Removes:**
- `settleSituation()` method
- `assembleSocialContextInputs()` method
- `resolveRelationalSchema()` method
- `SettledSituation` record
- `settledSituations` ConcurrentHashMap
- `settledSituation()` accessor

**Adds:**
- Constructor parameter: `CapsSettlementParticipant` (nullable)
- Reads `settlementParticipant.currentSettlement()` to get the settlement artifact

**Keeps:**
- `regulationStrengths()` — rewritten to operate on `TickCapsSettlement` instead of `SettledSituation`
- Regulation cascade (safety gate → CAPS → predictor → LLM)
- `learnAndSave()` / `learnActionOutcome()` — reads `inputs` from `TickCapsSettlement` for the input map; re-settles against current stored state via `updateAndSave` (unchanged)
- Coping dispatch (`tickCopingPath`) — reads `attractors` from `TickCapsSettlement`
- All regulation-specific logic (effort, discrepancy, suppression leak, etc.)

The regulation `tick()` method simplifies:

```java
@Override
public void tick(CognitionTickContext context) {
    if (!config.regulationEnabled() || !config.appraisalEnabled()) return;
    var appraisal = appraisalParticipant.freshResult(context.agentId(), context.tenantId());
    if (appraisal.isEmpty() || appraisal.get().emotions().isEmpty()) return;

    // Read the per-tick settlement (produced by CapsSettlementParticipant before this)
    var settlement = settlementParticipant != null
        ? settlementParticipant.currentSettlement(context.agentId(), context.tenantId()).orElse(null)
        : null;

    // ... regulation logic using settlement.attractors(), settlement.inputs(), etc.
}
```

#### SituationalPersonalityParticipant

**`AppraisalAccessor` simplified:**
- Remove `currentCapsActivations()` and `currentCapsRest()` default methods from `AppraisalAccessor`
- `AppraisalAccessor` retains `currentInputActivations()` and `currentSecDimensions()` — these genuinely come from appraisal
- Add a `CapsSettlementParticipant` parameter to the constructor (nullable). `SituationalEvidence.builder()` reads CAPS data from the settlement participant directly via `currentSettlement()`
- The `CognitionCore.configureSituationalPersonality()` anonymous `AppraisalAccessor` loses its `currentCapsActivations()`/`currentCapsRest()` overrides

#### CognitionCore

**`CapsSettled` journaling (line 525):** Currently reads from `regulationParticipant.settledSituation()`. Changes to read from the settlement participant:

```java
if (settlementParticipant != null) {
    settlementParticipant.currentSettlement(agentId, tenantId).ifPresent(settled ->
        cognitiveJournal.record(new CognitiveEntry.CapsSettled(
            tenantId, agentId, tickEventRef, clock.instant(),
            settled.inputs(),
            new CapsSettlingResult(settled.activations(), settled.iterations(),
                                   settled.convergenceType(), settled.saturationRatio()))));
}
```

**`configureSituationalPersonality()` (line 1571):** The anonymous `AppraisalAccessor` implementation simplifies — the `currentCapsActivations()`/`currentCapsRest()` overrides that reached into regulation are removed or rewired to the settlement participant.

**New wiring:** `configureSettlement()` method (or inline in existing pipeline builder) creates the `CapsSettlementParticipant` and registers it in DERIVED phase before regulation. The settlement participant is passed to the regulation participant constructor and to the situational personality wiring.

### Snapshot and Restore

`EmotionRegulationTickParticipant.snapshot()` currently includes `settledSituations` state (not explicitly, since `SettledSituation` is transient per-tick). The new participant needs its own snapshot/restore for world save-point support:

- `snapshot(agentId, tenantId)` → returns null (the settlement is transient — it is recomputed on each tick and not persisted across save-points)
- `restore(agentId, tenantId, snapshot)` → clears the cached settlement

This matches the existing pattern: `SettledSituation` is already transient (cleared at the start of each tick in `settleSituation()`).

### Phase Ordering

```
DERIVED phase participant order:
  1. AppraisalTickParticipant     (classifies observation → inputs + emotions)
  2. CapsSettlementParticipant    (assembles situation → settles network)    ← NEW
  3. EmotionRegulationTickParticipant  (reads settlement → regulates)
  4. GutFeelingParticipant
  5. SearchBudgetTickParticipant

TERMINAL phase:
  6. SituationalPersonalityParticipant  (reads settlement → detects modes)
```

Registration order in `CognitionCore` enforces this — `configureSettlement()` must be called after `configureAppraisal()` and before `configureRegulation()`. A code comment at the registration site documents this constraint. If `EmotionRegulationTickParticipant` receives a null settlement participant, it logs a startup warning (silent degradation, not failure — regulation still works, it just loses the CAPS cascade path).

## Changes Summary

| File | Change |
|------|--------|
| **New:** `CapsSettlementParticipant.java` (cognition) | New participant: situation assembly, settlement, publishing, journaling |
| **New:** `TickCapsSettlement.java` (cognition-api) | Tick artifact record — in `cognition-api` for cross-module visibility |
| `EmotionRegulationTickParticipant.java` | Remove `settleSituation`, `assembleSocialContextInputs`, `resolveRelationalSchema`, `SettledSituation`, `settledSituations`, `settledSituation()`. Add `CapsSettlementParticipant` dependency. Rewrite `regulationStrengths()` for new artifact type. Simplify `tick()` and `tickCopingPath()`. |
| `SituationalPersonalityParticipant.java` | Add `CapsSettlementParticipant` constructor parameter (nullable). Remove `currentCapsActivations()`/`currentCapsRest()` from `AppraisalAccessor`. Read CAPS data from settlement participant directly in `buildEvidence()`. |
| `CognitionCore.java` | Add `configureSettlement()` with ordering comment. Rewire `CapsSettled` journaling. Simplify `configureSituationalPersonality()`. Register settlement participant in DERIVED before regulation. |
| Test files | Add `CapsSettlementParticipant` unit tests. Update regulation tests for new dependency. Update situational personality tests. Rewire longitudinal test assertions from `settledSituation()` to settlement participant. |

## What Does NOT Change

- `CapsEngine` SPI — no API change
- `SqliteCapsEngine` — cache already implemented (prior spec)
- `InMemoryCapsEngine` — already in-memory, no cache needed
- `CopingMicroLoop` — API already takes `List<CapsAttractor>` (prior spec)
- `BehavioralSynthesisPhase` — settles during consolidation, not per-tick
- `CognitiveEntry.CapsSettled` / `CapsSettlingResult` — existing types, unchanged
- `SocialContextInputComputer` — static utility, moves with `assembleSocialContextInputs`
- Learning step (`learnAndSave`/`updateAndSave`) — stays in regulation, unchanged logic

## Testing

- **Unit: `CapsSettlementParticipant`** — settles on fresh appraisal, skips without fresh appraisal, publishes artifact with correct event ref, journals `CapsSettled`, graceful degradation when optional services absent
- **Unit: `EmotionRegulationTickParticipant`** — reads settlement from participant, regulation cascade works with new artifact type, learning uses input map from artifact
- **Unit: `SituationalPersonalityParticipant`** — reads CAPS data from settlement (not regulation), works when regulation is disabled
- **Integration:** Settlement runs even when regulation is disabled. Situational personality gets CAPS data on ticks where regulation doesn't act (mild positive emotion, no discrepancy).
- **Longitudinal:** Behavioral output is identical (same inputs → same settlement → same regulation/coping/personality response). Some longitudinal tests reference `regulationParticipant.settledSituation()` and `SettledSituation` directly (e.g. `Findings2223TraceTest`, `S04ShockRecoveryTest`) — these require API updates to read from the settlement participant instead, but their behavioral assertions are unchanged.

## References

- `EmotionRegulationTickParticipant.java:178-196` — `settleSituation()` to extract
- `EmotionRegulationTickParticipant.java:821-876` — `assembleSocialContextInputs()` to move
- `EmotionRegulationTickParticipant.java:939-970` — `resolveRelationalSchema()` to move
- `EmotionRegulationTickParticipant.java:173-176` — `SettledSituation` record to remove
- `EmotionRegulationTickParticipant.java:1097-1124` — `learnAndSave()` stays
- `CognitionCore.java:524-530` — `CapsSettled` journaling to rewire
- `CognitionCore.java:1579-1610` — `AppraisalAccessor` wiring to simplify
- `SituationalPersonalityParticipant.java:356-365` — `AppraisalAccessor` interface
- `CapsEngine.java:29` — `loadState` SPI (no change)
- `CognitiveEntry.java:72-74` — `CapsSettled` record (no change)
- Prior spec: `docs/specs/issue-1062-consolidate-per-tick-caps/2026-11-30-consolidate-per-tick-caps-design.md`
- casehubio/neocortex#712 — design review that found the original issue
- casehubio/neocortex#1050 — related
