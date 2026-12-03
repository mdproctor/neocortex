---
layout: post
title: "Instinct Without Autobiography"
date: 2026-12-03
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [cognition, personality, template-extraction, schemas, mindmap]
series: issue-499-behavioural-template-ext
---

# Instinct Without Autobiography

The cognitive extraction pipeline processes a biography and produces rich cognitive data: PAD values, OCC emotions, SEC appraisals, CAPS patterns, cognitive distortions, drive profiles. All of it is tied to specific memories. "Diego betrayed me" carries a 0.9 abandonment-threat weighting in its SEC dimensions, an all-or-nothing distortion tag, and a withdrawal-then-approach action tendency. The data is accurate. It's also someone's private life.

The question that opens #499: can you separate the instincts from the autobiography? Can a new avatar "feel like" this person — catastrophize the same way, approach obstacles with the same defiance, form the same kind of intense bonds — without knowing why?

The answer is a three-tier model.

![Three-tier personality template](images/2026-12-03-three-tier-template.svg)

## Three Tiers of Personality

**Tier 3** is memories — specific biographical events with their full cognitive enrichment. These never leave the source corpus. The new avatar builds its own Tier 3 through its own experience.

**Tier 2** is schemas — generalised prose propositions derived from memory patterns. Not "Diego betrayed me" but "I weight abandonment threats heavily because repeated experiences taught me that trusted people leave." Six types: formative schemas, relational templates, appraisal biases, drive narratives, distortion tendencies, behavioural patterns. Each one captures a transferable instinct without the autobiographical anchor.

**Tier 1** is disposition — the numeric axes that drive the cognitive engine. Five values (socialOrient, ruleFollowing, riskAppetite, autonomy, conflictMode) feed `CognitiveDerivationEngine`'s fifteen derivation pathways, producing everything from personality weights to mood baselines to appraisal thresholds. Tier 1 is derived from Tier 2 — the schemas are what the disposition describes.

The separation matters because each tier has different lifecycle properties. Memories are fixed records. Schemas are revisable beliefs — `BeliefRevisionPhase` already knows how to detect contradictions and supersede beliefs, so schemas slot into the same mechanism. Disposition drifts gradually through `PersonalityStateIntegrator`'s spring-damped model. A template carries Tiers 1 and 2. The avatar evolves both through new experience.

## What Got Built

The design review surfaced things I hadn't considered. The original plan had schemas extending `CognitiveDefaultsRegistry` — the YAML-based profile loader. Claude's review caught the category error: `CognitiveDefaults` is static configuration loaded at startup. Schemas are runtime-evolved data revised by `BeliefRevisionPhase`. Putting mutable state in a hot-reloadable config format means `CognitiveProfileWatcher` could overwrite live-evolved schemas with stale YAML on every file change. The fix was clean — schemas flow through `BiographyProfile` and the `BiographyHandler` SPI, like every other import artifact. Static config stays static. Import data stays import data.

The review also eliminated a parallel disposition mutation path. I'd proposed a new `SchemaDispositionRecalculationPhase` that would recalculate disposition when schemas change. But `DispositionEvolutionPhase` already handles the full pipeline — signal accumulation, health probing, spring-damped transitions, reversal detection, audit trails. A second phase writing to the same disposition would have created two independent mutation paths with no coordination. Instead, `BeliefRevisionPhase` emits disposition signals via `DispositionSignalWriter.enqueue()` when it supersedes a schema, and the existing pipeline handles the rest.

One asymmetry needed explicit documentation: schema-originated signals bypass the authored-profile filter that interaction signals pass through. Interaction signals are filtered against the authored disposition profile — only terms the profile declares get through. But schema revision can introduce personality dimensions not present in the original authored profile. Those new terms accumulate as drift in `DispositionSignalStore`, which is the correct behaviour for structural personality change. Without documenting this, an implementer might add the filter and silently block schema-driven evolution.

The implementation covers five batches. The foundation: `SubgraphTypes.COGNITIVE_SCHEMA` in mindmap-api, the `Schemalike` trait interface and `SchemalikeTraitRule` in mindmap-intelligence, and the full `CognitiveSchemaHandler` import path in memory-seeding. Template YAML can be imported and schema nodes appear in the COGNITIVE_SCHEMA subgraph with correct traits, properties, and inter-schema edges.

## Schema Revision

Schemas have higher inertia than individual beliefs — a single contradicting experience shouldn't revise "I catastrophize abandonment." `BeliefRevisionPhase` now scans `COGNITIVE_SCHEMA` subgraphs alongside cognitive subgraphs. The difference is the threshold: schemas require at least three contradicting evidence pieces (configurable via `BeliefRevisionConfig.schemaMinContradictions`) before supersession. Individual beliefs still use single-contradiction confidence decay. The threshold shapes how quickly a template avatar's personality can evolve — too low and the instincts are fragile; too high and the avatar is stuck in its original patterns regardless of new experience.

On supersession, the phase emits disposition signals via `DispositionSignalWriter.enqueue()`, extracting terms from schema properties: `driveAxis`, `distortionType`, and `secBias.*` keys. The existing `DispositionEvolutionPhase` handles the rest.

## Extraction Script

The Python Phase 3 script (`extract_template.py`) closes the pipeline from enriched corpus to importable template. `aggregate_patterns()` computes dominant emotions, SEC biases, distortion frequencies, drive profiles, and action tendencies across all memories. `derive_schemas()` generates generalised prose schemas via LLM, then `scrub_proper_nouns()` runs a regex-based NER pass as the second privacy layer behind LLM generalisation. `derive_disposition()` maps schemas to the five disposition axes and PID-5 facets. `export_template()` writes BiographyProfile-format YAML ready for `CognitiveSchemaHandler` import.

The NER scrubbing is regex-based — an allowlist of common sentence-start words, with everything else that matches the capitalised-word pattern replaced. Whether the catch rate is sufficient for a privacy-critical path will need measurement with real corpus data. The LLM generalisation is the primary layer; NER is defence-in-depth.
