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

- Experiment framework, run IDs, or automated comparison tooling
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
│   ├── ExperienceConsolidationConfig
│   ├── RetokenisationConfig
│   ├── SchemaDiscoveryConfig
│   ├── SubThoughtConsolidationConfig
│   ├── BehavioralSynthesisConfig
│   ├── EdgeInferenceConfig
│   ├── MergeDetectionConfig
│   ├── KnowledgeEnrichmentConfig
│   ├── ConfidenceCalibrationConfig
│   ├── QualityInspectionConfig
│   ├── QualityRemediationConfig
│   ├── CommunitySummaryConfig
│   ├── ConcernSnapshotConfig
│   ├── ContradictionResolutionConfig
│   └── TrajectorySynthesisConfig  (already exists from #1509)
└── AssemblyConfig         (enabled, biomlVersion)
```

`PipelineConfig.defaults()` returns the full tree with canonical default values.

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

### SmallRye Bridge

Two config patterns coexist today:

| Pattern | Used by | Example |
|---------|---------|---------|
| `@ConfigMapping` interface | CDI-injected phases (~8) | `BehavioralSynthesisCdiConfig` |
| Plain Java record | Programmatic phases (~5) | `TrajectorySynthesisConfig` |

After this change, the **record is the source of truth**. The bridge:

1. Each existing `@ConfigMapping` interface is renamed with a `Cdi` suffix (e.g.,
   `BehavioralSynthesisConfig` interface → `BehavioralSynthesisCdiConfig`) to free the
   name for the record.
2. Each `@ConfigMapping` interface gains a `default toRecord()` method that constructs
   the equivalent config record from its property values.
3. CDI producers or phase constructors call `cdiConfig.toRecord()` before passing config
   to the phase.
4. `@WithDefault` values on the CDI interface should match the record's `defaults()`.
   The record is authoritative if they drift.

Phases that already use plain records (TrajectorySynthesisConfig, QualityInspectionConfig,
ConfidenceCalibrationConfig, QualityRemediationConfig, ConcernSnapshotConfig) need no
bridge. SmallRye `@ConfigMapping` interfaces can be added for them in a follow-up if
property-file overrides are needed in the CDI path.

### InceptionConsolidationFactory Changes

The factory currently hardcodes all phase config values, diverging from CDI defaults. Example:

```java
// Current — hardcoded values
public static ExperienceConsolidationPhase experienceConsolidation(...) {
    return new ExperienceConsolidationPhase(..., 0.3, 50, 2);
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
      "experienceConsolidation": { "threshold": 0.3, "maxPerPass": 50, "minCorroboration": 2 },
      "behavioralSynthesis": { "emaRetention": 0.5, "maxPerPass": 50 },
      "trajectorySynthesis": { "enabledTypes": ["habituation", "defense-patterns"], "minPoints": 2, "trendThreshold": 0.1 }
    },
    "assembly": { "enabled": true, "biomlVersion": 1 }
  },
  "subject": "...",
  "stats": { ... }
}
```

The `toMap()` contract: each config record returns a `Map<String, Object>` where values are
primitives, strings, lists, or nested maps. No custom types in the serialised form.

Recording happens in `GenerationPipeline` after all stages complete, before the engram is
written to disk. The pipeline already holds the `PipelineConfig` — it calls
`pipelineConfig.toMap()` and passes it to the engram serialiser.

### Serialisation Interface

All config records implement a common interface:

```java
public interface StageConfig {
    Map<String, Object> toMap();
}
```

`PipelineConfig` implements `StageConfig`. Each stage and phase config also implements it.
`PipelineConfig.toMap()` delegates to each stage's `toMap()`.

This interface is minimal by design — it exists for the recording contract, not for
polymorphic dispatch. Config records remain distinct types with their own fields.

`TrajectorySynthesisConfig` already has `toAttributes()` from #1509. It gains a `toMap()`
implementation (the `StageConfig` contract) which replaces `toAttributes()`. The two
methods have the same purpose — `toMap()` is the unified name.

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

## References

- `GenerationConfig.java` (generation-pipeline) — current pipeline config
- `GenerationPipeline.java:313-407` — runGestation with hardcoded phase construction
- `InceptionConsolidationFactory.java` — factory with divergent defaults
- `TrajectorySynthesisConfig.java` — #1509 pattern: record with defaults() and toAttributes()
- `BehavioralSynthesisConfig.java` (mindmap-intelligence, @ConfigMapping) — CDI config example
- `engram.json` — current engram format with no config section
- `GenerationResult.java` — current result with no config metadata
- `ConsolidationScheduler.java` — CDI runtime path using @Priority ordering
- Issue #1509 — trajectory synthesis, established the stage-specific config record pattern
