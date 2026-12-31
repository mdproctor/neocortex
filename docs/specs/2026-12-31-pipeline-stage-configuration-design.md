# Pipeline-Wide Stage Configuration

**Issue:** #1522
**Date:** 2026-12-31
**Status:** Design

## Problem

The biographical pipeline has configurable parameters scattered across hardcoded constants,
SmallRye `@ConfigMapping` interfaces, and plain Java records — with no unified structure,
no recording, and an active divergence between the generation pipeline path
(`InceptionConsolidationFactory`) and the CDI runtime path (`ConsolidationScheduler`).

Runs are not reproducible: neither the engram JSON nor `GenerationResult` captures what
settings produced the output. There is no way to compare two runs or identify what changed
between them.

## Goals

1. A single config hierarchy that feeds both the generation pipeline and the CDI runtime path
2. Config recorded in the engram for every run
3. Heal the InceptionConsolidationFactory / CDI default divergence
4. All five stages (Inventory, Authoring, Extraction, Gestation, Assembly) represented

## Non-Goals

- Experiment framework, run IDs, or automated comparison tooling (tracked in follow-up
  issue — see §Issue Closure below)
- Prompt variant selection or prompt template externalisation
- Named config presets

## Design

### Config Record Hierarchy

A composite `PipelineConfig` record holds per-stage configs. Each stage config is a plain
Java record with a `defaults()` factory method (the single source of truth for default
values) and a `toMap()` method for serialisation.

```
PipelineConfig
├── InventoryConfig        (enabled, confidenceMappings)
├── AuthoringConfig        (enabled, concurrency, maxRetries)
├── ExtractionConfig       (enabled, searchLimit)
├── GestationConfig
│   ├── enabled
│   ├── consolidationPasses
│   ├── enrichmentEnabled
│   ├── ExperienceConsolidationConfig (record; existing CDI interface renamed ExperienceConsolidationCdiConfig — 11 CDI fields incl. nested TextSimilarity)
│   ├── RetokenisationConfig
│   ├── SchemaDiscoveryConfig       (record; existing CDI interface renamed SchemaDiscoveryCdiConfig)
│   ├── SubThoughtConsolidationConfig
│   ├── BehavioralSynthesisConfig   (record; existing CDI interface renamed BehavioralSynthesisCdiConfig — 9 CDI fields)
│   ├── EdgeInferenceConfig         (record; existing CDI interface renamed EdgeInferenceCdiConfig — 5 CDI fields incl. enabled + embedding)
│   ├── MergeDetectionConfig        (record; existing CDI interface renamed MergeDetectionCdiConfig)
│   ├── KnowledgeEnrichmentConfig
│   ├── ConfidenceCalibrationConfig (already a record; needs defaults())
│   ├── QualityInspectionConfig     (already a record; needs defaults())
│   ├── QualityRemediationConfig    (already a record; needs defaults())
│   ├── CommunitySummaryConfig
│   ├── ConcernSnapshotConfig       (already a record; needs defaults())
│   ├── ContradictionResolutionConfig (record; existing CDI interface renamed ContradictionResolutionCdiConfig — 1 CDI field)
│   └── TrajectorySynthesisConfig   (already exists from #1509; needs toMap() added)
└── AssemblyConfig         (enabled, biomlVersion)
```

`PipelineConfig.defaults()` returns the full tree with canonical default values.

**Intentionally excluded CDI configs:**
- `GoalLifecycleConfig` (`casehub.cognition.goals`) — 26-property interface governing goal
  prioritization, decay, and PAD affect mapping. This belongs to the CDI cognitive runtime
  (eidos/cognition layer), not the generation pipeline. The generation pipeline factory
  constructs `GoalResolutionPhase`, `GoalAffectPhase`, and `GoalPrioritizationPhase`
  without passing config — those phases draw config solely from CDI injection in the runtime
  path. Including it in PipelineConfig would conflate cognitive runtime config with pipeline
  execution config and require the generation pipeline to understand goal lifecycle semantics.
- `Pid5FacetsConfig` (`casehub.caps.classification.cbr`) — CAPS subsystem config,
  not a pipeline stage. Injected into CAPS directly; not mediated by the pipeline.
- `SchemaDiscoveryConfig` CDI interface — not excluded; merged into the new record
  (see bridge table).

#### Module Placement

- Stage-level configs (`PipelineConfig`, `InventoryConfig`, `AuthoringConfig`,
  `ExtractionConfig`, `AssemblyConfig`) live in `generation-pipeline` — the module
  that orchestrates the stages.
- Phase-level configs remain in `mindmap-intelligence` where their phases live.
  Many already exist (`TrajectorySynthesisConfig`, `QualityInspectionConfig`,
  `ConfidenceCalibrationConfig`, etc.).
- `GestationConfig` lives in `generation-pipeline` and depends on
  `mindmap-intelligence` phase configs (which is already the dependency direction).

### GenerationConfig Migration

`GenerationConfig` currently holds both identity fields and pipeline settings:

```java
// Current
public record GenerationConfig(
    String tenantId, String agentId,
    String subjectName, String subjectSlug,
    int consolidationPasses,
    boolean enrichmentEnabled,
    boolean gestationEnabled
)
```

After this change:

- **`SubjectIdentity`** — new record in `generation-pipeline`: `tenantId`, `agentId`,
  `subjectName`, `subjectSlug`. Run context, not pipeline configuration.
- **`PipelineConfig`** — absorbs the pipeline settings:
  - `gestationEnabled` → `GestationConfig.enabled`
  - `consolidationPasses` → `GestationConfig.consolidationPasses`
  - `enrichmentEnabled` → `GestationConfig.enrichmentEnabled`
- **`GenerationConfig`** — retained as a convenience wrapper holding
  `SubjectIdentity` + `PipelineConfig`. Existing call sites keep compiling.
  Convenience constructor delegates to `PipelineConfig.defaults()`.

```java
public record GenerationConfig(SubjectIdentity subject, PipelineConfig pipeline) {
    // Convenience constructor preserving old call sites
    public GenerationConfig(String tenantId, String agentId,
                            String subjectName, String subjectSlug) {
        this(new SubjectIdentity(tenantId, agentId, subjectName, subjectSlug),
             PipelineConfig.defaults());
    }
}
```

Note: `memory-seeding` contains a separate `GenerationConfig` class in a different package.
Both retain their qualified names; the simple name collision is a cognitive load issue, not
a compilation problem. The `memory-seeding` class is unrelated and unchanged by this work.

### SmallRye Bridge

Two config patterns coexist today:

| Pattern | Used by | Example |
|---------|---------|---------|
| `@ConfigMapping` interface | CDI-injected phases (~6) | `BehavioralSynthesisConfig`, `ExperienceConsolidationConfig`, `EdgeInferenceConfig`, `SchemaDiscoveryConfig`, `MergeDetectionConfig`, `ContradictionResolutionConfig` |
| Plain Java record | Programmatic phases | `TrajectorySynthesisConfig` |

After this change, the **record is the source of truth**. The bridge:

1. Each existing `@ConfigMapping` interface that maps to a pipeline stage config is renamed
   with a `Cdi` suffix (e.g., `SchemaDiscoveryConfig` interface →
   `SchemaDiscoveryCdiConfig`) to free the name for the record.
2. Each `@ConfigMapping` interface gains a `default toRecord()` method that constructs
   the equivalent config record from its property values.
3. CDI producers or phase constructors call `cdiConfig.toRecord()` before passing config
   to the phase.
4. `@WithDefault` values on the CDI interface should match the record's `defaults()`.
   The record is authoritative if they drift.

Phases that already use plain records (`TrajectorySynthesisConfig`, `QualityInspectionConfig`,
`ConfidenceCalibrationConfig`, `QualityRemediationConfig`, `ConcernSnapshotConfig`) need no
bridge. SmallRye `@ConfigMapping` interfaces can be added for them in a follow-up if
property-file overrides are needed in the CDI path.

**Records needing `defaults()` added** (they exist but have no factory method):
- `QualityInspectionConfig` — constructed as `new QualityInspectionConfig(0.2, 0.3, 0.5, 50, 0.5, 2, 100)`
- `QualityRemediationConfig` — constructed as `new QualityRemediationConfig(20, InspectionSeverity.MEDIUM)`
- `ConfidenceCalibrationConfig` — constructed as `new ConfidenceCalibrationConfig(10, 5, 3, 0.4, 0.4, 0.2)`
- `ConcernSnapshotConfig` — constructed as `new ConcernSnapshotConfig(ConcernSnapshotDepth.CURRENT_ONLY, 10)`

### InceptionConsolidationFactory Changes

The factory currently hardcodes all phase config values, diverging from CDI defaults. Example:

```java
// Current — hardcoded values
public static ExperienceConsolidationPhase experienceConsolidation(...) {
    return new ExperienceConsolidationPhase(memory, mindMap,
            new DefaultGraduationScorer(2), new DefaultGraduationClassifier(),
            0.3, 50, 2);
}
```

After this change, the factory takes config records:

```java
// After — config passed in
public static ExperienceConsolidationPhase experienceConsolidation(
        ..., ExperienceConsolidationConfig config) {
    return new ExperienceConsolidationPhase(..., config);
}
```

`GenerationPipeline.runGestation()` extracts phase configs from `GestationConfig`:

```java
var gestationConfig = pipelineConfig.gestation();
var phases = List.of(
    InceptionConsolidationFactory.experienceConsolidation(..., gestationConfig.experienceConsolidation()),
    InceptionConsolidationFactory.behavioralSynthesis(..., gestationConfig.behavioralSynthesis()),
    // ...
);
```

The factory becomes a pure wiring layer with no hardcoded values.

Phases that currently take individual constructor parameters (e.g.,
`ExperienceConsolidationPhase(... , double threshold, int maxPerPass, int minCorroboration)`)
gain a constructor overload that accepts the config record. The old constructor is
deprecated and delegates to the record-based one for backward compatibility during
migration.

#### Divergent Defaults Resolution

Where InceptionConsolidationFactory values differ from SmallRye `@WithDefault` values,
the factory values become the record `defaults()` values. These are the values that have
been used for all biographical pipeline runs to date. The CDI `@WithDefault` values are
updated to match. If a CDI consumer has been relying on the different CDI defaults, they
can override via `application.properties`.

Known divergences to resolve:

| Phase | Param | Factory | CDI | Record default |
|-------|-------|---------|-----|----------------|
| ExperienceConsolidation | threshold | 0.3 | 0.5 | 0.3 |
| ExperienceConsolidation | maxPerPass | 50 | 20 | 50 |
| BehavioralSynthesis | maxPerPass | 50 | 20 | 50 |
| SchemaDiscovery | threshold | 0.7 | 0.8 | 0.7 |
| SchemaDiscovery | minSamples | 3 | 5 | 3 |
| SchemaDiscovery | requiredThreshold | 0.9 | 0.95 | 0.9 |
| CommunitySummary | minClusterSize | 3 | 4 | 3 |
| CommunitySummary | maxPerPass | 10 | 5 | 10 |
| KnowledgeEnrichment | threshold | 0.3 | n/a (no CDI) | 0.3 |
| KnowledgeEnrichment | maxCandidates | 20 | n/a (no CDI) | 20 |
| EdgeInference | enabled | true (always constructed) | false | true |
| EdgeInference | degreeThreshold | 1 | 1 | 1 |
| EdgeInference | maxCandidates | 30 | 30 | 30 |
| EdgeInference | embeddingCandidatesEnabled | false (not passed) | false | false |
| EdgeInference | embeddingSimilarityThreshold | 0.7 (not passed) | 0.7 | 0.7 |

Note: `KnowledgeEnrichmentConfig` has no existing CDI `@ConfigMapping` equivalent.
Its factory values become the record defaults directly with no CDI default to reconcile.

**CDI-only fields (not passed by factory):** Some CDI interfaces have fields that the
factory path does not expose — the factory hardcodes CDI default values for them. These
are still record fields and are included in `toMap()` for engram recording. The factory
path's `defaults()` uses the CDI `@WithDefault` values for these fields since the factory
never configured them differently. The affected fields are:
- `BehavioralSynthesisConfig`: `emaRetention`, `reinforcementBoostCap`, `reinforcementScale`,
  `promptTopK`, `displacementDecay`, `outcomeFeedbackEnabled`, `outcomeEmaRetention`,
  `cautionFloor` — factory takes only `maxPerPass`
- `ExperienceConsolidationConfig`: `llmNaming`, `evidenceEdgeWeight`, `evidenceMentionWeight`,
  `evidenceEdgeSaturation`, `evidenceMentionSaturation`, `textSimilarity.*` — factory passes
  only `threshold`, `maxPerPass`, `minCorroboration`
- `EdgeInferenceConfig`: `embeddingCandidatesEnabled`, `embeddingSimilarityThreshold` —
  factory passes only `degreeThreshold`, `maxCandidates`

The divergence table covers factory-constructed phases. Any phases constructed outside
`InceptionConsolidationFactory` (e.g., `ConcernSnapshotConfig` constructed inline in
`GenerationPipeline.runGestation()`) are covered by the records-needing-defaults list above.

### Engram Recording

The engram JSON gets a new top-level `pipeline_config` section written at the end of the
pipeline run. Each config record's `toMap()` contributes its portion of the tree.

```json
{
  "format": "cognitive-workbench-corpus/v2",
  "pipeline_config": {
    "inventory": { "enabled": true, "confidenceMapping": { "stated": 1.0, "inferred": 0.7, "speculated": 0.4 } },
    "authoring": { "enabled": true, "concurrency": 10, "maxRetries": 3 },
    "extraction": { "enabled": true, "searchLimit": 10000 },
    "gestation": {
      "enabled": true,
      "consolidationPasses": 3,
      "enrichmentEnabled": true,
      "experienceConsolidation": {
        "enabled": true, "threshold": 0.3, "maxPerPass": 50, "minCorroboration": 2,
        "llmNaming": false, "evidenceEdgeWeight": 0.5, "evidenceMentionWeight": 0.5,
        "evidenceEdgeSaturation": 5, "evidenceMentionSaturation": 10,
        "textSimilarity": { "enabled": false, "embeddingThreshold": 0.8, "keywordThreshold": 0.5 }
      },
      "behavioralSynthesis": {
        "enabled": true, "emaRetention": 0.5, "reinforcementBoostCap": 0.5, "reinforcementScale": 20,
        "maxPerPass": 50, "promptTopK": 5, "displacementDecay": 0.95,
        "outcomeFeedbackEnabled": false, "outcomeEmaRetention": 0.8, "cautionFloor": 0.5
      },
      "edgeInference": {
        "enabled": true, "degreeThreshold": 1, "maxCandidates": 30,
        "embeddingCandidatesEnabled": false, "embeddingSimilarityThreshold": 0.7
      },
      "mergeDetection": { "enabled": true, "nameThreshold": 0.85, "neighborThreshold": 0.3, "autoMergeThreshold": 0.9, "reviewThreshold": 0.7, "nameWeight": 0.6, "neighborWeight": 0.4, "maxPerPass": 10, "candidateMinScore": 0.6 },
      "schemaDiscovery": { "enabled": true, "threshold": 0.7, "minSamples": 3, "requiredThreshold": 0.9 },
      "contradictionResolution": { "enabled": true, "maxPerPass": 20 },
      "communitySummary": { "enabled": true, "k": 3, "minClusterSize": 3, "maxPerPass": 10 },
      "trajectorySynthesis": {
        "enabled": true,
        "enabledTypes": ["habituation", "defense-patterns", "belief-evolution", "relationship-trajectories", "theory-of-mind", "affect-pad", "drive", "goal-progress"],
        "minPoints": 2, "trendThreshold": 0.1, "groupingStrategies": {}
      }
    },
    "assembly": { "enabled": true, "biomlVersion": 1 }
  },
  "subject": "...",
  "stats": { ... }
}
```

The `toMap()` contract: each config record returns a `Map<String, Object>` where values are
primitives, strings, lists, or nested maps. No custom types in the serialised form. Enum
fields serialise as `String` using `Enum.name()`.

**Recording hook location:** `GenerationPipeline.generate()` holds `PipelineConfig` as a
field. After all stages complete and before writing the engram to disk, it calls
`pipelineConfig.toMap()` and merges the result into the engram document as
`pipeline_config`. The engram is written via the existing engram document builder that
produces the `cognitive-workbench-corpus/v2` format — `EngramSerializer` from
`memory-seeding` does not apply here and is not modified. The generation pipeline produces
its own engram document directly.

**Config in `GenerationResult`:** `GenerationResult` is intentionally stats-only
(`passagesProcessed`, `entitiesCreated`, etc.). Callers that need the config have the
`PipelineConfig` reference before calling `generate()`. Adding config to `GenerationResult`
conflates pipeline metadata with execution stats and bloats the return type for callers
who only need the stats. This is a deliberate scoping decision — `GenerationResult` is not
modified by this change.

### Serialisation Interface

All config records implement a common interface:

```java
public interface PipelineConfigNode {
    Map<String, Object> toMap();
}
```

`PipelineConfig` implements `PipelineConfigNode`. Each stage and phase config also
implements it. `PipelineConfig.toMap()` delegates to each stage's `toMap()`.

This interface is minimal by design — it exists for the recording contract, not for
polymorphic dispatch. Config records remain distinct types with their own fields.

`TrajectorySynthesisConfig` already has `toAttributes()` from #1509. It gains a `toMap()`
implementation (the `PipelineConfigNode` contract) **added alongside** the existing
`toAttributes()` methods. The two serve distinct purposes:
- `toAttributes(GroupingStrategy)` → annotates MindMap trajectory nodes with config
  provenance; returns `Map<String, String>` and is called by all eight trajectory
  extractors (`HabituationExtractor`, `DefensePatternsExtractor`, `GoalProgressExtractor`,
  `RelationshipExtractor`, `TheoryOfMindExtractor`, `AffectPadExtractor`,
  `BeliefEvolutionExtractor`, `DriveExtractor`). It is **not replaced**.
- `toMap()` → serialises config into the engram; returns `Map<String, Object>`.

### enabled Semantics

Every stage and phase config carries an `enabled` boolean. Its semantics:

**Top-level stage `enabled`:**
- `InventoryConfig.enabled = false` — skip the inventory stage entirely; `GenerationPipeline`
  proceeds to authoring with an empty inventory. This is an escape hatch for testing
  authoring in isolation.
- `AuthoringConfig.enabled = false` — skip authoring; extraction reads from the existing
  authored content already in the store.
- `ExtractionConfig.enabled = false` — skip extraction; gestation runs against existing
  graph state.
- `GestationConfig.enabled = false` — skip gestation entirely. This is a direct replacement
  for `GenerationConfig.gestationEnabled`. The existing `GenerationPipeline` already
  short-circuits gestation when `config.gestationEnabled()` is false; that logic moves to
  read from `pipelineConfig.gestation().enabled()`.
- `AssemblyConfig.enabled = false` — skip BioML assembly; pipeline returns a
  `GenerationResult` without producing an engram.

**Phase-level `enabled` within GestationConfig:**
- Phase `enabled = false` gates that phase's execution within each consolidation pass.
  `GenerationPipeline.runGestation()` skips the phase's construction entirely (the phase
  object is not added to the `List<ConsolidationPhase>`).
- This replaces the CDI `@IfBuildProperty` gate for the CDI runtime path: the CDI bridge's
  `toRecord()` maps the CDI property-file `enabled` to the record's `enabled` field.
- Downstream stages are never aware that an upstream phase was skipped — they run on
  whatever graph state is present.

### Per-Stage Config Details

#### InventoryConfig

Thin config covering the confidence numeric mappings (currently duplicated between
`InventoryCompiler` and `BiomlCompiler`):

| Field | Type | Default | Source |
|-------|------|---------|--------|
| `enabled` | boolean | true | new |
| `confidenceMappings` | Map<String, Double> | stated=1.0, inferred=0.7, speculated=0.4, unknown=0.5 | InventoryCompiler:112-119 |

#### AuthoringConfig

| Field | Type | Default | Source |
|-------|------|---------|--------|
| `enabled` | boolean | true | new |
| `concurrency` | int | 10 | OrchestratedBiomlGenerator.DEFAULT_CONCURRENCY |
| `maxRetries` | int | 3 | OrchestratedBiomlGenerator.MAX_RETRIES |

#### ExtractionConfig

| Field | Type | Default | Source |
|-------|------|---------|--------|
| `enabled` | boolean | true | new |
| `searchLimit` | int | 10000 | GenerationPipeline:138 |

#### GestationConfig

| Field | Type | Default | Source |
|-------|------|---------|--------|
| `enabled` | boolean | true | GenerationConfig.gestationEnabled |
| `consolidationPasses` | int | 3 | GenerationConfig.consolidationPasses |
| `enrichmentEnabled` | boolean | true | GenerationConfig.enrichmentEnabled |
| phase configs | *per-phase records* | *per-phase defaults()* | InceptionConsolidationFactory values |

Phase config records are listed in the hierarchy above. Each already exists or will be
created as a record with `defaults()` and `toMap()`. Adding a new phase config requires
adding a field to `GestationConfig` and its `defaults()`/`toMap()` — intentional churn
that keeps the config tree explicit and serialisation complete.

#### AssemblyConfig

| Field | Type | Default | Source |
|-------|------|---------|--------|
| `enabled` | boolean | true | new |
| `biomlVersion` | int | 1 | BiomlMergeAssembler:29 |

### Impact on Tests

- Tests that construct `GenerationConfig` directly keep compiling via the convenience
  constructor. Tests that need non-default pipeline config construct a `PipelineConfig`
  explicitly.
- `InceptionConsolidationFactory` test call sites need updating to pass config records
  instead of relying on hardcoded defaults. Most can use `*Config.defaults()`.
- `PipelineFlowTest` must still pass after all wiring changes.

### Issue Closure

This change partially closes issue #1522. All requirements are met except:

- **"A pattern for experimental runs — same input, different config, compare outputs"** —
  deferred. This requires run IDs, result diffing, and storage of multiple run outputs
  which is explicitly out of scope here. The config hierarchy this design creates is the
  prerequisite; the experiment framework will be tracked in a new follow-up issue filed
  before closing #1522.

## References

- `GenerationConfig.java` (generation-pipeline) — current pipeline config
- `GenerationPipeline.java:313-407` — runGestation with hardcoded phase construction
- `InceptionConsolidationFactory.java` — factory with divergent defaults
- `TrajectorySynthesisConfig.java` — #1509 pattern: record with defaults() and toAttributes()
- `BehavioralSynthesisConfig.java` (mindmap-intelligence, @ConfigMapping) — CDI config, 9 fields
- `ExperienceConsolidationConfig.java` (mindmap-intelligence, @ConfigMapping) — CDI config, 11 fields incl. nested TextSimilarity
- `EdgeInferenceConfig.java` (mindmap-intelligence, @ConfigMapping) — CDI config, 5 fields incl. @IfBuildProperty gate
- `ContradictionResolutionConfig.java` (mindmap-intelligence, @ConfigMapping) — CDI config, 1 field
- `SchemaDiscoveryConfig.java` (mindmap-intelligence, @ConfigMapping) — CDI config, 3 fields
- `MergeDetectionConfig.java` (mindmap-intelligence, @ConfigMapping) — CDI config, 8 fields
- `GoalLifecycleConfig.java` (mindmap-intelligence, @ConfigMapping) — excluded; cognitive runtime config
- `GenerationResult.java` — current result with no config metadata (unchanged)
- `ConsolidationScheduler.java` — CDI runtime path using @Priority ordering
- Issue #1509 — trajectory synthesis, established the stage-specific config record pattern
