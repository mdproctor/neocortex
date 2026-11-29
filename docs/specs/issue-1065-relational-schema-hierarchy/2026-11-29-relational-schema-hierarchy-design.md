# RelationalSchema Power-Asymmetry Dimension

**Issue:** casehubio/neocortex#1065
**Date:** 2026-11-29
**Status:** Design

## Problem

The `social_hierarchical` situational frame has `relational: none` — it cannot use persistent relational context as a gain. The `social_collaborative` and `social_competitive` frames both use relational trust (`{field: trust, transform: positive_part}` / `negative_part`) to amplify detection when the agent has an established relationship with the interlocutor. The hierarchical frame relies solely on per-turn CAPS situation inputs (`power_asymmetry`, `controlled`, `submission`) and mood dominance, which means hierarchical detection resets every interaction rather than building on established power relationships.

A teacher interacting with a student should have persistent hierarchical context — the agent *knows* this person is subordinate. Currently that knowledge exists nowhere in `RelationalSchema` and must be re-detected from scratch each turn.

## Scope

### In scope
- Add `powerAsymmetry` field to `RelationalSchema`
- Extend `SituationalEvidence` with `relationalPowerAsymmetry`
- Generalize `computeRelational()` to dispatch on the config's `field` value
- Wire `social_hierarchical` to `{field: powerAsymmetry, transform: positive_part}`
- Authored power-asymmetry via overlay node properties (biography import, manual seeding)
- Inferred power-asymmetry via CAPS input history in `RelationalSchemaEvolutionPhase`
- Unit tests for each changed component

### Out of scope
- Bidirectional power negotiation (each agent has its own perspectival overlay — asymmetric views are already handled by the overlay architecture)
- Power-asymmetry affecting trust evolution (follow-up if needed)
- LLM-based power inference (too expensive for consolidation-time use)

## Design

### 1. Data model: RelationalSchema

Add `powerAsymmetry` as a 7th field:

```java
public record RelationalSchema(
    String targetId,
    String role,
    double trust,            // [-1, 1]
    double intimacy,         // [0, 1]
    double utility,          // [0, 1]
    double powerAsymmetry,   // [-1, 1]: -1 = subordinate, 0 = peer, +1 = superior
    @Nullable String description
) { ... }
```

**Scale:** [-1, 1] consistent with trust. The sign encodes the direction of the asymmetry from the observer's perspective: positive means the observer perceives the other as having more power (superior), negative means less (subordinate). This is the observer's *perception* of the power differential, not an objective measure — different agents can perceive the same relationship differently via their perspectival overlays.

**Storage:** `rel.power-asymmetry` property on overlay nodes, alongside existing `rel.trust`, `rel.role`, etc. `fromProperties()` defaults to `0.0` (peer) when absent — existing overlays without power data are treated as peer relationships.

**Backward compatibility:** All existing `RelationalSchema` construction sites pass `0.0` for the new field. `fromProperties()` handles missing `rel.power-asymmetry` gracefully.

### 2. SituationalEvidence extension

Add `relationalPowerAsymmetry` alongside `relationalTrust`:

```java
public record SituationalEvidence(
    Map<String, Double> situationInputActivations,
    Map<String, Double> capsMediating,
    Map<String, Double> capsRestReference,
    Map<String, Double> secDimensions,
    double moodPleasure,
    double moodArousal,
    double moodDominance,
    double relationalTrust,
    double relationalPowerAsymmetry,  // NEW
    boolean hasInterlocutor
) { ... }
```

Builder gains `powerAsymmetry(double)` method. `empty()` returns `Double.NaN` for both relational fields.

### 3. SituationalDetector: generalized computeRelational

Currently `computeRelational()` ignores `RelationalConfig.field()` and always reads `relationalTrust()`. Fix to dispatch on the field name:

```java
private double computeRelational(ModeDetectionConfig modeConfig, SituationalEvidence evidence) {
    if (modeConfig.relational() == null) return 0;
    if (!evidence.hasInterlocutor()) return 0;
    double value = switch (modeConfig.relational().field()) {
        case "trust" -> evidence.relationalTrust();
        case "powerAsymmetry" -> evidence.relationalPowerAsymmetry();
        default -> Double.NaN;
    };
    if (Double.isNaN(value)) return 0;
    return Math.max(0, Math.min(1, modeConfig.relational().transform().apply(value)));
}
```

### 4. YAML config update

```yaml
social_hierarchical:
    group: social
    exogenous:
      - {source: situation_input, nodes: [power_asymmetry, controlled, submission], aggregate: max, weight: 0.7}
      - {source: caps_mediating, nodes: [self_efficacy], aggregate: max, transform: drop_from_rest, weight: 0.3}
    endogenous:
      - {source: mood, axis: dominance, transform: negative_part, weight: 1.0}
    relational: {field: powerAsymmetry, transform: positive_part}   # was: none
    threshold_on: 0.50
    threshold_off: 0.42
    fade_tau: PT30M
```

**Transform rationale:** `positive_part` means the relational gain activates when `powerAsymmetry > 0` (the other person is perceived as superior). This amplifies hierarchical frame detection when the agent is interacting with someone they perceive as an authority — which is the primary use case for the hierarchical frame (deference, compliance, submission responses).

An agent who perceives themselves as the authority (`powerAsymmetry < 0`) gets no relational boost to hierarchical detection from this channel. This is intentional — the dominant party's experience is better captured by the competitive frame's negative-trust channel or by exogenous CAPS inputs.

### 5. Evidence population: SituationalPersonalityParticipant

In `buildEvidence()`, read `powerAsymmetry` from the same overlay that provides trust:

```java
if (context.targetAgentId() != null) {
    double trust = trustAccessor != null
            ? trustAccessor.trust(agentId, context.targetAgentId(), tenantId)
            : 0.0;
    double power = powerAccessor != null
            ? powerAccessor.powerAsymmetry(agentId, context.targetAgentId(), tenantId)
            : 0.0;
    builder.interlocutor(trust, power);
}
```

The power value comes from the same overlay node that provides trust. `UserModelOrchestrator` already resolves the overlay for `relationalTrust()` — extend it with a `relationalPowerAsymmetry()` method that reads `rel.power-asymmetry` from the same overlay node. No new accessor interface needed.

### 6. Authored sourcing

Power-asymmetry values enter the system the same way trust does — as properties on perspectival overlay nodes in the PERSON subgraph:

- **Biography import:** `PersonalityProfileHandler` (or equivalent) writes `rel.power-asymmetry` when the biography specifies a power relationship (e.g., `relationships: [{target: "alice", role: "subordinate", powerAsymmetry: 0.7}]`)
- **Manual seeding:** Direct property writes on overlay nodes via `MindMapStore.updateNode()`
- **ConversationBridge:** When relationship metadata is extracted from conversation text, power signals can be written alongside trust

### 7. Inferred sourcing: RelationalSchemaEvolutionPhase

Extend `updateSchema()` to compute a power-asymmetry delta from CAPS input history:

1. Query experience memories for the target interlocutor (same query already used for trust delta computation)
2. For each memory, check if CAPS input activations are stored as attributes (they are, via `ExperienceAttributeKeys`)
3. Extract `power_asymmetry`, `controlled`, and `submission` activation values
4. Compute a directional power signal: `powerSignal = power_asymmetry - submission` (high power + low submission → agent feels superior; low power + high submission → agent feels subordinate)
5. Apply EMA smoothing: `newPower = α * powerSignal + (1 - α) * currentPower`, where α matches the existing trust formation rate
6. Clamp to [-1, 1] and write to `rel.power-asymmetry`

**Key constraint:** Only update when CAPS input data is present in the memories. If no power-related CAPS inputs were recorded (e.g., purely collaborative interactions with no power dynamics), the power-asymmetry remains at its current value (authored baseline or 0.0).

### 8. SocialContextInputComputer integration

`computePowerAsymmetry()` currently derives power from mood dominance alone. With relational power available, it should use the persistent relational value as a baseline that mood modulates:

```java
public double computePowerAsymmetry(double moodDominance, double relationalPower) {
    double persistent = relationalPower;  // [-1, 1] from overlay
    double transient_ = moodDominance;    // [-1, 1] from current mood
    return clamp01((persistent + transient_ + socialComparisonBias) / 3.0);
}
```

This provides a stable hierarchical signal (from established relationships) that short-term mood can amplify or dampen.

## Testing

### Unit tests

1. **RelationalSchema** — `fromProperties()` with and without `rel.power-asymmetry`, default to 0.0, clamping
2. **SituationalDetector** — `computeRelational()` dispatches correctly on "trust" and "powerAsymmetry" field names
3. **SituationalEvidence.Builder** — `interlocutor(trust, power)` populates both fields
4. **RelationalSchemaEvolutionPhase** — power-asymmetry inference from CAPS input attributes: memories with high `power_asymmetry` input shift the value positive; memories with high `submission` shift it negative; memories without power inputs leave it unchanged
5. **SocialContextInputComputer** — persistent + transient power composition

### Integration test

An end-to-end test that:
1. Creates two agents with an authored power relationship (manager/report)
2. Runs a tick with the subordinate agent interacting with the manager
3. Verifies `social_hierarchical` frame detects with relational gain > 0
4. Verifies the same interaction without the power relationship produces lower hierarchical intensity

## Cross-cutting

### Existing tests
- `SituationalDetectorTest` — existing tests continue to pass (collaborative/competitive relational gains unchanged)
- `RelationalSchemaEvolutionPhaseTest` — existing trust evolution tests unchanged

### Observability
- `DetectionResult` already carries `relMap` per mode — the hierarchical mode's relational gain will appear in traces
- No new observability infrastructure needed

## References

- `RelationalSchema.java` (cognitive-index) — data model
- `SituationalDetector.java:94-100` — hardcoded trust in `computeRelational()`
- `SituationalEvidence.java` — evidence record
- `SituationalPersonalityParticipant.java:207-227` — evidence builder
- `situational-personality.yaml:56` — `social_hierarchical` with `relational: none`
- `SocialContextInputComputer.computePowerAsymmetry()` — mood-only power computation
- `RelationalSchemaEvolutionPhase.java` — consolidation-time schema evolution
- `#477 spec` (workspace) — original relational schema design
- `#712` — situational personality system
