# Decisions — #499 Behavioural Template Extraction

## D1: Extraction pipeline location

**Choice:** Python-only — Python aggregates statistics from corpus.json, derives Tier 2 schemas via LLM generalisation, and produces preliminary Tier 1 disposition via aggregation + LLM approximation. Java-side CAPS settling refines disposition at import time (D6).
**Alternatives:**
- Hybrid (Python + Java extraction) — Python derives schemas, Java reads settled CAPS attractors for more accurate initial disposition; two-stage pipeline with cross-language artifact coordination
- Java-only (post-import) — most accurate but requires full runtime, loses the structured corpus.json context for schema derivation
**Rationale:** D6's deep analysis established that runtime CAPS settling at import time refines any initial disposition approximation. The three-tier model's design intent is that Tier 1 disposition derives from Tier 2 schemas — getting schemas right matters more than perfect initial CAPS calibration. The marginal accuracy improvement of Java-side CAPS reading over Python-side LLM approximation does not justify a two-language, two-artifact extraction pipeline when runtime evolution (DispositionEvolutionPhase, PersonalityStateIntegrator) handles refinement from live experience.
**Trade-offs:** Initial disposition is LLM-derived (pre-CAPS), which may differ from what a fully settled CAPS engine would produce. First interactions may not perfectly reflect the source personality's learned patterns until CAPS settling runs at import time.
**Sources:** BehavioralSynthesisPhase.java (mindmap-intelligence), CapsWeightUpdater.java (caps-engine), enrich_entity.py (casehub-mosaic extraction pipeline)
**Exploration:** quick
**Status:** revised (R1-05: rationale inconsistency with D6 resolved — D6's deep analysis supersedes D1's quick exploration)

## D2: Schema storage format

**Choice:** MindMap COGNITIVE_SCHEMA subgraph — schemas as nodes with confidence, supersession, Schemalike trait, revisable via extended BeliefRevisionPhase
**Alternatives:**
- Schemas with Belieflike trait in existing cognitive subgraphs — zero BeliefRevisionPhase modification but loses graph-level separation; schemas and individual beliefs share the same query namespace
- Dedicated section in cognitive-profiles YAML — simpler format but no runtime revision mechanism; would need new infrastructure to update YAML from live experience
- CaseMemoryStore with domain="schema" — gets supersession and enrichment for free but memories are flat text with no graph relationships between schemas
**Rationale:** Schemas are higher-order beliefs with different lifecycle and revision semantics from individual beliefs — they have higher inertia, are revised by patterns of evidence (not individual contradictions), and need to be queried independently. A separate COGNITIVE_SCHEMA subgraph with Schemalike trait preserves graph-level separation while reusing the MindMap infrastructure (confidence tracking, supersession, graph edges). BeliefRevisionPhase requires targeted extension: its subgraph type filter (currently hardcoded to "cognitive") must also scan "cognitive-schema" subgraphs, and its trait filter (currently "Belieflike") must also recognise "Schemalike" nodes with schema-appropriate revision logic.
**Trade-offs:** Requires new SubgraphType.COGNITIVE_SCHEMA constant. BeliefRevisionPhase needs extension to handle Schemalike trait with schema-specific revision logic (pattern-based contradiction detection vs individual evidence matching). Named "cognitive-schema" to avoid collision with existing SchemaDiscoveryPhase / TYPE_SYSTEM data schema infrastructure.
**Sources:** BeliefRevisionPhase.java (cognition), MindMapStore SPI (mindmap-api), SubgraphTypes.java (mindmap-api), SchemaDiscoveryPhase.java (mindmap-intelligence)
**Exploration:** quick
**Status:** revised (R1-02: rationale clarified — BeliefRevisionPhase requires extension, not zero-change integration; R1-04: renamed from SCHEMA to COGNITIVE_SCHEMA to avoid naming collision with data schema infrastructure)

## D3: Template export format

**Choice:** Separate template YAML format, imported via BiographyHandler SPI extension — add CognitiveSchemaEntry to BiographyProfile and implement CognitiveSchemaHandler. Template is a one-time import artifact, not a hot-reloadable configuration.
**Alternatives:**
- Extend existing cognitive-profiles YAML format — adds `schemas` and `capsState` to CognitiveDefaults; one file but conflates static configuration with runtime-evolved state; hot-reloading stale CAPS state via CognitiveProfileWatcher would overwrite live-evolved state
- Separate `.template.yaml` with new TemplateImportHandler — avoids the config/state conflation but creates a parallel import pipeline alongside BiographyHandler
**Rationale:** CognitiveDefaults is a static configuration record (personality weights, briefing text, curiosity parameters) loaded at startup and optionally hot-reloaded. Schemas are runtime-evolved data (revised by BeliefRevisionPhase, confidence-adjusted) and CAPS state is dynamic (weights change via CapsWeightUpdater). Storing runtime-evolved state in a hot-reloadable configuration format is a category error. BiographyProfile already handles 15 entry types for import data (relationships, life-events, goals, beliefs, disposition profiles, etc.) via the BiographyHandler SPI. Adding CognitiveSchemaEntry to BiographyProfile and implementing a CognitiveSchemaHandler slots into this existing import infrastructure naturally — the template becomes biography-format YAML processed by BiographyImportRunner.
**Trade-offs:** Template YAML uses biography format rather than profile format, which may be less intuitive for authors who think of schemas as "personality configuration." BiographyProfile record grows by one entry type.
**Sources:** BiographyHandler.java (memory-seeding), BiographyProfile.java (memory-seeding), BiographyImportRunner.java (memory-seeding), CognitiveDefaults.java (cognitive-index), CognitiveProfileWatcher.java (cognitive-index)
**Exploration:** quick
**Status:** revised (R1-06: separates import data from static configuration — template flows through BiographyHandler SPI, not CognitiveDefaultsRegistry)

## D4: Schema revision → disposition recalculation

**Choice:** Schema revision emits disposition signals via DispositionSignalWriter — when BeliefRevisionPhase (or its schema-aware extension) supersedes a schema, it calls DispositionSignalWriter.enqueue() with the affected schema's disposition terms. The existing DispositionEvolutionPhase picks up these signals during its next reflection tick via signalWriter.drain().
**Alternatives:**
- New SchemaDispositionRecalculationPhase — separate ConsolidationPhase that recalculates disposition from schemas; creates a parallel disposition mutation path with no coordination with signal-driven evolution
- CDI event-driven — observe schema supersession events, recalculate immediately; more responsive but noisy with multiple revisions per pass
- Manual/scheduled export — no auto-recalculation; simpler but avatar behaviour lags behind revised beliefs
**Rationale:** DispositionEvolutionPhase already implements the full disposition evolution pipeline: signal accumulation (DispositionSignalWriter), health probing (DispositionHealth), evolution evaluation (DispositionEvolution), spring-damped transitions (PersonalityStateIntegrator), reversal detection, epoch fingerprinting, and audit trails. Creating a parallel SchemaDispositionRecalculationPhase would bypass all of this — two independent paths to disposition mutation with no coordination. The architecturally coherent approach is to emit signals at the schema revision site and let the existing pipeline handle the rest. This is the same pattern used by DispositionSignalRecorder for interaction-driven signals.
**Trade-offs:** Disposition update is not immediate — there's a reflection-period delay between schema revision and disposition change. This is intentional: personality evolution is gradual by design.
**Sources:** DispositionSignalWriter.java (cognition), DispositionSignalRecorder.java (cognition), DispositionEvolutionPhase.java (cognition), BeliefRevisionPhase.java (cognition)
**Exploration:** quick
**Status:** revised (R1-03: eliminated parallel disposition mutation path — unified into existing signal-based pipeline)

## D5: Privacy boundary for schema derivation

**Choice:** Two-stage defense-in-depth — LLM generalisation pass with explicit instruction to strip identifiable details, followed by NER validation scrubbing that flags remaining proper nouns, dates, and place references. Schemas failing NER validation are re-derived with a varied prompt strategy (different aggregation window or instruction emphasis) to avoid convergence on the same leak.
**Alternatives:**
- LLM generalisation only — single-stage LLM with validation; simpler but no defense-in-depth for a privacy-critical path
- Statistical only, no LLM — formulaic schemas like "Dominant distortion: all-or-nothing (freq 0.73)"; safe but loses the rich "why" narrative
**Rationale:** This is a privacy-critical path — extracting generalised personality patterns from biographical data. Defense-in-depth is warranted: the LLM generalisation pass handles the semantic transformation (biographical → generalised), and the NER scrubbing pass catches leaks the LLM missed. The original brainstorm listed "catches leaks" as a positive for the NER approach but then did not adopt it; for a privacy boundary, that catch-rate improvement justifies the second stage. Re-derivation on failure uses a varied prompt strategy (not identical re-run) to avoid convergence on the same privacy leak. Acceptance thresholds and testable ground-truth corpus design are implementation-level details to be specified during the spec phase.
**Trade-offs:** Two-stage pipeline adds latency. NER has its own false-negative rate. Varied re-derivation prompts may produce less consistent schema quality.
**Sources:** Issue #499 Tier 2 schema examples, extract_template.py design
**Exploration:** quick
**Status:** revised (R1-07: added NER scrubbing as defense-in-depth for privacy-critical path; added varied re-derivation strategy)

## D6: Overall pipeline architecture

**Choice:** Approach A — Pipeline-then-Import. Python Phase 3 produces template YAML (schemas + preliminary disposition). Java imports via BiographyImportRunner (CognitiveSchemaHandler loads schemas into COGNITIVE_SCHEMA subgraph, DispositionProfileHandler seeds disposition), then runs CAPS settling pass. Runtime evolution handles refinement.
**Alternatives:**
- Import-then-Extract — full engine pipeline first, Java extracts from consolidated stores; most accurate but requires full runtime
- Parallel Production — Python produces initial template, Java patches with refined CAPS disposition; flexible but two-artifact reconciliation needed
**Rationale:** Keeps the pipeline linear and the template as a single portable artifact. The disposition derived from Python-side aggregation + LLM is close enough for initial seeding. Runtime evolution mechanisms (DispositionEvolutionPhase via signal-based pipeline, BeliefRevisionPhase) refine from live experience. The three-tier model's design intent is that Tier 1 is derived from Tier 2 — getting schemas right matters more than perfect initial CAPS calibration.
**Trade-offs:** Initial disposition is LLM-derived (pre-CAPS), which may differ from what a fully settled CAPS engine would produce. Avatar's first interactions may not perfectly reflect the source personality's learned patterns until CAPS settling runs.
**Depends on:** D1 (Python-only extraction), D3 (BiographyHandler SPI template import)
**Sources:** CognitiveDerivationEngine.java (cognitive-index), DispositionWeightMapper.java (caps-engine), BiographyImportRunner.java (memory-seeding)
**Exploration:** deep-analysis
**Status:** revised (R1-10: dependency chain simplified — D1 now Python-only, D3 now BiographyHandler SPI; references to SchemaDispositionRecalculationPhase removed per D4 revision)

## D7: Schema→disposition relationship (unified signal path)

**Choice:** Schema revision influences disposition exclusively via the signal-based pipeline — no direct disposition mutation from schema changes. BeliefRevisionPhase (schema-aware extension) emits disposition signals via DispositionSignalWriter.enqueue() when it supersedes a schema. DispositionEvolutionPhase consumes these signals through its existing drain/probe/evaluate/commit cycle.
**Alternatives:**
- Parallel disposition paths — schema changes drive disposition via a dedicated SchemaDispositionRecalculationPhase while behavioral signals drive disposition via DispositionEvolutionPhase; two independent mutation paths with no coordination
- Schemas feed into CAPS inputs — schema changes modify CAPS engine inputs rather than emitting disposition signals directly; most theoretically coherent with the CAPS model but adds coupling between schema infrastructure and CAPS engine internals
**Rationale:** The existing disposition evolution pipeline (DispositionEvolutionPhase → DispositionHealth.probe → DispositionEvolution.evaluate → spring-damped commit) already handles signal accumulation, drift detection, evolution evaluation, reversal detection, and audit trails. Creating a parallel path for schema-driven disposition change would duplicate all of this machinery and create conflict potential (both paths trying to modify disposition in the same consolidation tick with no coordination). The signal-based approach preserves the single-writer guarantee: only DispositionEvolutionPhase commits disposition changes, regardless of whether the signal originated from an interaction (DispositionSignalRecorder), a goal outcome, or a schema revision.
**Trade-offs:** Schema-driven disposition change is not immediate — it requires a reflection-period delay. Schema revision signals compete with interaction signals in the same accumulator; a burst of schema revisions could crowd out interaction-driven evolution in a single reflection window. Intentional asymmetry: interaction-originated signals (via DispositionSignalRecorder) are filtered against the authored disposition profile — only terms matching authored dispositionProfile entries are enqueued. Schema-originated signals bypass this filter because schema revision can legitimately introduce new personality dimensions not present in the authored profile. Unrecognized terms accumulate in DispositionSignalStore and register as drift when DispositionHealth.probe() evaluates the descriptor, which is the correct behavior for structural personality change. The spec must document this asymmetry to prevent the implementation from accidentally adding the authored-profile filter to the schema signal path.
**Depends on:** D4 (signal emission from schema revision)
**Sources:** DispositionEvolutionPhase.java (cognition), DispositionSignalWriter.java (cognition), DispositionSignalRecorder.java (cognition), DispositionHealth (eidos-api)
**Exploration:** surfaced-by-review
**Status:** captured

## D8: Per-agent schema scope

**Choice:** Schemas are per-agent — each agent's template produces its own schema instances in its own COGNITIVE_SCHEMA subgraph. No shared schema library across agents.
**Alternatives:**
- Shared schema library — common cognitive distortion schemas (catastrophizing, overgeneralising, etc.) as reusable templates that agents reference or inherit; reduces duplication but adds indirection
- Hybrid (shared vocabulary + per-agent instances) — a shared taxonomy of schema types (distortion categories, bias labels) with per-agent instantiation that customises triggers, magnitudes, and contexts
**Rationale:** Cognitive schemas in Beck's cognitive therapy model are individual — each personality's "catastrophizing" schema has unique triggers, magnitudes, associated emotions, and contextual conditions. The template captures one personality's cognitive pattern instantiation, not a universal distortion catalog. A shared schema taxonomy (distortion types, bias categories) is a vocabulary concern that belongs in the existing MindMapVocabulary/trait system, not in schema instances. If two agents both have a "catastrophizing" schema, those are two distinct schemas with different content — the common label is a trait or property, not a shared object.
**Trade-offs:** Some textual duplication across agent templates for common schema types. No cross-agent schema consistency enforcement.
**Sources:** SubgraphTypes.java (mindmap-api), MindMapVocabulary (mindmap-api), BiographyProfile.java (memory-seeding)
**Exploration:** surfaced-by-review
**Status:** captured
