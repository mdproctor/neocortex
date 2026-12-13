# HANDOFF — casehub-neocortex

## Last Session

Validated Darwin through the full Java gestation pipeline (#1364) — including LLM-dependent phases (KnowledgeEnrichment, QualityRemediation) via Anthropic Vertex. Fixed the gap detector measurement artifact: synthesised nodes (behavioral, cognitive-schema, cognitive) were inflating gap intensity. Inverted to an entity-type allowlist — mean gap intensity now 25%→43% with zero high-intensity gaps (was 25%→70%).

Named the runtime synthetic agent: **Psyche** (#1381). Vocabulary: engram → inception → connectome → psyche. Cerebrum = structural substrate within the psyche.

Captured the polishing loop vision (#1383): iterative gestation cycles that converge, with entity-layer stability and synthesis-layer re-derivation between cycles. Prerequisite: idempotency testing (#1382).

7 commits: 2d236de, d7d626c, 1c6ab1f, 0a1b1df, 4064798, 6063540, 7194442 (diary)

## Immediate Next Step

#1364 — remaining acceptance criteria: entity reference coverage measurement, baseline updates in DarwinGestationTest. The pipeline validation is done; these are bookkeeping.

## Queue State

Active: #1364 (Re-run Darwin through Java pipeline). Done on branch: #1376, #1362, #1371, #1372, #1361, #1373, #1380. Waiting: #1374, #1375, #1365, #1381, #1382, #1383.

## References

- `mindmap-intelligence/src/main/java/.../InformationGapDetector.java` — entity-type allowlist fix
- `memory-seeding/src/test/java/.../DarwinFullGestationTest.java` — LLM-backed full gestation test
- `generation-pipeline/src/test/java/.../DarwinGenerationTest.java` — Vertex LLM wiring (tagged llm-eval)
- `cognition/src/main/java/.../ConsolidationMediator.java` — added missing switch cases
- `docs/blog/2026-12-13-mdp06-what-the-gap-detector-was-actually-measuring.md` — diary entry
