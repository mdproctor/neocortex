# Behavioural Template Extraction — Design Spec

**Issue:** casehubio/neocortex#499
**Branch:** issue-499-behavioural-template-ext
**Date:** 2026-12-03

## Overview

Extract a reusable personality template from a processed biography that captures HOW someone thinks, feels, and reacts — without carrying any of their actual memories. The template creates a blank avatar with the source person's instincts that can evolve through new experience.

## Three-Tier Model

### Tier 3: Memories (NOT transferred)

Specific biographical events with full cognitive enrichment. These stay in the source corpus and are never transferred to the template avatar. The avatar builds its own Tier 3 through new experiences.

### Tier 2: Schemas (transferred, revisable)

Generalised prose propositions derived from memory patterns. Six schema types:

| Type | Example | Aggregated from |
|---|---|---|
| Formative schema | "Physical limitation can be transcended through creative expression" | Formative experience patterns |
| Relational template | "I form intense dependent bonds with dominant partners, oscillating between devotion and autonomy assertion" | Relationship event patterns |
| Appraisal bias | "I weight abandonment threats heavily because repeated experiences taught me that trusted people leave" | SEC dimension averages across memories |
| Drive narrative | "My competence drive is fueled by defiance — proving capability despite external doubt" | Drive impact aggregation |
| Distortion tendency | "Under stress I see situations as total triumph or total failure" | Cognitive distortion frequencies |
| Behavioural pattern | "When threatened I withdraw first, then counter-attack from a position of creative strength" | CAPS attractor patterns + action tendencies |

Schemas live in a COGNITIVE_SCHEMA MindMap subgraph with Schemalike trait. They are revisable via BeliefRevisionPhase — new experience can contradict or reinforce them.

### Tier 1: Disposition Axes (transferred, derived from schemas)

Numeric configuration driving the cognitive engine. Derived from schemas: 5 disposition axes (socialOrient, ruleFollowing, riskAppetite, autonomy, conflictMode) feed CognitiveDerivationEngine's 15+ derivation pathways to produce PersonalityWeights, MoodBaseline, AppraisalWeights, CbrStrategy, GraphStructure, ExtractionBias, HabituationConfig, and RecurringThoughtConfig. These are runtime parameters.

## Pipeline Architecture

The extraction pipeline extends the cognitive workbench with Phase 3:

```
Phase 1:  chunk → extract_structure → nlp_extract
Phase 2a: enrich_cognitive (per-memory PAD/OCC/SEC/CAPS/distortions)
Phase 2b: enrich_entity (drives, CAPS patterns, goals, relationships, disposition)
Phase 3:  extract_template (NEW — aggregate → schemas → disposition → YAML)
```

### Phase 3 Sub-Steps

#### 3.1 Aggregate

Across all enriched memories in corpus.json, compute:

- **Dominant OCC emotions** — frequency + average intensity per emotion type
- **Dominant action tendencies** — frequency + average readiness per tendency
- **Average SEC bias** — per dimension (8 SEC dimensions + optional self-agency/other-agency)
- **Dominant cognitive distortions** — frequency + triggering contexts
- **Drive profile** — average impact per axis (curiosity/competence/affiliation/autonomy)
- **CAPS pattern summaries** — from entity-level enrichment data
- **Formative experience themes** — clustering similar formative memories by content overlap

#### 3.2 Derive Schemas

LLM pass: given aggregated patterns, generate 15-25 generalised schemas across the six types. The LLM prompt explicitly instructs stripping all names, dates, places, and specific biographical events.

**Privacy validation (defense-in-depth):** Output is validated by NER scrubbing that flags remaining proper nouns, dates, and place references. Schemas failing NER validation are re-derived with a varied prompt strategy (different aggregation window or instruction emphasis) to avoid convergence on the same privacy leak.

#### 3.3 Derive Disposition

LLM pass: given the derived schemas, map to:

- 5 disposition axes with canonical vocabulary terms (via DispositionVocabulary)
- PID-5 facet estimates derived from schema content
- Preliminary AppraisalWeights direction from appraisal-bias schemas

#### 3.4 Export

Produce template YAML in BiographyProfile format with three entry types:

- `cognitive-schema` entries — Tier 2 schemas with type, text, confidence, related schemas
- `disposition-profile` entry — Tier 1 disposition axes + PID-5 facets
- `entity-enrichment` entry — CAPS patterns, drive baselines, behavioural attractors

## Template YAML Format

The template is a BiographyProfile YAML file importable by BiographyImportRunner:

```yaml
template:
  name: <template-name>
  source: biographical-extraction
  version: 1

entries:
  - type: cognitive-schema
    schemas:
      - schemaType: formative
        text: "<generalised prose proposition>"
        confidence: 0.85
        origin: INFERRED
        relatedSchemas: ["<id-ref>"]

      - schemaType: appraisal-bias
        text: "<generalised appraisal pattern>"
        confidence: 0.75
        origin: INFERRED
        secBias:
          relevance: 0.9
          controllability: 0.3

      - schemaType: drive-narrative
        text: "<generalised drive pattern>"
        confidence: 0.80
        origin: INFERRED
        driveAxis: competence

      - schemaType: distortion-tendency
        id: <local-id>
        text: "<generalised distortion pattern>"
        confidence: 0.70
        origin: INFERRED
        distortionType: all-or-nothing
        frequency: 0.73

      - schemaType: behavioural-pattern
        text: "<generalised response pattern>"
        confidence: 0.75
        origin: INFERRED
        capsPattern: "<pattern-label>"
        actionTendencies: [avoidance, approach]

  - type: disposition-profile
    axes:
      socialOrient: <canonical-term>
      ruleFollowing: <canonical-term>
      riskAppetite: <canonical-term>
      autonomy: <canonical-term>
      conflictMode: <canonical-term>
    pid5:
      emotionalLability: <0-1>
      anxiousness: <0-1>
      # ... remaining facets

  - type: entity-enrichment
    driveBaselines:
      curiosity: <0-1>
      competence: <0-1>
      affiliation: <0-1>
      autonomy: <0-1>
    capsPatterns:
      - pattern: "<generalised pattern description>"
        frequency: <count>
    behavioralAttractors:
      - name: <attractor-name>
        trigger: "<generalised trigger>"
        response: "<generalised response>"
        strength: <0-1>
```

## Java-Side Import

The template flows through BiographyImportRunner using existing and new handlers:

| Layer | Handler | What it does |
|---|---|---|
| 7 | CognitiveSchemaHandler (NEW) | Creates Schemalike nodes in COGNITIVE_SCHEMA subgraph with confidence, schema type trait, and inter-schema edges |
| 7 | EntityEnrichmentHandler (existing) | Seeds CAPS patterns, drive baselines, behavioural attractors. Initialises CAPS weights via capsEngine.initializeAgent() |
| 7 | DispositionProfileHandler (existing) | Seeds disposition axes into CognitiveDefaults |

After import, BiographyImportRunner completes normally. The first consolidation cycle runs BehavioralSynthesisPhase which settles CAPS from the seeded patterns, producing BEHAVIORAL subgraph attractors. This refines the LLM-derived disposition without any special settling pass — it is the normal consolidation path.

### CognitiveSchemaHandler

New BiographyHandler implementation at layer 7. For each schema entry:

1. Creates a MindMapNode in the COGNITIVE_SCHEMA subgraph
2. Assigns the Schemalike trait with schema type metadata
3. Sets confidence and origin from the YAML
4. Creates inter-schema edges from relatedSchemas references
5. Stores supplementary data (secBias, driveAxis, distortionType, capsPattern, actionTendencies) as node properties

## Schema Revision at Runtime

### Revision Flow

1. Avatar has new experiences — stored as Tier 3 memories normally
2. ExperienceConsolidationPhase graduates patterns to COGNITIVE subgraph
3. BeliefRevisionPhase (extended) scans both COGNITIVE and COGNITIVE_SCHEMA subgraphs
4. For Schemalike nodes: requires pattern-based contradiction — multiple pieces of evidence contradicting the schema, not a single data point (schemas have higher inertia than individual beliefs)
5. Contradicted schemas are superseded with a revised version; reinforced schemas get confidence boost
6. When a schema is superseded, BeliefRevisionPhase calls DispositionSignalWriter.enqueue() with the affected disposition terms
7. DispositionEvolutionPhase picks up these signals during its next reflection tick — evaluates via probe/evaluate/commit cycle, applies spring-damped transition

### BeliefRevisionPhase Extension

The extension requires:

- Subgraph type filter: scan "cognitive-schema" subgraphs in addition to "cognitive"
- Trait filter: recognise Schemalike nodes alongside Belieflike nodes
- Contradiction threshold: schema-specific — require pattern of evidence (configurable minimum contradicting memories, default 3) rather than single contradiction
- Signal emission: on schema supersession, extract disposition terms from the schema's content and emit via DispositionSignalWriter.enqueue()

### Signal Path Asymmetry (D7)

Schema-originated disposition signals bypass the authored-profile filter that interaction-originated signals (via DispositionSignalRecorder) pass through. This is intentional: schema revision can introduce personality dimensions not present in the original authored profile. Unrecognised terms accumulate in DispositionSignalStore and register as drift when DispositionHealth.probe() evaluates the descriptor. This is the correct behaviour for structural personality change.

The asymmetry must not be accidentally removed — the implementation must not add the authored-profile filter to the schema signal path.

## Module Changes

### mindmap-api

- Add `SubgraphTypes.COGNITIVE_SCHEMA = "cognitive-schema"` constant

### mindmap-intelligence

- Add `Schemalike` trait interface: `schemaType()`, `sourceTemplate()`, `relatedSchemaIds()`
- Add `SchemalikeTrait Rule` — assigns Schemalike trait to nodes in COGNITIVE_SCHEMA subgraph

### memory-seeding

- Add `CognitiveSchemaEntry` record to BiographyProfile model
- Register `cognitive-schema` in BiographyTemplateTypes (layer 7)
- Add `CognitiveSchemaHandler` (BiographyHandler implementation)

### cognition

- Extend BeliefRevisionPhase — scan COGNITIVE_SCHEMA subgraph, handle Schemalike nodes with pattern-based contradiction logic, emit disposition signals on supersession

### Python (casehub-mosaic)

- Add `extract_template.py` — Phase 3 script in cognitive-workbench/scripts/

## Privacy

Two-stage defense-in-depth:

1. **LLM generalisation pass** — explicit instruction to strip all names, dates, places, specific events from schema text
2. **NER validation scrubbing** — flags remaining proper nouns, dates, place references in generated schemas

Schemas failing NER validation are re-derived with a varied prompt strategy (different aggregation window or instruction emphasis) to avoid convergence on the same privacy leak.

## Per-Agent Schema Scope (D8)

Schemas are per-agent — each agent's template produces its own schema instances in its own COGNITIVE_SCHEMA subgraph. No shared schema library across agents. Common schema labels (distortion types, bias categories) are vocabulary concerns handled by the existing MindMapVocabulary/trait system, not shared schema objects.

## Testing

- `extract_template.py` unit tests with a small test corpus
- `CognitiveSchemaHandler` test — round-trip: YAML import → verify COGNITIVE_SCHEMA subgraph nodes with correct traits, properties, and edges
- BeliefRevisionPhase extension test — schema contradiction detection with pattern-based threshold (verify single contradiction does not supersede, multiple do)
- Disposition signal emission test — verify DispositionSignalWriter.enqueue() called on schema supersession with correct terms
- Integration test — full pipeline: template YAML → import → new experience → schema revision → disposition signal emission
- Privacy validation test — NER scrubbing catches injected proper nouns in schema text

## What Does NOT Change

- CognitiveDefaultsRegistry — not involved (templates are import data, not config)
- CognitiveProfileWatcher — not involved
- DispositionEvolutionPhase — unchanged, receives new signal source
- PersonalityStateIntegrator — unchanged
- CAPS engine — unchanged (existing initializeAgent + learning handles everything)
- CognitiveDerivationEngine — unchanged (derives from disposition axes as before)

## Documentation Updates

- Update `docs/guides/contributor-guide.md` — COGNITIVE_SCHEMA subgraph, Schemalike trait, CognitiveSchemaHandler
- Update extraction methodology doc — Phase 3 coverage
- Update field registry (#514) — new schema fields
- Update CLAUDE.md module structure — CognitiveSchemaHandler in memory-seeding, Schemalike in mindmap-intelligence

## References

- casehubio/neocortex#499 — issue
- casehubio/neocortex#468 — cognitive extraction pipeline
- casehubio/neocortex#514 — field registry
- BehavioralSynthesisPhase.java (mindmap-intelligence) — CAPS attractor crystallisation
- BeliefRevisionPhase.java (cognition) — belief contradiction detection
- DispositionSignalWriter.java (cognition) — signal-based disposition evolution
- DispositionEvolutionPhase.java (cognition) — disposition evolution pipeline
- PersonalityStateIntegrator.java (cognition) — spring-damped personality drift
- CapsWeightUpdater.java (caps-engine) — CAPS learning delta rule
- DispositionWeightMapper.java (caps-engine) — disposition → CAPS weight initialisation
- CognitiveDerivationEngine.java (cognitive-index) — disposition → CognitiveDefaults derivation
- CognitiveDefaultsRegistry.java (cognitive-index) — profile loading
- BiographyImportRunner.java (memory-seeding) — biography import orchestration
- EntityEnrichmentHandler.java (memory-seeding) — CAPS pattern seeding
- SubgraphTypes.java (mindmap-api) — subgraph type constants
- DispositionVocabulary.java (cognitive-index) — canonical disposition term resolution
