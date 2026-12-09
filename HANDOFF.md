# HANDOFF — casehub-neocortex

## Last Session (2026-12-09)

### What Was Done

**#1339 — EngramImporter: the gestation bridge from engram to stores**

Built the full engram import pipeline in `memory-seeding/` — 12 decomposed phases that take an `engram.json` and populate neocortex stores. This is the gestation phase of biographical synthetic commissioning per the CARMA Codex.

**Branch:** `issue-1339-migrate-corpus-importer` (13 commits ahead of main)

#### 1. Connectome Type (cognition/world/)

New types for the codex's connectome concept:

| Type | What it does |
|------|-------------|
| `ConnectomeMetadata` | Instance name, tick, SHA chain (parent/inception), timestamps |
| `Connectome` | Wraps `WorldSnapshot` + `ConnectomeMetadata` |
| `ConnectomeWriter` | JSON serialization, SHA-256 from canonical snapshot |

Design decision: `Connectome` wraps `WorldSnapshot` — the world is the serialization mechanism, the connectome is the domain concept. For 1:1 biographical worlds, the world IS the brain. Multi-agent extraction is a future concern.

**Key insight from design discussion:** A "world" is more than a brain — it has a clock, potentially multiple agents, shared stores. The connectome is one agent's brain state. For biographical commissioning (1:1 world), `WorldSnapshot ≈ brain`, but the abstraction should be honest about this.

#### 2. EngramImporter (memory-seeding/engram/)

**12-phase pipeline, all plain Java (no CDI):**

| Phase | Store target | Lines |
|-------|-------------|-------|
| `SubgraphCreationPhase` | MindMapStore — 10 subgraph types | 28 |
| `NodeImportPhase` | MindMapStore — PAD, traits, properties, temporal bounds, NodeRef | 184 |
| `EdgeImportPhase` | MindMapStore — typed relationships, edge properties | 56 |
| `MemoryImportPhase` | CaseMemoryStore — all 37 engram memory fields → attributes | 383 |
| `CooccurrenceEdgePhase` | MindMapStore — inferred `associated-with` edges | 52 |
| `GoalLinkagePhase` | MindMapStore — subject→goal `pursues` edges | 34 |
| `MoodBaselinePhase` | CaseMemoryStore — PAD average → initial mood | 37 |
| `EntityEnrichmentPhase` | All stores — all 12 enrichment fields | 385 |
| `PersonalityImportPhase` | CognitiveDerivationEngine — disposition + PID-5 facets | 138 |
| `TrajectoryImportPhase` | CaseMemoryStore domain=trajectory — 6 types | 83 |
| `VocabularyRegistrationPhase` | MindMapStore — edge type vocabulary | 23 |
| _(not yet)_ ConnectomeOutputPhase | CognitiveWorld → Connectome | — |

**Entity enrichment mapping (the gap analysis from #1339 comment is now closed):**

| Field | Store target | Previously handled? |
|-------|-------------|-------------------|
| drive_baselines | MindMap node properties `drive.*` | Partial |
| caps_patterns | CapsEngine (initialize + settle) | Partial |
| behavioural_attractors | BEHAVIORAL subgraph nodes, CapsGenerated trait | Yes in mosaic |
| cognitive_schemas | COGNITIVE_SCHEMA subgraph nodes, Schemalike trait | **NEW** |
| goal_coherence | GOAL subgraph edges (blocks/enables) | Yes in mosaic |
| entity_identity | MindMap node properties (canonical_name, pronouns, aliases) | **NEW** |
| relationship_stages | CaseMemoryStore domain=relationship | **NEW** |
| relationship_bdi | CaseMemoryStore domain=reflection with BDI attrs | **NEW** |
| theory_of_mind | CaseMemoryStore domain=reflection | **NEW** |
| relationship_cognitive_state | CaseMemoryStore domain=relationship attrs | **NEW** |
| motivation_taxonomy | GOAL node properties (content_domain, origin) | **NEW** |
| synthesis_pass | Diagnostic — not imported | — |

**Personality import approach:** Builds `DescriptorView` directly from engram personality data — disposition axes + PID-5 facets from `frameworks.ampd` (0-100 → 0-1 conversion) + `PersonalityFacet` from `cognitive-index`. Derives `CognitiveDefaults` via `CognitiveDerivationEngine`. Remaining frameworks (OCEAN, MBTI, enneagram, attachment) stored as subject node properties.

**Design ruling:** Skipped eidos dependency — builds `DescriptorView` directly instead of going through `AgentDisposition` → `EidosCognitiveProfileBridge`. The eidos bridge is for runtime eidos→neocortex; for import we go direct to neocortex types. This avoids adding eidos-api and cognitive-eidos deps to memory-seeding.

#### 3. Python Script Renames

| Old | New |
|-----|-----|
| `assemble_corpus.py` | `assemble_engram.py` |
| `verify_corpus.py` | `verify_engram.py` |
| `compare_corpus.py` | `compare_engrams.py` |
| `convert_corpus.py` | `convert_engram.py` |

Updated `run_pipeline.sh` (3 refs) and `iterate.sh` (2 refs). Fixed stale docstrings.

#### 4. Tests

**63 total tests across 2 modules:**

| Test class | Module | Tests |
|-----------|--------|-------|
| `ConnectomeTest` | cognition | 7 |
| `EngramImporterTest` | memory-seeding | 2 |
| `GraphImportTest` | memory-seeding | 6 |
| `MemoryAttributeTest` | memory-seeding | 17 |
| `EntityEnrichmentPhaseTest` | memory-seeding | 10 |
| `PersonalityImportTest` | memory-seeding | 4 |
| `TrajectoryImportTest` | memory-seeding | 5 |
| `DarwinEngramIntegrationTest` | memory-seeding | 12 |

Darwin integration test imports the full 15/15 RICH engram: 234 nodes, 438 memories, enrichments applied, personality derived with PID-5 facets, trajectories imported.

#### 5. Review Findings (addressed)

- **Fixed:** `importCapsPatterns` was a no-op — now ports actual `CapsEngine.updateWeights()` via `WeightUpdateContext`
- **Fixed:** Dead accessor methods removed from `EngramImporter`
- **Note:** Disposition binary thresholds match original CorpusImporter (future refinement via DispositionVocabulary)
- **Note:** TrajectoryImportPhase text selection uses first text field (fragile but works for current engram shape)

#### 6. Design Insight Captured

User insight: the cognitive model (CARMA) works like a skill selector — the appraisal system pulls in relevant memories at situation-time, the way a skill selector pulls in the right skill. The memories ARE the learned patterns. The brief doesn't scale; the cognitive model does because it *retrieves* rather than *pre-specifies*. Captured in project memory.

### What Remains on #1339

**The ConnectomeOutputPhase is NOT built.** The spec calls for it, but it requires a dependency on `cognition` (for `CognitiveWorld.capture()` → `WorldSnapshot`), which is too heavy for `memory-seeding`. The right approach:

1. A `GestationService` or similar in `cognition` (or a thin new module) that:
   - Creates in-memory stores
   - Calls `EngramImporter.importEngram()` to populate them
   - Wraps them in `CognitiveWorld`
   - Calls `world.capture()` → `WorldSnapshot`
   - Wraps in `Connectome(ConnectomeMetadata.incepted(...), snapshot)`
   - Writes `connectome-0.json` via `ConnectomeWriter.write()`

2. This belongs in #1338 (the parent epic: "Inception pipeline — import quality gate with AAJ review")

**Pre-existing unstaged changes:** `biographies/coverage-gate-report.json`, `biographies/model-coverage.json`, `coverage-gate-report.json`, `model-coverage.json` — these were dirty before the session started and are not related to #1339.

**Pre-existing test compilation error fixed:** `CognitiveGraphGeneratorTest` had a stale `BehavioralDefaults` constructor call (missing 7th field `beliefResistanceFactor`). Fixed in the scaffold commit.

### Key Files

| File | What it is |
|------|-----------|
| `cognition/src/main/java/.../world/Connectome.java` | Connectome record (metadata + snapshot) |
| `cognition/src/main/java/.../world/ConnectomeMetadata.java` | Instance, tick, SHA chain |
| `cognition/src/main/java/.../world/ConnectomeWriter.java` | JSON serialization + SHA computation |
| `memory-seeding/src/main/java/.../engram/EngramImporter.java` | Orchestrator — 12-phase pipeline |
| `memory-seeding/src/main/java/.../engram/EntityEnrichmentPhase.java` | All 12 enrichment fields (385 lines) |
| `memory-seeding/src/main/java/.../engram/MemoryImportPhase.java` | 37 memory fields → attributes (383 lines) |
| `memory-seeding/src/main/java/.../engram/PersonalityImportPhase.java` | Disposition + PID-5 → CognitiveDefaults |
| `memory-seeding/src/main/java/.../engram/TrajectoryImportPhase.java` | 6 trajectory types → domain=trajectory |
| `docs/specs/issue-1339-engram-importer/` | Design spec + decisions + plan |

### Queue

```
#1339 — Migrate CorpusImporter + Python renames (IN PROGRESS — import phases done, connectome output remains)
#1338 — Inception pipeline epic (builds on #1339 — adds GestationService, AAJ review, connectome output)
#1340 — CARMA Codex SVG diagrams
```

### What Needs Attention Next Session

1. **Decide scope boundary for #1339 vs #1338.** The import phases are built and tested. The connectome output belongs in #1338 (needs `cognition` dependency). Option A: mark #1339 done as-is (import pipeline complete, Python renames done). Option B: add a minimal connectome output test that uses `cognition` as a test dep only. Recommendation: **Option A** — #1339's scope was "migrate and audit the importer", which is done. The connectome output is #1338's scope.

2. **If continuing #1339:** the only remaining spec items are (a) a multi-engram validation test that imports all 14 subjects (easy, just loop DarwinEngramIntegrationTest pattern), and (b) the connectome output phase.

3. **If moving to #1338:** the inception pipeline epic needs a GestationService that composes EngramImporter + CognitiveWorld + Connectome. It also includes AAJ quality review of the imported state.

### Architecture Context

- `EngramImporter` is plain Java — no CDI, no Quarkus. Stores are constructor-injected. This makes it testable with in-memory stores and usable from any context (CDI, test, CLI).
- The phase classes are package-private with static `execute()` methods — no interfaces, no inheritance. The phases share state via `ImportContext` (mutable accumulator for node IDs, subgraph IDs, edge types, stats).
- The personality import builds `DescriptorView` directly from engram data, NOT via eidos types. If eidos types are needed later (e.g., for situational profile facet shifts), the `PersonalityImportPhase` would need to be updated — but for the current scope, direct construction is simpler and avoids the eidos dependency.
- `Connectome` lives in `cognition/world/` alongside `WorldSnapshot` and `CognitiveWorld` — this is correct because it wraps `WorldSnapshot`.
