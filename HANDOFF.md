# HANDOFF — casehub-neocortex

## Last Session

Ran the comparative inventory experiments for entity-first generation (#1388). All four handoff tasks completed. Then the results surfaced a fundamental pipeline redesign: **BioML** (#1391).

**Experiment 1 — Entity-focused inventory (refined prompt):** 330 entities (up from 274 old), 362 relationships, 13 omissions. Confidence: 311 STATED, 16 INFERRED, 3 SPECULATED. The low SPECULATED count is itself data — Darwin is well-documented, so few entities need external verification.

**Experiment 2 — Chronological inventory:** 321 entities, 166 relationships, 11 omissions. Walks through 12 life periods. Entities per period range from 12 (school years) to 54 (Down House early years).

**Experiment 3 — Merge analysis:** Fuzzy-matched overlap is 174 entities (Jaccard 0.365). Merged deduplicated total: 477 entities — a **45% lift** over the best single approach (330). The approaches have complementary failure modes, exactly as adversarial challenge #2 predicted:
- Entity-focused uniquely surfaces: 68 PERSON + 36 CONCEPT (people and abstractions)
- Chronological uniquely surfaces: 52 ACTIVITY + 27 PROJECT (events and life texture)

ID normalization caused 55 false negatives (119 ID-match vs 174 fuzzy-match) — aliases partially solve this but downstream matching needs canonical ID resolution.

**Experiment 4 — Inventory-guided authoring:** Wrote a ~3400-word biography passage for the Beagle SA period using the merged inventory as a coverage checklist. Results:

| Metric | Guided passage | Full biography (11,797 words) |
|--------|---------------|-------------------------------|
| Entity coverage (Beagle SA checklist) | 82/85 (96.5%) | 27/85 (31.8%) |
| Entities per 1000 words | 23.9 | 2.3 |
| Entity density multiplier | 10.4x | 1x |

**Critical flaw identified:** Guided prose authoring has no hallucination protection. Forcing 85 entities into narrative creates pressure to fabricate details about each entity to justify inclusion. The 96.5% coverage measures inclusion, not accuracy. Source grounding is required.

## The BioML Insight (#1391)

The hallucination problem led to a deeper question: **why is prose in the pipeline at all?**

The current pipeline writes prose (for humans) then extracts structure (for machines). But both writer and reader are LLMs. Prose is an unnecessary intermediate that introduces two lossy encode/decode steps.

**BioML** is a structured markup language designed for LLM consumption:
- **Structural layer** (entity, type, relationships, periods) → compiles directly to knowledge graph
- **Psychological layer** (`psych {}` blocks with `felt:`, `pattern:`, `mechanism:`, `behavioral:`, `contrast:`, `trigger:`) → feeds cognitive pipeline subsystems directly
- **Provenance layer** (source, confidence per claim) → verification and audit

Key properties:
- No narrative connective tissue to parse or fabricate
- Each claim is discrete, tagged, and source-attributed
- Psychological annotations map directly to CARMA/CAPS/BDI subsystems
- Prose biography becomes a rendered VIEW of BioML, not the source of truth

**Pipeline change:**
- Before: inventory → prose → extraction → graph (two lossy steps)
- After: inventory → BioML → compilation (one step, no interpretation)

**This is novel.** No existing format is designed for LLM readers. No markup language has first-class psychological primitives. No pipeline eliminates the prose intermediate between knowledge and graph.

**This is not a research direction — it's the pipeline architecture.** The next session should design and spike BioML in a clean session with current instructions.

**Critical framing: BioML is a cognitive model format, not an agent communication language.** AutoForm/KQML/FIPA ACL are about agents talking to each other (message exchange). BioML is about representing a mind — encoding who someone is, how they relate to others, what psychological patterns drive their behavior. The consumer is the cognitive pipeline (CARMA, BDI, CAPS) building an internal character model, not another agent in a conversation. The agent communication literature validates the principle (structured > prose for LLM consumption) and offers format design patterns (typed annotations, provenance, temporal scoping). But the purpose is fundamentally different — closer to EmotionML / BDI Ontology than KQML. The brainstorm should lift the best structural ideas from the literature while keeping the purpose grounded in cognitive modelling.

**Core design tension: token efficiency vs psychological fidelity.** AutoForm showed 72.7% token reduction from structured formats. BioML should aim for similar efficiency — compact structured annotations (`mechanism: practical-competence → mutual-respect` in 5 tokens vs 30 in prose) while preserving what CARMA/BDI/CAPS actually consume. The brainstorm needs to find where structure suffices and where natural language fragments are still needed for psychological nuance the pipeline can't afford to lose.

## Immediate Next Step (clean session)

**Design and spike BioML (#1391):**

1. Define the BioML format specification — entity blocks, psych annotations, relationship syntax, period scoping, provenance
2. Generate BioML for the 32 Beagle SA people from the Darwin inventory
3. Write a compiler that produces graph nodes/edges from BioML
4. Compare: BioML-compiled graph vs prose-extracted graph vs guided-prose-extracted graph
5. Measure: entity coverage, relationship accuracy, psychological primitive richness, hallucination rate (factual accuracy of claims)

**Keep instructions current** — update CLAUDE.md and contributor-guide as the format is designed. The format decisions are the instructions.

## Queue State

Active: #1365 (Franklin commissioning) — deferred, entity-first pipeline should be validated on Darwin first. Actual work is #1388 (entity-first generation) → #1391 (BioML) is now the critical path. #1389 (multi-pass inventory pipeline) feeds into BioML as the inventory stage.

Waiting: #1380, #1381, #1382, #1383.

## Context the next session needs

- `biographies/darwin/inventory-entity-focused.json` — 330 entities, refined prompt with confidence/aliases/omissions
- `biographies/darwin/inventory-chronological.json` — 321 entities, period-by-period with entities-per-period mapping
- `biographies/darwin/beagle-sa-guided.md` — inventory-guided prose passage (baseline for comparison, known hallucination risk)
- `biographies/darwin/biography.md` — original unguided biography (285 lines, 22 sections)
- `biographies/darwin/quality-baseline.json` — engram pathway baseline (788 nodes, 51.6% orphans)
- `biographies/darwin/generation-v2-multipass-extraction-only.json` — v2-multipass baseline (137 entities, 191 nodes, 12% orphans)
- `generation-pipeline/src/main/java/io/casehub/neocortex/generation/EntityFirstGenerator.java` — refined inventory prompt
- casehubio/neocortex#1391 — BioML issue with format examples and design rationale
- Analysis scripts used this session are in `/tmp/` — ephemeral, recreate if needed

## Key Quantitative Findings (for reference)

| Approach | Entities | Relationships | STATED | INFERRED | SPECULATED |
|----------|----------|---------------|--------|----------|------------|
| Old inventory (no confidence) | 274 | 336 | — | — | — |
| Entity-focused (refined) | 330 | 362 | 311 | 16 | 3 |
| Chronological | 321 | 166 | 306 | 15 | 0 |
| Merged (deduplicated) | 477 | — | — | — | — |
| v2-multipass extraction | 137 | 258 | — | — | — |

## References

- casehubio/neocortex#1388 — entity-first biography generation
- casehubio/neocortex#1389 — multi-pass inventory pipeline with evolving templates
- casehubio/neocortex#1391 — BioML: structured markup language for LLM-consumed biography representation
- `docs/blog/2026-12-14-mdp09-what-the-llm-forgot-to-mention.md` — diary entry from prior session
- Literature: Kamoi et al. TACL 2024 (self-correction), arxiv 2607.28662 (ontology-guided extraction), CEUR-WS Vol-4293 (iterative pipelines), ODKE+ (Apple)
