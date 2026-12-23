# Extend Entity Alias Registration and Wire Consumers

**Issue:** casehubio/neocortex#1416
**Date:** 2026-12-23
**Scale:** M/Med (upgraded from S/Med — includes wiring fixes)

## Problem

Entity alias registration covers only person-type nodes (surname + first-last from #1359). Organisations, places, concepts, projects, and activities get no aliases. Entity reference coverage on Darwin is 66% for named entities.

Additionally, four alias consumers are unwired:
- RetokenisationPhase passes `Set.of()` for aliases to `EntityIdentity.of()`
- EntityEnrichmentPhase stores LLM-extracted aliases as properties but never registers them
- ExperienceConsolidationPhase uses FTS instead of alias-aware `resolveNode()`
- EdgeInferencePhase.buildCandidates builds co-occurrence set from names only

The net effect: aliases are registered for people but invisible to entity tokenisation, edge creation, and co-occurrence counting. Only MergeDetectionPhase consumes them.

## Design

### Part 1: Extend Alias Registration (NodeImportPhase)

Extend `registerNamePartAliases` to handle all entity types. Each type gets a strategy method.

**Person** (existing, unchanged):
- Surname: last word
- First+last: for 3+ word names

**Organisation:**
- Drop leading "The" (case-insensitive) if remainder is 2+ words
- Drop trailing suffixes: Ltd, Inc, Company, Co, Society, Corporation, Corp, Association, Foundation, Institute
- Acronym from capitals: only if name has 3+ capitalised words and acronym is 2+ chars

**Place:**
- Drop leading qualifiers: "City of", "Port of", "Isle of", "County of", "Province of", "Republic of"
- Result must be 2+ chars

**Concept:**
- Drop leading articles + qualifiers: "the theory of", "the principle of", "the concept of", "the law of", "the idea of"
- Drop leading "the" if remainder is 2+ words

**Project:**
- Drop trailing version patterns: v\d+, \d+\.\d+, edition patterns
- Result must differ from original

**Activity:**
- No automatic aliases (gerund detection is unreliable without NLP)
- LLM-extracted aliases from EntityEnrichmentPhase cover this type

All aliases go through `registerIfUnambiguous` — existing collision guard.

### Part 2: Register LLM-Extracted Aliases (EntityEnrichmentPhase)

After storing the `entity.aliases` property (line ~150), iterate the comma-separated aliases and call `registerIfUnambiguous` for each. This registers aliases the LLM identified that rule-based strategies can't derive ("the Beagle" for "HMS Beagle").

`registerIfUnambiguous` is currently `private` in `NodeImportPhase`. Extract to a shared utility (package-level or static import) since EntityEnrichmentPhase needs it too. Both classes are in `io.casehub.neocortex.memory.seeding.engram`.

### Part 3: Wire RetokenisationPhase

Change `buildTrieFromGraph` to accept `MindMapStore` and `tenantId`. Bulk-load aliases into `Map<String, Set<String>>` (nodeId → aliases) in one pass over all entity nodes, following the proven pattern from `MergeDetectionPhase.bulkLoadAliases`.

Change `buildIdentity` signature from `private static EntityIdentity buildIdentity(MindMapNode node)` to accept the alias set for the node. Pass the aliases to `EntityIdentity.of()` instead of `Set.of()`.

`EntityIdentity.surfaceForms()` already emits aliases as variant `"other"` — no changes needed downstream.

### Part 4: Wire ExperienceConsolidationPhase

In `resolveEntityNode` (line ~429), try `store.resolveNode(name, null, tenantId)` first. If non-null, return its ID. Otherwise fall back to current FTS + substring logic.

### Part 5: Wire EdgeInferencePhase.buildCandidates

When building `nodeNamesLower`, also add each node's aliases (from `store.getAliases()`). Map each alias to the same node ID and name as the owning node. Bulk-load aliases once before the loop.

## Testing

- Extend `EngramImporterTest` with alias tests per entity type: organisation, place, concept, project
- Test alias collision guard across types (org alias colliding with person alias)
- Test EntityEnrichmentPhase registers LLM-extracted aliases
- Test RetokenisationPhase tokenises alias mentions in memory text
- Test ExperienceConsolidationPhase resolves entities by alias
- Test EdgeInferencePhase counts co-occurrences by alias
- Existing person alias tests unchanged
- Run DarwinGestationTest — measure entity reference coverage improvement (before/after)

## Acceptance

- Alias registration for organisations, places, concepts, projects (rule-based)
- LLM-extracted aliases registered for all types (EntityEnrichmentPhase)
- RetokenisationPhase tokenises alias mentions
- ExperienceConsolidationPhase resolves entities by alias
- EdgeInferencePhase counts co-occurrences by alias
- No alias collisions introduced
- Existing person alias tests still pass
- Entity reference coverage improvement measured on Darwin

## References

- `memory-seeding/.../engram/NodeImportPhase.java:84-104` — existing person alias registration
- `memory-seeding/.../engram/EntityEnrichmentPhase.java:134-165` — LLM alias property storage
- `mindmap-intelligence/.../consolidation/RetokenisationPhase.java:157-196` — buildTrieFromGraph + buildIdentity
- `mindmap-intelligence/.../consolidation/ExperienceConsolidationPhase.java:429-442` — resolveEntityNode
- `mindmap-intelligence/.../consolidation/EdgeInferencePhase.java:312-360` — buildCandidates
- `mindmap-intelligence/.../consolidation/MergeDetectionPhase.java:247-256` — bulkLoadAliases pattern
- `entity-token/.../EntityIdentity.java:30-54` — of() factory + surfaceForms()
- `memory-seeding/.../engram/EngramImporterTest.java:86-131` — existing alias tests
