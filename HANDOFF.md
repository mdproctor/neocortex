# HANDOFF — casehub-neocortex

## Last Session

Adversarial review of BioML design decisions D10-D16. Four dimensions (coherence, structure, robustness, cross-cutting), 51 findings, all resolved. The design held — no decision overturned. But real gaps were found and fixed: convergence criteria, theme format, supersession syntax, pipeline status tracking, cycle ownership. Then D17 emerged from a discussion about format stability: schema enforcement via mechanical strip, deviation catalog, and cross-subject schema evolution.

### What was done

1. **Adversarial review** of D10-D16 — 4 dimensions, 3 rounds each + 2-round cross-cutting
2. **D10-D16 updated** with all review findings — convergence criteria, `@theme` block type, `superseded-by:`/`replaces:` syntax, `@pipeline-status` block, Cycle 3 overlay ownership, Seed Restructure phase named, scope bounds, implausibility criteria, CAPS oscillation handling
3. **D17 captured** — schema enforcement: let the LLM write freely, mechanical strip of unknown fields, deviation catalog accumulates across subjects, fix scripts handle known patterns, novel deviations reviewed in fresh context for schema evolution
4. **BioML format spec updated** (`docs/specs/issue-1391-bioml/2026-12-15-bioml-design.md`) — theme blocks, supersession syntax, pipeline status, D14 prose seed generation strategy, compilation table updated
5. **10 implementation issues filed** (#1394-#1403) under epic #1392, queued in dependency order
6. **Blog entry** — "The Schema Learns" (`docs/blog/2026-12-17-mdp01-the-schema-learns.md`)

### Issues filed this session

- **#1394** — BiomlBlock: add layer and supersession fields (S/Low)
- **#1395** — Parser: add thematic block types (S/Med)
- **#1396** — Parser: depth-aware parseMultiLine termination (XS/Low)
- **#1397** — Parser: structural validation and truncation detection (XS/Low)
- **#1398** — Compiler: supersession filtering (S/Low)
- **#1399** — Compiler: fix phantom entity creation (XS/Low)
- **#1400** — Generator: null return → retry + exception (XS/Low)
- **#1401** — BiomlSchemaValidator: mechanical strip + deviation catalog (M/Med)
- **#1402** — BioML-level duplicate detection component (M/High)
- **#1403** — Seed Restructure phase implementation (L/High)

## Immediate Next Steps

The queue has 10 implementation issues in dependency order. Start with #1394 (BiomlBlock fields) — it's the foundation everything else builds on. The implementation order:

**Phase 1 — Data model:** #1394 (BiomlBlock layer + supersession fields)
**Phase 2 — Parser:** #1395 (thematic blocks), #1396 (depth-aware termination), #1397 (structural validation)
**Phase 3 — Compiler:** #1398 (supersession filtering), #1399 (phantom entity fix)
**Phase 4 — Generator:** #1400 (null return handling)
**Phase 5 — New components:** #1401 (BiomlSchemaValidator), #1402 (duplicate detection), #1403 (Seed Restructure)

After the implementation issues: spike v2 (lightweight prose seed generator against Darwin), then Franklin commissioning (#1365).

## Queue State

Active: #1365 (Franklin commissioning) — blocked on pipeline implementation issues #1394-#1403.

Queued after #1365: #1394-#1403 (BioML implementation, in dependency order), then #1380, #1381, #1382, #1383.

## Context the next session needs

- `wsp specs/issue-1388-entity-first-generation/decisions.md` — D1-D17 design decisions (READ FIRST — updated this session with review findings)
- `docs/specs/issue-1391-bioml/2026-12-15-bioml-design.md` — BioML format spec (updated this session)
- `docs/blog/2026-12-17-mdp01-the-schema-learns.md` — diary entry on review and D17
- `/tmp/review-synthesis.md` — consolidated review findings (may not persist across sessions — the decisions.md has the applied changes)
- Review workspaces at `~/reviews/casehub-slots/bioml-d10-d16-*/tracker.md` — detailed finding rationales
- casehubio/neocortex#1392 — epic with implementation checklist
- Existing BioML code in `generation-pipeline/src/main/java/io/casehub/neocortex/generation/bioml/` — spike code that needs updating per the new design

### Key design principles to preserve

- **Exhaustive generation** — never constrain LLM output; capture everything, rank downstream
- **Lightweight prose seed** — LLM writes rich prose within navigational scaffolding, not structured fields
- **Themes emerge from events** — gestation cycles discover cross-cutting patterns from the compiled connectome graph, not raw BioML text
- **Nothing is deleted** — consolidation is zoom levels, not deletion; supersede, don't remove
- **Schema learns from deviations** — the LLM writes freely; unknown fields are stripped mechanically and cataloged; cross-subject deviation patterns are schema evolution signals
- **Mechanical detection, LLM merge** — duplicates found by timeline/entity overlap, resolved by LLM judgment
- **Convergence is mechanical** — zero new theme-class blocks in the most recent iteration, bounded at 4 max
- **Cycle 3 owns the computed overlay** — not the compiler; compiler fallback is for legacy/external BioML only
- **Sequential phases** — no concurrent BioML writes within or across cycles
