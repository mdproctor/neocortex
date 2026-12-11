# HANDOFF — casehub-neocortex

## Last Session (2026-12-11, session 3)

### What Was Done

**#1351 — Darwin gestation pipeline test (DONE on branch `issue-1351-gestation-pipeline-darwin`)**

Full biographical commissioning test: import engram → CAPS settling → consolidation × 3 → connectome-0.json export. 30 tests (1 disabled FINDING), all green. Quality comparison metrics measure 7 dimensions pre vs post gestation.

Key results: 788→1302 nodes (+514), 142 graduated experiences, 501 behavioral attractors, CAPS generation 37. But orphan ratio worsened 51%→70%, contradictions unchanged (123), gap intensity increased 18.7%→25.0%. Gestation adds volume, not quality.

Code review findings fixed: replaced duplicate `GestationConsolidationAccess` with `InceptionConsolidationFactory` (added `mergeDetection()` method), moved `ConnectomeSerializer` to test scope, deterministic SHA (content-only hash before timestamp), synced InMemoryCapsEngine copy to canonical (ConcurrentSkipListMap), `jackson-datatype-jsr310` moved to test scope.

**#1353 — Filed comprehensive quality audit**

Covers 6 capability areas (inline gating, entity resolution, contradiction resolution, missing consolidation phases, LLM gap-filling, confidence calibration) and 12 quality dimensions. Progressive QE strategy with disabled gate tests. Strategic notes added: Java migration of Python extraction pipeline, Mosaic UI for quality visibility.

**#1350 — Franklin (DEFERRED)**

Psychological tensions design notes added to issue (#1350 comment). Blocked by #1353 — fix the pipeline before commissioning more engrams.

**Diary:** "The Volume Trap" — gestation adds volume but not quality, architectural insight that quality gating belongs at creation time.

### What's Next

**#1353 — Gestation quality improvements** is active. It's an epic that needs decomposition into child issues. Priority order:

1. **Inline quality gating** — `ExperienceConsolidationPhase` and `BehavioralSynthesisPhase` must create edges when they create nodes. An unconnected node is a phase-level defect.
2. **Entity reference resolution** — wire `SurfaceFormTrie` + `EntityTokeniser` into gestation. Target: 100% entity reference coverage. "Darwin" vs "Charles Robert Darwin" (JW 0.68) must resolve.
3. **Missing consolidation phases** — only 3 of 32 phases run in gestation test. Wire non-LLM phases first.
4. **Contradiction resolution** — 123 contradictions survive unchanged.
5. **LLM gap-filling** — `KnowledgeEnrichmentPhase` using `InformationGapDetector`.
6. **Confidence calibration** — corroboration-based adjustment.

### Key Decisions

- Quality gating at creation time, not post-processing sweeps (user directive)
- 100% entity reference coverage is the target metric (user directive)
- TDD approach: write failing tests for each quality dimension, then fix the phases
- Franklin deferred until pipeline quality is fixed — no point commissioning more engrams through a broken pipeline
- Python extraction pipeline rewrite to Java is on the table — shared quality gates between generation and gestation
- `InceptionConsolidationFactory` is the canonical non-CDI phase factory (not per-test shims)

### Branches

| Branch | Status | Contains |
|--------|--------|----------|
| `issue-1351-gestation-pipeline-darwin` | Done, not landed | Gestation test + quality metrics + review fixes (3 commits) |
| `issue-1350-franklin-conception` | Deferred, stacked on 1351 | Review fixes commit + diary entry (2 commits) |
| `wip/1351-darwin-gestation` | Preserved for comparison | Previous attempt at gestation test (3 commits, older base) |

### Worktrees

| Worktree | Branch | Contains |
|----------|--------|----------|
| `.claude/worktrees/agent-a42308191806da63b` | `wip/1350-franklin-commissioning` | Franklin cognitive profile YAML + biography + engram (earlier attempt) |
| `.claude/worktrees/agent-a58cf2c29279321b5` | `wip/1351-darwin-gestation` | Earlier gestation test — preserved, not used |
