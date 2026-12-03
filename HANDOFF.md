# HANDOFF — casehub-neocortex

## Active: #499 — Behavioural template extraction

**Status:** Batches 1-2 of 5 complete. Design spec written and reviewed. Implementation plan written. Three batches remain.

### Completed this session

| Deliverable | What |
|---|---|
| Design spec | `docs/specs/issue-499-behavioural-template-ext/2026-12-03-behavioural-template-extraction-design.md` |
| Decisions | 8 decisions captured, standard-reviewed (`specs/issue-499-behavioural-template-ext/decisions.md`) |
| Implementation plan | `docs/plans/2026-12-03-behavioural-template-extraction.md` — 5 batches, 5 tasks |
| Batch 1: Foundation | `SubgraphTypes.COGNITIVE_SCHEMA`, `Schemalike` trait, `SchemalikeTraitRule` — 4 tests green |
| Batch 2: Import | `CognitiveSchemaEntry`, `CognitiveSchemaHandler`, `BiographyProfile` extension, `BiographyTemplateTypes` update — 96 tests green (5 new) |
| Blog | `docs/blog/2026-12-03-mdp02-instinct-without-autobiography.md` |

### Remaining batches (next session)

| Batch | Task | What |
|---|---|---|
| 3 | BeliefRevisionPhase extension | Scan COGNITIVE_SCHEMA subgraphs, pattern-based contradiction (min 3), emit disposition signals via `DispositionSignalWriter.enqueue()`. **D7 asymmetry: schema signals must NOT pass through the authored-profile filter.** |
| 4 | Python Phase 3 script | `extract_template.py` — aggregate corpus.json patterns, derive schemas via LLM + NER validation, derive disposition, export BiographyProfile YAML |
| 5 | Integration + docs | Round-trip test, contributor guide update, CLAUDE.md module structure update |

### Key design decisions

1. **D1:** Python-only extraction — CAPS settling at import time makes hybrid unnecessary
2. **D2:** COGNITIVE_SCHEMA subgraph with Schemalike trait (not SCHEMA — avoids SchemaDiscoveryPhase collision)
3. **D3:** Template flows through BiographyHandler SPI, not CognitiveDefaultsRegistry (import data, not static config)
4. **D4:** Schema revision emits signals via DispositionSignalWriter, not a parallel mutation phase
5. **D5:** Defense-in-depth privacy: LLM generalisation + NER scrubbing
6. **D7:** Schema signals bypass authored-profile filter (intentional — schema revision can introduce new personality dimensions)
7. **D8:** Schemas are per-agent, not shared

### Review notes (all Notes, no action needed)

- `Schemalike.relatedSchemaIds()` returns `List<String>` but `Thing.as()` proxy doesn't support List coercion — consumers should use `neighbors()` for related schema traversal, not the trait accessor
- `CognitiveSchemaHandler.LOG` declared but unused — will be used when error handling is added in Batch 3
- Idempotency check matches by exact text — acceptable for template import where schema texts are unique by design
