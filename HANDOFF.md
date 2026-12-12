# HANDOFF — casehub-neocortex

## Last Session

Implemented #1363 (Java generation pipeline) and #1361 (KnowledgeEnrichmentPhase). Both reviewed and all findings fixed. Filed #1376 (PipelineProgress) and pivoted to it as next priority.

### #1363 — Java generation pipeline (done, on main in slot)

New `generation-pipeline` module — two-pass architecture:
- **Pass 1:** PassageEntityAnnotator (trie scan + JW candidates + co-occurrence) → MindMapExtractor.parse(AnnotatedPassage) → apply → memory store. Trie rebuilds per passage.
- **Pass 2:** All consolidation phases via InceptionConsolidationFactory including the new KnowledgeEnrichmentPhase.

Key files: `PassageEntityAnnotator.java`, `GenerationPipeline.java`, `PassageLoader.java`, `GenerationConfig/Result` records. AnnotatedPassage/ResolvedEntity/CandidateEntity moved to mindmap-api. MindMapExtractor gained `parse(AnnotatedPassage, String)` overload with `buildAnnotatedPrompt`.

Review findings fixed: perf bug (node search hoisted outside loop), co-occurrence resolved to names (was UUIDs), comprehensive tests added (21 effective tests, was 0).

### #1361 — KnowledgeEnrichmentPhase (done, on branch)

New consolidation phase using InformationGapDetector to find nodes with partial knowledge, then LLM fills gaps via MindMapExtractor. Groups by subgraph type, includes schema fields, lists actual missing field names. All additions marked INFERRED confidence with `source=llm-enrichment` provenance.

Review findings fixed: dead ENRICHMENT_SYSTEM_PROMPT removed (instructions moved to user prompt), `forceInferred()` safety net added, provenance covers all entities not just new ones, unused concurrency field removed. 10 effective tests.

Branch: `issue-1361-knowledge-enrichment-phase` — 7 commits on branch.

### #1376 — PipelineProgress (branch created, brainstorm pending)

Structured progress reporting for generation and gestation pipeline. User-facing — designed for UI consumption, not just logging.

**Key discovery:** The platform already has `casehub-work-progress` — a full tree-structured, event-sourced progress system with `ProgressInstance` (tree nodes), `ProgressDefinition`, `StepDefinition`, `RollupStrategy` (AveragePercentage, CountCompleted, WeightedPercentage), `ProgressUpdatedEvent` (CDI broadcast), REST endpoints, and JPA persistence. The generation pipeline should wire into this, not build its own.

**Design model (from issue discussion):**
- Stages contain tasks, tasks can be composite (sub-tasks)
- Discovery → resolution pattern: phases find things, then act on them
- `ProgressScope` with `AutoCloseable` for try-with-resources stage management
- State field is `JsonNode` — `{current: 3, total: 100, succeeded: 2, failed: 1, detail: "Charles Darwin (person)"}`

**Investigation needed in brainstorm:**
1. Does `StepDefinition` handle discovery→resolution (findings as subtree)?
2. Can `ProgressDefinition` be loaded dynamically (phase list not fixed at definition time)?
3. Where does the integration go — neocortex depends on work-progress directly, or through cognition layer?

Branch: `issue-1376-pipeline-progress` — created, no commits yet.

## Immediate Next Step

Brainstorm #1376. Read `casehub-work-progress` API (platform JARs), map to generation pipeline's needs, design integration. See issue #1376 and its three comments for full context.

## Queue State

Active: #1376 (PipelineProgress). Done: #1363, #1361. Waiting: #1362 (ConfidenceCalibrationPhase — moved after #1376).

## References

- `generation-pipeline/` — new module (all files)
- `KnowledgeEnrichmentPhase.java` — new consolidation phase
- `InceptionConsolidationFactory.java:70-76` — knowledgeEnrichment factory method
- GitHub #1376 + 3 comments — full progress design context
- `casehub-work-progress` — platform progress API (in Maven repo, not in neocortex)
