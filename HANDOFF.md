# HANDOFF — casehub-neocortex

## Last Session

Designed BioML (#1391) — a structured cognitive model format that replaces the lossy prose intermediate in the generation pipeline. Pure brainstorming and design; no code changes.

### Key architectural decisions (D1–D9)

**BioML is the portable representation of a mind.** Not an intermediate format in the pipeline — the persistent source of truth for a character. The connectome (MindMap nodes/edges/memories) is its ephemeral compiled form, rebuilt from BioML when needed.

**BioML and connectome are separate documents with different lifecycles.** BioML is the life record (complete, never forgets). The connectome is the current mind (deliberately lossy — merges, forgetting, decay). This emerged from adversarial challenge: BioML wants completeness, the cognitive model wants forgetting. They can't be isomorphic.

**Selective enrichment feedback.** When the agent lives, significant events and useful computed data stream back to BioML: CAPS attractors, trust values, graduated experience propositions, evidence weight. Not a full connectome dump. Each enrichment cycle makes BioML a better seed for recompilation.

**Evidence weight continuum.** Declared (heuristic from confidence + source count) → partially computed (after import loop gestation) → fully computed (from lived experience with real CAPS precision). Path dependence preserved on recompile.

**Connectome snapshot is optional.** BioML with calibrated annotations is sufficient for behavioral restoration. CAPS weights are reproducible from BioML annotations because biographical seeding already initializes CAPS from declarative descriptions. The snapshot exists for exact numerical replay (science) but isn't needed for normal use.

**Layered psychological vocabulary.** Human-readable annotations (felt, pattern, mechanism — what the LLM generates) plus a computed overlay (SEC dimensions, OCC emotions, CAPS input nodes — what the pipeline reads). No lossy interpretation step.

**Events as top-level multi-entity blocks.** The slavery argument involves Darwin AND FitzRoy — described once with per-participant perspectives, not duplicated under each entity.

**Multi-resolution memory hierarchy.** Core BioML is structured and always loaded. Linked prose supplements provide depth on demand. Maps directly to Psyche's consolidation hierarchy.

**Paired generation with cross-validation.** BioML and prose supplements generated independently from the same inventory. Cross-validation catches hallucinations in both directions.

### Format

Custom indentation-based DSL. `@` block markers, indentation scoping, `>` for inline relationships, `psych` blocks with human-readable + `computed` overlay. See the spec for the full format.

### Artifacts produced

- **Spec:** `docs/specs/issue-1391-bioml/2026-12-15-bioml-design.md`
- **Decisions:** `wsp specs/issue-1388-entity-first-generation/decisions.md` (D1–D9)
- **Plan:** `wsp plans/2026-12-15-bioml-spike.md`
- **Diary:** `docs/blog/2026-12-15-mdp01-why-prose-is-the-wrong-intermediate.md`

## Immediate Next Step

**Execute the BioML spike plan** (3 batches, 4 tasks):

1. **Batch 1 — Foundation:** BioML data model (Java records) + parser (indentation-based DSL → records)
2. **Batch 2 — Compiler:** BioML compiler (records → MindMap nodes/edges + experience memories)
3. **Batch 3 — Spike:** Generate BioML from Darwin inventory, compile, compare against prose-extracted baseline

Plan is at `wsp plans/2026-12-15-bioml-spike.md` with complete test code and step-by-step instructions.

## Queue State

Active: #1365 (Franklin commissioning) — deferred while BioML (#1391) is designed and spiked. The pipeline architecture BioML changes is prerequisite to Franklin commissioning.

Waiting: #1380, #1381, #1382, #1383.

## Context the next session needs

- `docs/specs/issue-1391-bioml/2026-12-15-bioml-design.md` — the full spec
- `wsp plans/2026-12-15-bioml-spike.md` — the implementation plan (read this first)
- `wsp specs/issue-1388-entity-first-generation/decisions.md` — design decisions D1–D9
- `biographies/darwin/inventory-entity-focused.json` — 330-entity inventory (input to BioML generation)
- `biographies/darwin/quality-baseline.json` — engram quality baseline (comparison target)
- `generation-pipeline/src/main/java/io/casehub/neocortex/generation/GenerationPipeline.java` — existing pipeline (what BioML replaces)
- casehubio/neocortex#1391 — BioML issue
