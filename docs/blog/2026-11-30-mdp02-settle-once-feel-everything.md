---
layout: post
title: "Settle Once, Feel Everything"
date: 2026-11-30
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [cognition, caps, mindmap, extraction, pad, performance]
---

# Settle Once, Feel Everything

Two changes today that look unrelated but share a premise: the cognitive pipeline should do each thing once, and the result should reach everywhere it matters.

## The settlement that happened three times

The CAPS network — Mischel and Shoda's cognitive-affective processing system, the topology that maps situations to behavioral responses — was being settled multiple times per tick with identical inputs. `EmotionRegulationTickParticipant` settled it once to pick a regulation strategy. Then `CopingMicroLoop` assembled the same social context inputs independently and settled again to pick a coping strategy. Then `updateAndSave` loaded the state again for learning. Each `loadState` was a SQLite read with no cache. A tick with both regulation and coping did 3–7 database reads for the same agent state.

The fix was straightforward once I traced the code paths. `SituationalPersonalityParticipant` had already been refactored to reuse regulation's settlement — the pattern existed, it just hadn't been applied to coping. The key insight was that coping and regulation are mutually exclusive paths, not sequential ones. They both look at the same situation. Coping doesn't need to settle the network; it needs the attractors from a settlement that already happened.

![CAPS settlement consolidation — before and after](images/caps-settlement-before-after.svg)

`CopingMicroLoop` now takes `List<CapsAttractor>` instead of `Map<String, Double>` input activations. Its `resolveCapsAttractor` method went from loading state, settling the network, and filtering attractors to just filtering attractors. The `CapsEngine` field and import are gone. The coping loop no longer knows the CAPS engine exists — it just sees the attractors and picks the strongest coping candidate.

`SqliteCapsEngine` got a `ConcurrentHashMap` cache: load from SQLite on miss, update on write success, evict on rollback. The cache sits inside the existing `withAgentLock` serialization boundary, so the invalidation logic is simple.

We also wired up `CognitiveEntry.CapsSettled` — the journal entry type that had been defined with `CapsSettlingResult` months ago but never connected. Each settlement now produces a journal record with inputs, activations, convergence type, and saturation ratio.

## The entities that couldn't feel

`MindMapNode` has carried `pleasure()`, `arousal()`, `dominance()` since the PAD work landed. `AffectTrajectoryDecorator` fires on any node's PAD change. `ModulationFactors.moodCongruence()` reads entity PAD for retrieval modulation. The infrastructure was type-agnostic from the start.

But `MindMapExtractor` — the LLM extraction pipeline that creates and updates entities from conversation — never asked for PAD. The extraction prompt's JSON schema had `name`, `type`, `properties`, `confidence`. No affect. `ParsedEntity` had no PAD fields. Every entity, regardless of affective significance, was created with `null, null, null` for pleasure, arousal, dominance.

The result: 7 out of 276 entities in the biographical corpus had PAD values (all persons, set by biography handlers). La Casa Azul — Frida's home, her refuge — had no affective signature. The hospital — the place she associated with pain and loss of control — was affectively invisible. These entities couldn't participate in mood-congruent retrieval because `moodCongruence()` returns 1.0 for null PAD. No boost, no attention, nothing.

The fix was to close the gap between what the data model supports and what the extraction pipeline produces. `ParsedEntity` gained three nullable `Double` fields. `ExtractionJsonParser` got `extractDoubleFromObject()` to parse the optional `pad` JSON object (with clamping to [-1, 1] — LLM hallucinations shouldn't corrupt entity state). The extraction prompt now asks: if the text conveys how the subject feels about an entity, include PAD. If neutral, omit it.

For existing entities that get re-mentioned, the extracted PAD flows through `NodeUpdate` — which triggers `AffectTrajectoryDecorator`, recording the change as a domain="affect" memory. The trajectory builds naturally from there. For neutral re-mentions, null PAD passes through as "don't change" — the existing affect stays.

The chicken-and-egg problem was real: without extraction seeding the first PAD value, entities never enter the affect tracking pipeline. No initial PAD means no trajectory decorator firing, which means no affect memories, which means derivation from memories has nothing to derive from. Extraction is the bootstrap.
