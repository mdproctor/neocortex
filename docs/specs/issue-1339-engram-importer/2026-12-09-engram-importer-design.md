# EngramImporter — Gestation Phase of Commissioning

The bridge from engram to connectome. Takes the extraction pipeline's output
(`engram.json`) and processes it into a formed connectome (`connectome-0.json`)
— the gestation phase of biographical synthetic commissioning.

## Context

The extraction pipeline (Python) produces engrams. Neocortex (Java) consumes
stores. No bridge exists in neocortex — the only importer is `CorpusImporter`
in mosaic's cognitive-workbench, written against an older engram format.

14 biography engrams exist at 15/15 RICH. The pipeline that produces them
works. This spec builds the bridge.

## Scope

1. **EngramImporter** — decomposed phase-handler pipeline in `memory-seeding/`
2. **Connectome type** — `Connectome` record in `cognitive-api`
3. **Python renames** — 4 scripts renamed from `*_corpus*` to `*_engram*`

## 1. Connectome Type

**Module:** `cognitive-api`, package `io.casehub.neocortex.cognitive.world`

```java
public record ConnectomeMetadata(
    String instance,       // "darwin.0"
    int tick,              // 0 for incepted
    String sha,            // SHA-256 of canonical snapshot
    String parentSha,      // null for incepted
    String inceptionSha,   // self-referencing for incepted
    String forkedFrom,     // null for prime
    Integer forkTick,      // null for prime
    Instant createdAt
) {}

public record Connectome(
    ConnectomeMetadata metadata,
    WorldSnapshot snapshot
) {}
```

`ConnectomeWriter` writes JSON: metadata block + WorldJson-serialized snapshot.
`ConnectomeReader` reads it back. SHA computed from `WorldJson.canonical(snapshot)`.

WorldSnapshot is the serialization mechanism for the whole simulation world.
Connectome wraps it with identity and lineage. For 1:1 biographical worlds,
the world IS the brain.

## 2. EngramImporter

**Module:** `memory-seeding/`, package `io.casehub.neocortex.memory.seeding`

Plain Java orchestrator — no CDI, no Quarkus dependency. Takes store
instances as constructor parameters. Returns a `Connectome`.

```java
public class EngramImporter {
    public EngramImporter(MindMapStore mindMap, CaseMemoryStore memory,
                          CapsEngine caps, CognitiveDefaultsRegistry registry) {}

    public Connectome importEngram(InputStream engram, ImportConfig config) {}
}
```

`ImportConfig`: tenantId, agentId, subjectName, instance name (e.g. "darwin").

### Phase Pipeline

Phases execute in dependency order. Each phase is a plain Java class with
a single `execute` method. No CDI, no interfaces — just classes with clear
inputs and outputs.

| Order | Phase | Input | Store target |
|-------|-------|-------|-------------|
| 1 | `SubgraphCreationPhase` | — | MindMapStore (8 subgraph types) |
| 2 | `NodeImportPhase` | nodes[] | MindMapStore (PAD, traits, properties, temporal bounds, NodeRef) |
| 3 | `EdgeImportPhase` | edges[] | MindMapStore (typed relationships, edge properties) |
| 4 | `VocabularyRegistrationPhase` | collected edge types | MindMapStore vocabulary |
| 5 | `MemoryImportPhase` | memories[] | CaseMemoryStore (37 fields → attributes, all domains) |
| 6 | `CooccurrenceEdgePhase` | memories[].related_entities | MindMapStore (inferred associated-with edges) |
| 7 | `EntityEnrichmentPhase` | entity_enrichments{} | See §3 |
| 8 | `PersonalityImportPhase` | personality_profile{} | See §4 |
| 9 | `TrajectoryImportPhase` | trajectories{} | CaseMemoryStore domain=trajectory |
| 10 | `GoalLinkagePhase` | nodes[] (goal type) | MindMapStore (subject→goal "pursues" edges) |
| 11 | `MoodBaselinePhase` | memories[].pad | CaseMemoryStore domain=mood |
| 12 | `ConnectomeOutputPhase` | populated stores | CognitiveWorld → Connectome |

### Shared State

Phases share an `ImportContext` that accumulates:
- `Map<String, String> nodeIds` — node name (lowercase) → store ID
- `Map<String, String> subgraphIds` — subgraph type → store ID
- `Set<String> edgeTypes` — collected edge type names
- `ImportStats` — counters for the import report

### Import Report

`EngramImporter` returns an `ImportReport` alongside the `Connectome`:
node/edge/memory counts, traits assigned, PAD values set, enrichments
applied, personality derived, vocabulary registered. Structured for
programmatic consumption, not just stdout.

## 3. Entity Enrichment Mapping

All 12 fields from entity_enrichments:

| Field | Store target | Phase logic |
|-------|-------------|------------|
| drive_baselines | MindMapStore node properties (`drive.*`) | Per-axis baseline as node property |
| caps_patterns | CapsEngine | Initialize agent state, apply patterns as settling inputs |
| behavioural_attractors | BEHAVIORAL subgraph nodes | CapsGenerated trait, attractor.* properties |
| cognitive_schemas | COGNITIVE_SCHEMA subgraph nodes | Schemalike trait, schema properties |
| goal_coherence | GOAL subgraph edges | blocks/enables edges between goals, theme nodes |
| entity_identity | MindMapStore node properties | canonical_name, pronouns, aliases, role_description |
| relationship_stages | CaseMemoryStore domain=relationship | Stage, trust level, duration as attributes |
| relationship_bdi | CaseMemoryStore domain=reflection | Beliefs, desires, intentions as structured attributes |
| theory_of_mind | CaseMemoryStore domain=reflection | What entity thinks/knows about subject |
| relationship_cognitive_state | CaseMemoryStore domain=relationship | Cognitive state attributes |
| motivation_taxonomy | GOAL subgraph node properties | Motivation type, needs hierarchy, goal linkage |
| synthesis_pass | Diagnostic — not imported | — |

Entity enrichments apply to ALL entities in the engram, not just the
subject. Non-subject entities (e.g. Wallace in Darwin's biography) carry
rich enrichment data including relationship stages, BDI, and theory of mind.

## 4. Personality Import

Build an eidos `AgentDisposition` from the engram's personality profile:

1. Parse `disposition` → eidos disposition axes (socialOrient, ruleFollowing, riskAppetite, autonomy, conflictMode)
2. Parse `frameworks.ampd` → `List<AmpdFacet>` (PID-5 facets, 0–100 scale)
3. Parse `frameworks.mbti.type` → mbtiType string
4. Parse `frameworks.enneagram.type` → enneagramType string
5. Parse `situational_profiles` → `List<SituationalProfile>` with facet shifts
6. Build `AgentDisposition` via builder → `AgentDescriptor`
7. `EidosCognitiveProfileBridge.toDescriptorView()` → `DescriptorView` with facets
8. `CognitiveDerivationEngine.derive()` → `CognitiveDefaults`
9. Register with `CognitiveDefaultsRegistry`

Remaining frameworks (OCEAN, Jungian, DISC, Belbin, Thomas-Kilmann, SDI,
Attachment, Locus of Control) stored as node properties on the subject's
person node for display/query.

## 5. Trajectory Import

6 trajectory types → CaseMemoryStore domain=trajectory:

| Type | Entries (Darwin) | Attributes |
|------|-----------------|-----------|
| habituation | 33 | stimulus, response, period, repetition count |
| defense_patterns | 12 | mechanism, trigger, context, period |
| belief_evolution | 30 | belief, evidence, confidence change, period |
| relationship_trajectories | 21 | person, stage progression, trust changes |
| theory_of_mind | 32 | person, model updates, accuracy |
| summary | (dict) | Stored as single reflection memory |

Each entry becomes a memory with `trajectory-type` attribute for filtering.

## 6. Connectome Output

Phase 12 (`ConnectomeOutputPhase`):

1. Build `CognitiveWorld` from the populated in-memory stores
2. `world.capture()` → `WorldSnapshot`
3. Compute SHA: `SHA-256(WorldJson.canonical(snapshot))`
4. Build metadata: instance=`{subject}.0`, tick=0, sha, inceptionSha=sha
5. Return `new Connectome(metadata, snapshot)`

The caller writes to disk: `{subject}/connectome-0.json`.

## 7. Python Renames

| Current | New |
|---------|-----|
| `assemble_corpus.py` | `assemble_engram.py` |
| `verify_corpus.py` | `verify_engram.py` |
| `compare_corpus.py` | `compare_engrams.py` |
| `convert_corpus.py` | `convert_engram.py` |

Shell script updates: `run_pipeline.sh` (3 references), `iterate.sh`
(2 references). Fix stale docstrings that reference "corpus" terminology.

## 8. Testing

- **Unit tests per phase** — synthetic JSON → verify store calls
- **Attribute mapping tests** — migrate `CorpusImporterAttributeTest` with
  expanded coverage for the 10 new enrichment fields
- **Integration test** — import Darwin's engram end-to-end, verify:
  - Node count, edge count, memory count match engram stats
  - Traits assigned, PAD values set
  - All 12 entity enrichment types stored
  - Personality derived (CognitiveDefaults registered with facets)
  - Trajectories stored with correct domain and types
  - `connectome-0.json` written with valid metadata
- **Multi-engram validation** — test class that imports all 14 engrams,
  verifies no failures (can be gated behind a profile)

## 9. Dependencies

EngramImporter (memory-seeding) depends on:
- `mindmap-api` (MindMapStore SPI)
- `memory-api` (CaseMemoryStore SPI)
- `caps-api` (CapsEngine SPI)
- `cognitive-api` (Connectome, WorldSnapshot, Confidence)
- `cognitive-index` (CognitiveDefaultsRegistry, CognitiveDerivationEngine, DescriptorView)
- `eidos-api` (AgentDisposition, AmpdFacet, SituationalProfile) — for personality import
- `cognitive-eidos` (EidosCognitiveProfileBridge) — for personality bridging
- `jackson-databind` (JSON parsing)

Test dependencies: `mindmap-inmem`, `memory-inmem`, `caps-testing`

## References

- `docs/specs/carma-codex.md` — Terminology, lifecycle, artifacts
- `CorpusImporter.java` (mosaic) — Existing importer to migrate from
- `CorpusImporterAttributeTest.java` (mosaic) — Existing tests to migrate
- `EntityEnrichmentHandler.java` (memory-seeding) — Existing enrichment patterns
- `EidosCognitiveProfileBridge.java` (cognitive-eidos) — Personality bridging
- `AgentDisposition.java` (eidos-api) — Personality type with PID-5 facets
- `archetype-situational-profiles.yaml` (eidos-vocab) — Facet shift format
- `#1338` — Parent epic (inception pipeline)
- `#1339` comment — Full engram field gap analysis
