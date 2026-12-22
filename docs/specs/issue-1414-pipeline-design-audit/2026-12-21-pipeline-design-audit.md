# Pipeline Design Audit — Adversarial Challenge Before Darwin Re-Run

**Issue:** casehubio/neocortex#1414
**Date:** 2026-12-21
**Scope:** Generation pipeline (entity inventory, BioML, extraction) and gestation pipeline (17 consolidation phases)

---

## Context

The generation + gestation pipeline has had substantial changes since Darwin was last run (Dec 13): BioML schema, idempotency verification, fitness audit, confidence calibration, quality inspection/remediation. Before re-running Darwin as the definitive validation, this audit challenges the pipeline design from first principles.

The pipeline's core tension: **completeness vs. psychological fidelity**. Too much structure strips the prose the LLM works best with; too little structure misses things. The entity inventory + minimal BioML structure + multi-pass was the compromise.

---

## Pipeline Goals

| # | Goal | Current state |
|---|------|---------------|
| 1 | **Completeness** — don't miss entities, relationships, life dimensions | Entity inventory + gap detection + KnowledgeEnrichment |
| 2 | **Entity-relationship structure** — graph primitives for the cognitive engine | MindMap store |
| 3 | **Psychological richness** — inner life, not just facts | BioML psych blocks, PAD affect, cognitive entities |
| 4 | **Minimal structure** — enough for engram import, no more | BioML design |
| 5 | **LLM mode separation** — structural/analytical and prose generation must use separate LLM contexts | NOT YET ADDRESSED |
| 6 | **Source fidelity** — distinguish known from guessed | Confidence taxonomy (STATED/INFERRED/SPECULATED) |
| 7 | **Cross-cutting coherence** — themes, developmental arcs, recurring patterns span periods | Addressed — BioML top-level cognitive + theme blocks |
| 8 | **Downstream utility** — the graph must contain what CAPS/BDI actually consume | BioML captures events/goals/beliefs/fears/reflections |
| 9 | **Gap detectability** — tell what's missing, not just what's present | Quality inspection + InformationGapDetector |

Goal 7 is addressed by the BioML format — top-level `@belief`, `@goal`, `@fear`, `@reflection`, `@relationship`, `@theme`, `@wound`, `@tension`, `@drive`, `@muse` blocks exist outside any `@period`. The Darwin cognitive BioML proves the LLM generates them (7 goals, 5 beliefs, 5 fears, 5 reflections, 5 relationships at document level). Goal 5 is the remaining unaddressed gap.

---

## Architectural Direction: Orchestrator + Targeted Fresh LLMs

The pipeline's next evolution separates the orchestrator (analytical, graph-aware) from prose generators (fresh LLMs, narrative mode).

**Principle:** an LLM in structural/analytical mode (extracting entities, assigning types, computing values) produces psychologically thin prose. A fresh LLM briefed with the right context — who the person is to the subject, what happened, how they feel — produces rich psychological content. Mixing the modes in one context contaminates the prose.

**Architecture:**

1. **Orchestrator** reads the full graph, selects a situation that needs prose
2. Assembles a brief: what happened, who was involved, what the tension is
3. Provides **targeted participants** — only the entities relevant to this section, with full names and enough relationship context to disambiguate. "This discusses a situation between Charles Darwin, his mentor John Stevens Henslow, and Captain Robert FitzRoy." Format (JSON or prose) doesn't matter — what matters is that the context is targeted and the LLM is fresh. Full names disambiguate informal references ("Tim" resolves because "Timothy Blackwell" is in the participant list).
4. **Fresh LLM** receives the brief + participants, generates rich psychological prose
5. Prose is compiled back into the graph with entities already resolved (the orchestrator knows the name-to-entity mapping)

**Why this architecture:**
- Mode separation: structural analysis never shares context with prose generation
- Cross-cutting coherence: the orchestrator sees the whole graph, so it can brief about themes spanning periods
- Quality control: the orchestrator reviews what came back and re-briefs if the prose is thin
- Maps directly to the STATUS.md finding: golden briefs work because "three plain sentences are enough: who the person is to W, what has happened, how W feels." The orchestrator's job is to write those three sentences for each situation

**Performance constraint:** "Fresh LLM" means fresh context, not fresh process. Platform's `AgentProvider` supports pooling warm instances and clearing conversation context between calls. Each targeted call reuses a pooled instance with cleared context — no cold-start overhead.

**Orchestrator can be code, not a second LLM.** The code already knows the entity inventory, periods, and what BioML blocks are expected. It assembles targeted briefs — select a situation, list participants with full names and relationships, describe the tension. No LLM needed for orchestration.

**Relationship to current pipeline:** the current generation path (inventory -> BioML -> compilation) is a prototype of this idea with the orchestrator and prose generator collapsed into one LLM call. The evolution separates them.

---

## Resolution Plan — Goals 5-9

### Goal 5: LLM Mode Separation (after Darwin re-run)

Refactor `BiomlGenerator.generateBioml()` from one big call ("generate everything for this period") into N targeted calls per situation. The orchestrator is code, not a second LLM — it selects situations from the inventory, assembles a brief with targeted participants (full names, relationships), and describes the tension to explore. Each prose LLM call gets only that brief via a pooled `AgentProvider` instance with cleared context. Results are merged into one BioML document.

Not needed before Darwin re-run because Darwin uses existing biography text, not generated BioML.

### Goal 6: Source Fidelity (F5 fix before Darwin)

**F5:** `KnowledgeEnrichmentPhase.forceInferred()` sets all enrichment-generated content to INFERRED. Change to SPECULATED — it's genuinely speculative content from LLM parametric memory, not text-grounded inference. Make the graduation scorer read the existing `source=llm-enrichment` property and apply a discount. The property is already written (line 166-168); it just needs a consumer.

**F12 (confidence taxonomy):** Don't try to fix LLM self-calibration. Instead, use structural signals as proxy: passage mention count, independent relationship count. These are computable from the graph without trusting the LLM's confidence label. File for later — scorer refactoring.

### Goal 8: Downstream Utility (analysis before Darwin)

Trace backwards from the cognitive pipeline to build a coverage matrix:
- What node types, properties, edge types does `BehavioralSynthesisPhase` read?
- What do the prompt sections (`BehavioralPromptSection`, `ShadowArchetypePromptSection`, `EmergentGoalPromptSection`) read?
- What does CAPS settle over?

Compare against what the generation pipeline produces. Any consumed type the pipeline doesn't produce is a gap. This is an analysis task — no code change, just verification.

### Goal 9: Psychological Gap Detection (before Darwin)

Add richness categories to `QualityInspectionPhase`:
- `THIN_INNER_LIFE` — entity has relationships but no cognitive-kind nodes (beliefs, fears, reflections) about it
- `MISSING_AFFECT` — entity involved in multiple events but no PAD values assigned
- `PERIOD_SKEW` — >70% of graduated nodes from one life period
- `COGNITIVE_TYPE_GAP` — entire BioML cognitive categories (e.g., fears, reflections) with zero entries

These are ratio/count checks, not LLM calls. They fit the existing `FindingCategory` + `InspectionFinding` pattern.

### Pre-Darwin Checklist

| Item | Goal | Size |
|------|------|------|
| Fix synthesis prompt (F2) | — | XS |
| Change enrichment confidence to SPECULATED, add scorer discount (F5) | 6 | S |
| Trace CAPS/BDI data consumption, produce coverage matrix | 8 | S |
| Add 4 psychological richness categories to quality inspection | 9 | S-M |

---

## Audit Findings

### Fix Now

**F2. Synthesis prompt contradicts its own instructions**
`MindMapExtractor.parseSynthesis()` sends entity names grouped by type with NO passage text, but the SYNTHESIS_PROMPT instructs: "Only include relationships supported by the passage text provided." The LLM either hallucinates relationships from training data or produces nothing.
- **File:** `MindMapExtractor.java:121-145`
- **Fix:** Change the instruction to "Only include relationships you are confident about based on the entity names, types, and your knowledge of the subject." Passing passage excerpts would bloat the prompt for marginal gain — the synthesis pass's value is cross-passage inference from entity co-occurrence, not passage-level evidence.
- **Empirical test:** Count relationships returned by synthesis; check whether they're derivable from names alone or require narrative context

### Observe During Darwin Re-Run

These findings become an observation checklist — look for them in the Darwin output rather than fixing them pre-emptively.

**F1. Inventory condensation strips context**
`BiomlGenerator.condenseInventory()` reduces entities to `{id, name, type}`. For well-known subjects, names are sufficient triggers for LLM recall. For lesser-known entities, the significance description would help.
- **Observe:** Do lesser-known entities in the Darwin graph have thin coverage? Compare coverage depth for well-known vs. obscure entities.

**F4. Graduation corroboration is a frequency filter for biographical data**
All memories come from the same extraction pipeline. "Corroboration" = repeated mention across passages. This biases graduation toward well-documented events over rare-but-formative moments.
- **Observe:** Compare graduated vs. non-graduated nodes. Are psychologically important but rarely-mentioned facts missing from the graduated set?

**F5. KnowledgeEnrichment injects LLM-generated content at uniform confidence**
Gap-fills use LLM parametric memory with no source text. Pre-Darwin fix changes confidence from INFERRED to SPECULATED and adds scorer discount. Post-fix observation: does the discount adequately separate enrichment content from text-grounded content in graduation?
- **Observe:** Count nodes with `source=llm-enrichment` that still graduate after the scorer discount. Cross-reference against source text — how many assert facts not in any source?

**F7. Ambivalence is structurally unrepresentable**
PAD is a single triple per node. Genuine conflict ("torn between X and Y") becomes either an average or two separate nodes that lose the tension.
- **Observe:** Does the Darwin graph capture his ambivalence about publishing, his religious conflict with Emma, his feelings about slavery/FitzRoy? Or are these flattened?

**F8. Quality inspection measures graph health, not psychological richness**
The 8 FindingCategory values are all graph-structural. None check: emotional range, relational depth, cognitive complexity, temporal coverage balance.
- **Observe:** Is the Darwin graph structurally healthy but psychologically thin? A graph with zero quality findings but shallow inner life would confirm this gap.

**F10. BehavioralSynthesis max-pooling loses cumulative evidence**
When multiple experiences weakly activate the same CAPS input, max-pooling treats 10 weak signals the same as 1. CAPS learning partially compensates via per-experience weight updates.
- **Observe:** Compare attractor strengths for repeatedly-evidenced vs. single-evidence behavioral patterns.

### File for Later

**F3. Two-pass extraction splits unified psychological insights**
Structure and enrichment passes don't see each other's output. Addressed by the orchestrator architecture — unified briefs replace split passes.

**F6. Enrichment products skip quality gates**
KnowledgeEnrichment (Priority 200) creates nodes after ExperienceConsolidation (50) and BehavioralSynthesis (100). These nodes bypass graduation. Ordering concern for future pipeline evolution.

**F9. BioML schema underspecifies developmental dimensions**
Wound/tension/drive blocks exist but aren't emphasised in the prompt. Missing: developmental stages, coping strategies as first-class objects, identity narratives.

**F11. LLM biographical recall has systematic blind spots**
LLMs over-represent public achievements, under-represent private doubts and failed relationships. Mitigated by source material injection when available.

**F12. Confidence taxonomy is performative**
LLMs can't self-calibrate uncertainty. STATED/INFERRED/SPECULATED gives false precision.

**F13. Entity resolution capitalisation heuristic misses lowercase entities**
"natural selection", entities described by role — missed by `extractCandidateTerms()`.

**F14. MergeDetection alias shortcut can cause false merges**
Exact alias match -> auto-merge bypasses neighbor overlap. Risk for similarly-named entities (father/son).

**F15. Convergence detection is fragile to future phases**
`structuralMutations()` works now but any future phase with no-op updates breaks it.

### By Design

**F0. The extraction bet is untested**
No controlled comparison showing graph-mediated behaviour beats prose retrieval. The Darwin re-run is a step toward this comparison — the cognitive TCK entries provide a measure, but the comparison against pure prose retrieval is a separate experiment. The orchestrator architecture partially addresses this by keeping the prose path central while using the graph for orchestration and quality control rather than as the primary LLM input.

---

## Darwin Observation Criteria

Each "observe during Darwin" finding needs a concrete pass/fail check so the Darwin run produces data, not debate.

| Finding | Pass criterion | Fail criterion |
|---------|---------------|----------------|
| F1 (inventory condensation) | Lesser-known entities (< 3 passage mentions) have at least 2 cognitive-kind connections each | > 30% of lesser-known entities have zero cognitive-kind connections |
| F4 (graduation bias) | At least 3 of the 5 "psychologically important" events from the hand-curated list (to be written pre-run) graduate | Fewer than 2 graduate, while > 80% of frequently-mentioned mundane facts do |
| F5 (enrichment hallucination) | < 10% of `source=llm-enrichment` nodes assert facts contradicted by or absent from source text | > 20% are unsupported by source text |
| F7 (ambivalence) | Darwin's publishing ambivalence, Emma religious conflict, and slavery/FitzRoy tension each appear as at least two nodes with contrasting PAD or as cognitive entries with contrasting content | Any of the three is flattened to a single averaged PAD value |
| F8 (psychological richness) | New richness categories (Goal 9) report < 5 THIN_INNER_LIFE findings for top-20 entities | > 10 THIN_INNER_LIFE findings for top-20 entities |
| F10 (max-pooling) | Attractor strength for repeatedly-evidenced patterns (approach, curiosity) is at least 1.5x single-evidence patterns | Repeatedly-evidenced and single-evidence patterns have comparable attractor strengths (< 1.2x) |

**Pre-run preparation:** Write the "psychologically important events" list for F4 before the run — 5 events that are rarely mentioned but formative (e.g., mother's death, father's "disgrace" speech, Fanny Owen's departure, McCormick rivalry, writing the murder confession letter to Hooker).

---

## Open Questions

### OQ1: Mode Separation Spike (Goal 5)

The orchestrator + fresh LLM architecture is designed but untested. Risk: if orchestrator-assembled briefs produce thin content, the architecture doesn't help. Before committing to the full refactor post-Darwin, run a small spike:

- Pick one situation from the Darwin BioML (e.g., the slavery confrontation with FitzRoy)
- Generate content two ways: (a) current single-call BiomlGenerator, (b) code-assembled brief → fresh AgentProvider call with cleared context
- Compare psychological richness of the output

If (b) is comparable or worse than (a), the mode separation hypothesis is wrong and the architecture needs rethinking. If (b) is richer, proceed with the refactor.

**When:** After Darwin re-run, before committing to Goal 5 implementation.

### OQ2: The Extraction Bet (F0)

No controlled comparison exists showing graph-mediated behaviour beats prose retrieval for character behaviour. The Darwin re-run tests the pipeline end-to-end, but without a prose-retrieval baseline, we can't know if the graph adds value over simpler approaches.

**Proposed comparison (post-Darwin):**
- Take 5 cognitive TCK entries
- Path A: full pipeline → graph → CAPS → behaviour
- Path B: same source passages stored as memories, retrieved by relevance, with hand-written three-sentence framing (the golden brief approach)
- Measure: does Path A match or beat Path B on the TCK entries?

If Path B matches Path A, the extraction pipeline is engineering overhead for the behavioural path (though the graph still provides completeness checking, gap detection, and quality control — value that prose retrieval doesn't offer).

**Status:** Acknowledged open question. Not blocking. The graph's value may be in orchestration and quality control rather than in direct behavioural improvement — the orchestrator architecture (D2) leans into this.

### OQ3: Generation Reliability for Unknown Subjects

The Darwin BioML is rich because Darwin is well-documented and well-known to LLMs. The BioML format supports cross-cutting content (@belief, @fear, @reflection, @theme, @wound, @tension) and the Darwin generation proves the LLM produces them. But for lesser-known subjects, will the LLM generate enough cross-cutting psychological content, or will it fall back to chronological event listing?

**When to test:** When the pipeline is applied to a subject less well-known than Darwin or Franklin. The first such subject is the real test of Goal 1 (completeness) and Goal 7 (cross-cutting coherence) under stress.

**Mitigation:** The orchestrator architecture (D2) partially addresses this — targeted briefs can explicitly ask for beliefs, fears, tensions, and reflections even when the LLM wouldn't volunteer them unprompted.

---

## Acceptance Criteria (from issue)

- [x] Each pipeline stage reviewed with specific findings
- [x] Findings classified: fix now / file for later / by design
- [ ] Any "fix now" items resolved before Darwin re-run

**Pre-Darwin checklist:**

| Item | Goal | Size | Status |
|------|------|------|--------|
| Fix synthesis prompt (F2) | — | XS | todo |
| Change enrichment confidence to SPECULATED, add scorer discount (F5) | 6 | S | todo |
| Trace CAPS/BDI data consumption, produce coverage matrix | 8 | S | todo |
| Add 4 psychological richness categories to quality inspection | 9 | S-M | todo |
| Write "psychologically important events" list for F4 observation | — | XS | todo |

---

## References

- `generation-pipeline/src/main/java/io/casehub/neocortex/generation/GenerationPipeline.java`
- `generation-pipeline/src/main/java/io/casehub/neocortex/generation/EntityFirstGenerator.java`
- `generation-pipeline/src/main/java/io/casehub/neocortex/generation/bioml/BiomlGenerator.java`
- `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/MindMapExtractor.java`
- `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/consolidation/ExperienceConsolidationPhase.java`
- `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/consolidation/KnowledgeEnrichmentPhase.java`
- `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/consolidation/QualityInspectionPhase.java`
- `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/consolidation/BehavioralSynthesisPhase.java`
- `docs/guides/contributor-guide.md` — Consolidation Pipeline, Convergence Profile
- `docs/research/STATUS.md` — golden brief findings, lessons
- `biographies/docs/darwin-trial-findings.md` — Dec 2 trial run metrics
- casehubio/neocortex#1414
