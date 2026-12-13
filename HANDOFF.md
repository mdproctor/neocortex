# HANDOFF — casehub-neocortex

## Last Session

Designed and implemented #1376 (PipelineProgress). Designed #1362 (ConfidenceCalibrationPhase) — spec done, implementation pending. Code reviewed #1376, all findings fixed.

### #1376 — PipelineProgress (done, on branch)

Two interfaces in `cognition-api` for structured progress reporting:
- **`PipelineProgress`** — root entry point (`@FunctionalInterface`), `beginStage(name, description, totalItems)` returns `ProgressScope`
- **`ProgressScope`** — `AutoCloseable` tree node with `item(current, succeeded, failed, detail)`, `beginSubStage()`, `close()`. NOOP constants on both — zero cost when unwired.

**Key design decision:** Phases receive pre-created `ProgressScope` (not root `PipelineProgress`). Orchestrator owns tree structure, phases own internal reporting. Follows the hexagonal architecture pattern — neocortex defines thin callback interfaces, hosting app adapts to platform's `ProgressService`.

Wired into:
- `ConsolidationPhase.setProgressScope()` — default no-op setter (same pattern as `setSessionPipeline`)
- `GenerationPipeline` — passage loop + gestation loop, `PipelineProgress` as constructor param
- `ConsolidationScheduler.runPhases()` — per-phase scope injection, CDI-aware
- `KnowledgeEnrichmentPhase` — exemplar with discover/resolve sub-stages
- `LoggingPipelineProgress` — debugging impl in generation-pipeline module
- `WorldSnapshotCompletenessTest` — `pipelineProgress` registered as wiring

Review findings fixed: LoggingProgressScope denominator (was showing current/current, now current/totalItems), ConsolidationScheduler succeeded/failed tracking, unused `failed` counter removed from GenerationPipeline.

Branch: `issue-1376-pipeline-progress` — 5 implementation commits + 1 review fix commit.

### #1362 — ConfidenceCalibrationPhase (design done, implementation pending)

Corroboration-based confidence adjustment. Spec committed at `docs/specs/issue-1362-confidence-calibration-phase/`.

**Three signals:** edge count, memory mentions (cached full scan), source diversity (when `source-passages` present).
**Scoring:** Weighted normalized sum with configurable saturation thresholds. `min(1.0, count / saturation)` per signal, weighted average.
**Origin-aware:** STATED confidence never lowered (`max(original, score)`). INFERRED/SPECULATED replaced freely.
**Provenance:** `confidence-calibrated=true` property on updated nodes.

Decisions captured in workspace: D1 (source diversity optional), D2 (weighted sum), D3 (memory cache per tick).

### Follow-up issues filed

- **#1377** — Document foundation-tier port/adapter convention (XS/Low, docs only)
- **#1378** — Confidence context — structured signals and prose rationale for confidence values

### Blog entries

- `2026-12-12-mdp04-letting-the-pipeline-talk-back.md` — PipelineProgress design, tree ownership, hexagonal pattern
- `2026-12-13-mdp01-confidence-that-earns-its-value.md` — ConfidenceCalibrationPhase design narrative (cross-session, to be revised)

## Immediate Next Step

Invoke `writing-plans` for #1362 using the spec at `docs/specs/issue-1362-confidence-calibration-phase/2026-12-13-confidence-calibration-design.md`. Then execute the plan. The phase follows the standard consolidation pattern — single class, factory method, pipeline wiring.

## Queue State

Active: #1362 (ConfidenceCalibrationPhase). Done: #1376, #1361. Waiting: #1371, #1372, #1373, #1364, #1374, #1375, #1365.

## References

- `cognition-api/src/main/java/io/casehub/neocortex/cognition/progress/` — PipelineProgress, ProgressScope
- `generation-pipeline/src/main/java/io/casehub/neocortex/generation/LoggingPipelineProgress.java` — debugging impl
- `generation-pipeline/src/main/java/io/casehub/neocortex/generation/GenerationPipeline.java` — progress wiring
- `mindmap-intelligence/.../ConsolidationScheduler.java:342-408` — progress wiring in runPhases
- `mindmap-intelligence/.../KnowledgeEnrichmentPhase.java` — exemplar with sub-stages
- `docs/specs/issue-1362-confidence-calibration-phase/` — ConfidenceCalibrationPhase spec
- `wsp-casehub-neocortex/specs/issue-1362-confidence-calibration-phase/decisions.md` — design decisions
