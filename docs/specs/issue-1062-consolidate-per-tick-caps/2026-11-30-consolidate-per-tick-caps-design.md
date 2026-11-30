# Consolidate Per-Tick CAPS Settlements

**Issue:** casehubio/neocortex#1062
**Branch:** issue-1062-consolidate-per-tick-caps
**Found during:** #712 design review

## Problem

Per-tick CAPS settling happens redundantly. `EmotionRegulationTickParticipant` settles the network once (input assembly + settle + rest baseline), then `CopingMicroLoop.resolveCapsAttractor` re-assembles the same inputs and re-settles independently with its own `loadState`. Each `SqliteCapsEngine.loadState` is a SQLite read with no cache. A tick with regulation + coping does 3-7 SQLite reads for the same agent state.

The issue originally identified three independent settlements; since then `SituationalPersonalityParticipant` was refactored to reuse regulation's settlement via `AppraisalAccessor.currentCapsActivations()`. Two remain:

1. **`EmotionRegulationTickParticipant.settleSituation()`** (line 177) — `loadState` + `settle(state, inputs)` + `settle(state, Map.of())` for rest. Stores result as `SettledSituation`. Runs DERIVED phase.

2. **`CopingMicroLoop.resolveCapsAttractor()`** (line 144) — called from `tickCopingPath` (line 95). Does its own `loadState` + `settle` with the same inputs. Pure duplication: `tickCopingPath` calls `assembleSocialContextInputs` a second time (line 564), which is a pure function of tick state and returns identical results.

Additionally, `updateAndSave` at the learning step does another `loadState` for its compare-and-set retry loop.

## Design

### Single Per-Tick Settlement

Settlement stays in `EmotionRegulationTickParticipant.settleSituation()` where it already lives. The existing `SettledSituation` record already carries state, inputs, activations, rest, and attractors. The comment at line 387-389 already documents the intent: "settled once per fresh appraisal whether or not regulation then acts."

No new classes. No new tick participants. The settlement runs once per fresh appraisal (as it already does), and all consumers read from the stored result.

### Coping Consumes Attractors, Not Inputs

`CopingMicroLoop.execute()` API changes from:

```java
CopingState execute(AppraisalContext ctx, AppraisalResult result,
                    CopingDefaults defaults, DispositionAxes axes,
                    CognitiveLoadLevel load, String tenantId,
                    Map<String, Double> capsInputActivations)
```

to:

```java
CopingState execute(AppraisalContext ctx, AppraisalResult result,
                    CopingDefaults defaults, DispositionAxes axes,
                    CognitiveLoadLevel load, String tenantId,
                    List<CapsAttractor> settledAttractors)
```

`resolveCapsAttractor()` drops its `loadState` + `settle` and becomes a pure filter:

```java
private @Nullable CopingStrategy resolveCapsAttractor(List<CapsAttractor> attractors)
```

It filters for `COPING_ATTRACTOR_CATEGORY`, checks confidence threshold, checks dominance margin, and maps node ID to `CopingStrategy` enum. Same logic, no network access.

`tickCopingPath` changes:
- **Delete** `assembleSocialContextInputs(context)` call at line 564
- **Read** `settledSituation.attractors()` (or `List.of()` when `settledSituation` is null)
- **Pass** attractors to `copingMicroLoop.execute()`

### AgentCapsState Cache in SqliteCapsEngine

Add a `ConcurrentHashMap<String, AgentCapsState>` keyed by `tenantId:agentId` to `SqliteCapsEngine`.

- `loadState(tenantId, agentId)` — check cache first, read from SQLite on miss, populate cache
- `saveState(state)` — write to SQLite, update cache entry on success
- `updateAndSave(tenantId, agentId, update)` — read from cache (or SQLite on miss), apply update, write, update cache. The generation compare-and-set remains: a stale cache entry is detected by the SQLite write's generation check
- `initializeAgent(...)` — write to SQLite, populate cache

No change to `InMemoryCapsEngine` — it already uses a ConcurrentHashMap for state.

No change to `CapsEngine` SPI — the cache is an implementation detail of `SqliteCapsEngine`.

### Journal CapsSettled

`CognitionCore` journals `CapsSettled` alongside `AppraisalRecorded` and `RegulationDecided` (lines 510-520), reading from `regulationParticipant.settledSituation()`. This follows the existing pattern where the core journals entries after the tick, not the participants.

```java
if (regulationParticipant != null) {
    regulationParticipant.settledSituation(agentId, tenantId).ifPresent(settled ->
        cognitiveJournal.record(new CognitiveEntry.CapsSettled(
            tenantId, agentId, tickEventRef, clock.instant(),
            settled.inputs(),
            new CapsSettlingResult(settled.activations(), ...))));
}
```

`CapsSettlingResult` needs the iteration count and convergence type from `SettlingResult`. Currently `SettledSituation` stores `activations` and `attractors` but not convergence metadata. Add `convergenceType` (String) and `iterations` (int) fields to `SettledSituation`, populated from `SettlingResult` in `settleSituation()`.

## Changes Summary

| File | Change |
|------|--------|
| `EmotionRegulationTickParticipant.java` | Add `convergenceType`/`iterations` to `SettledSituation`. No other changes — settlement already works correctly. |
| `EmotionRegulationTickParticipant.java` | Delete second `assembleSocialContextInputs` call in `tickCopingPath` (line 564). Pass `settledSituation.attractors()` to coping. |
| `CopingMicroLoop.java` | Change `execute()` parameter from `Map<String, Double>` to `List<CapsAttractor>`. Simplify `resolveCapsAttractor` to pure filter. |
| `SqliteCapsEngine.java` | Add `ConcurrentHashMap` cache. Update `loadState`, `saveState`, `updateAndSave`, `initializeAgent`. |
| `CognitionCore.java` | Add `CapsSettled` journal entry alongside existing entries (~510-520). |
| Test files | Update `CopingMicroLoop` test calls for new parameter type. Add cache tests for `SqliteCapsEngine`. Add `CapsSettled` journaling assertion. |

## What Does NOT Change

- `CapsEngine` SPI — cache is internal to `SqliteCapsEngine`
- `InMemoryCapsEngine` — already uses in-memory map
- `AppraisalTickParticipant` — still classifies observation into input activations, unchanged
- `SituationalPersonalityParticipant` — already reads from `AppraisalAccessor.currentCapsActivations()`, which reads from regulation's `settledSituation`, unchanged
- `BehavioralSynthesisPhase` (consolidation) — settles independently for consolidation purposes, not per-tick, unchanged
- `CapsEngineContractTest` — contract doesn't cover caching (implementation detail)

## Testing

- **Unit:** `CopingMicroLoop` tests update to pass `List<CapsAttractor>` instead of raw inputs. Verify same coping strategy selection.
- **Unit:** `SqliteCapsEngine` cache tests — load populates cache, second load hits cache, saveState invalidates, updateAndSave uses cache, stale generation still detected.
- **Integration:** `CapsSettled` journal entry appears in tick output. Verify inputs and convergence metadata.
- **Longitudinal:** Existing longitudinal tests pass unchanged — they exercise the full tick pipeline and will detect behavioral drift.

## References

- `EmotionRegulationTickParticipant.java:177-192` — `settleSituation()` method
- `EmotionRegulationTickParticipant.java:387-389` — existing comment documenting single-settlement intent
- `EmotionRegulationTickParticipant.java:564` — duplicate `assembleSocialContextInputs` call
- `CopingMicroLoop.java:86-96` — `execute()` API
- `CopingMicroLoop.java:144-170` — `resolveCapsAttractor` with redundant loadState + settle
- `CognitionCore.java:510-520` — journaling pattern
- `CognitionCore.java:1556-1572` — `AppraisalAccessor` wiring (situational already reuses settlement)
- `SqliteCapsEngine.loadState()` — no cache, SQLite read per call
- `CognitiveEntry.java:72-74` — unused `CapsSettled` record
- `CapsSettlingResult.java:5-6` — unused result record
- casehubio/neocortex#712 — design review that found this
- casehubio/neocortex#1050 — related
