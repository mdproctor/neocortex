# PAD on Non-Person Entities

**Issue:** casehubio/neocortex#548
**Branch:** issue-548-pad-on-non-person-entities
**Parent:** #538

## Problem

Entity PAD (pleasure/arousal/dominance) only appears on person entities. Places (La Casa Azul, Coyoacán), activities (painting), and concepts (Mexican identity) carry strong affective significance for the subject but have no PAD values. Without PAD, these entities get no affect-driven retrieval boost (`ModulationFactors.moodCongruence()` returns 1.0 for null PAD) and cannot participate in mood-congruent attention.

The data model already supports PAD on any entity type — `MindMapNode`, `NodeInput`, and `NodeUpdate` all carry `Double pleasure/arousal/dominance`. Downstream consumers (`AffectTrajectoryDecorator`, `ModulationProfiles.NODE`, `GoalAffectPhase`) are type-agnostic. The gap is in `MindMapExtractor`: the extraction prompt doesn't request PAD, `ParsedEntity` has no PAD fields, and `applyExtraction()` passes null for all three values.

## Design

### Extend the extraction prompt

Add an optional `pad` field to the entity JSON schema in `MindMapExtractor.SYSTEM_PROMPT`:

```json
"entities": [
  {
    "name": "...",
    "type": "...",
    "properties": {},
    "confidence": "STATED|INFERRED|SPECULATED",
    "pad": {"pleasure": 0.7, "arousal": 0.3, "dominance": 0.5}
  }
]
```

Add a rule to the prompt: "For each entity, if the text conveys how the subject feels about it (affection, fear, admiration, discomfort, etc.), include a `pad` object with pleasure, arousal, and dominance in [-1, 1]. Omit `pad` for neutral mentions where no affect is expressed."

The LLM should only produce PAD when affect is inferable from context. "I went to the hospital" → no PAD. "The hospital was my prison" → low pleasure, high arousal, low dominance.

### Add PAD to ParsedEntity

Extend the record with three nullable fields:

```java
public record ParsedEntity(
    String name,
    String type,
    Map<String, String> properties,
    ConfidenceOrigin origin,
    Double pleasure,
    Double arousal,
    Double dominance
) {}
```

The JSON parser must handle the optional `pad` object — when absent, all three values are null.

### Pass PAD through in applyExtraction

**New entities (line 412-417):** Pass `ParsedEntity` PAD values to `NodeInput`:

```java
newNodeInputs.add(new NodeInput(
        pe.name(), sgId,
        biasedConfidence(pe.origin(), nodeBias, now),
        "llm-extraction", null, null, null, null,
        pe.pleasure(), pe.arousal(), pe.dominance(),
        nodeProps, principalId, null));
```

**Existing entities (line 397-409):** When `ParsedEntity` has non-null PAD, pass it through the `NodeUpdate`:

```java
store.updateNode(existing.id(),
                 new NodeUpdate(null, null,
                                null, null, null, null, null, null,
                                pe.pleasure(), pe.arousal(), pe.dominance(),
                                updateProps, null), tenantId);
```

When PAD is null (neutral mention), the `NodeUpdate` passes `null` for all three — which means "don't change" (the existing PAD stays).

This triggers `AffectTrajectoryDecorator` on PAD changes, recording domain="affect" memories and building the entity's affect trajectory automatically.

### Update the JSON parser

`MindMapExtractor.parse()` deserializes the LLM response into `ParsedExtraction`. The JSON parsing code must extract the optional `pad` object from each entity and map it to the new `ParsedEntity` fields. When the `pad` key is absent or the entity has no affective significance, the fields remain null.

## What Does NOT Change

- `MindMapNode` / `NodeInput` / `NodeUpdate` — PAD fields already exist
- `AffectTrajectoryDecorator` — already fires for all entity types
- `ModulationFactors` / `ModulationProfiles` — already consume entity PAD type-agnostically
- `GoalAffectPhase` — already sets PAD on non-person entities (goals)
- `ConversationBridge` — creates initial placeholder nodes; PAD comes from extraction
- Biography handlers — `PlaceHandler` already supports PAD; `ActivityHandler` gap is a separate fix (re-extraction via #1158)

## Changes Summary

| File | Change |
|------|--------|
| `MindMapExtractor.java` | Add `pad` to SYSTEM_PROMPT JSON schema + extraction rules |
| `ParsedEntity.java` | Add `Double pleasure/arousal/dominance` fields |
| `MindMapExtractor.java` | Update JSON parsing in `parse()` to extract `pad` object |
| `MindMapExtractor.java` | Pass PAD in `applyExtraction()` for new and existing entities |
| Test files | Update `ParsedEntity` construction, add PAD extraction/application tests |

## Testing

- **Unit:** `MindMapExtractor.parse()` correctly deserializes entities with and without PAD
- **Unit:** `applyExtraction()` sets PAD on new nodes when `ParsedEntity` has PAD values
- **Unit:** `applyExtraction()` updates PAD on existing nodes when `ParsedEntity` has PAD values
- **Unit:** `applyExtraction()` does not overwrite PAD on existing nodes when `ParsedEntity` has null PAD
- **Integration:** `AffectTrajectoryDecorator` fires when extraction updates PAD on an existing entity

## References

- `MindMapExtractor.java:51-89` — SYSTEM_PROMPT (no PAD in schema)
- `MindMapExtractor.java:412-417` — new entity NodeInput creation (null PAD)
- `MindMapExtractor.java:397-409` — existing entity NodeUpdate (no PAD)
- `ParsedEntity.java:7-12` — current record (no PAD fields)
- `NodeInput.java:19-21` — PAD fields already present
- `NodeUpdate.java:18-20` — PAD fields already present
- `AffectTrajectoryDecorator.java` — fires on any PAD change, type-agnostic
- `ModulationFactors.java:48-67` — null PAD → no mood-congruence boost
- `GoalAffectPhase.java` — demonstrates non-person PAD pattern
- `PlaceHandler.java:54-56` — biography PAD pattern for places
- casehubio/neocortex#538 — parent epic
- casehubio/neocortex#1158 — re-extraction for corpus backfill
