# KnowledgeEnrichmentPhase — LLM-driven gap-filling during gestation

**Focal issue:** #1361
**Epic:** #1353 — Gestation quality
**Date:** 2026-12-12

## Overview

A new `ConsolidationPhase` that uses `InformationGapDetector` to find nodes with incomplete knowledge, then queries an LLM via `SessionPipeline` to fill the gaps. The LLM can produce new properties, edges, and child nodes — full graph mutation — reusing the existing `MindMapExtractor` parse/apply pipeline for structured output handling.

## Architecture

### Component placement

`KnowledgeEnrichmentPhase` lives in `mindmap-intelligence` alongside other consolidation phases. It implements `ConsolidationPhase` and follows the established `SessionPipeline` injection pattern (override `setSessionPipeline`, null-guard in `run()`).

### Data flow

```
InformationGapDetector.detectGaps(tenantId, goalNodeIds)
  → List<InformationGapScore> (sorted by intensity, filtered above threshold)
  → group by subgraphType
  → for each type-group:
      build enrichment prompt with:
        - node names, existing properties, neighbor names
        - TypeRegistry.schemaFor(type) expected fields
        - gap details (completeness, unanswered count, gap type)
      → MindMapExtractor.parse(enrichmentText, tenantId, existingEntityNames)
      → MindMapExtractor.apply(parsed, tenantId)
        with ConfidenceOrigin.INFERRED confidence
        with source=llm-enrichment provenance property
```

### Key design decisions

1. **Full graph mutation** (D1): The phase can produce properties, edges, and new child nodes — not limited to property-only fills.
2. **MindMapExtractor reuse** (D2): Rather than a custom JSON schema and parser, the phase builds enrichment prompts and feeds them through the existing `MindMapExtractor.parse()` → `apply()` pipeline. This reuses entity resolution, dedup, subgraph routing, and confidence handling.
3. **Type-grouped batching** (D3): Gap-nodes are grouped by subgraph type. Each group gets one LLM call with the type's schema from `TypeRegistry.schemaFor()`. `ParallelLlmExecutor` handles concurrency across groups.

## Detailed design

### KnowledgeEnrichmentPhase class

```java
public class KnowledgeEnrichmentPhase implements ConsolidationPhase {
    // Constructor dependencies
    private final MindMapStore store;
    private final MindMapExtractor extractor;
    private final InformationGapDetector gapDetector;
    private SessionPipeline sessionPipeline;  // injected via setSessionPipeline

    // Configuration
    private final double gapIntensityThreshold;  // default 0.3
    private final int maxPerPass;                 // default 20
}
```

**Priority:** `@Priority(42)` — runs late, after all structural phases and curiosity refresh, so the graph is as complete as possible before enrichment begins.

### Gap detection and filtering

1. Call `gapDetector.detectGaps(tenantId, Set.of())` — empty goal set means all nodes considered
2. Filter to gaps above `gapIntensityThreshold` (configurable, default 0.3)
3. Cap at `maxPerPass` nodes (configurable, default 20)
4. Group remaining gaps by `subgraphType`

### Prompt construction

For each type-group, build a system prompt that includes:

```
You are a knowledge enrichment agent. Given a list of entities with
incomplete knowledge, fill in missing information from your training data.

Entity type: {subgraphType}
Expected properties for this type:
{schemaFor(subgraphType) → field list with descriptions}

For each entity below, extract any missing properties, relationships to
other entities (existing or new), and related child entities. Mark all
additions with confidence "INFERRED" — never "STATED".

Respond using the standard extraction JSON format:
{entities: [...], relationships: [...], contradictions: [...]}
```

The user prompt lists each gap-node:

```
Entity: {nodeName}
  Type: {subgraphType}
  Existing properties: {properties as key=value pairs}
  Known connections: {neighbor names and edge types}
  Gap type: {gapType}
  Completeness: {completeness}%
  Missing fields: {unanswered field names from schema}
```

### LLM interaction

Each type-group prompt is passed to `MindMapExtractor.parse(enrichmentText, tenantId, existingEntityNames)` where `existingEntityNames` is populated from the gap-nodes' names and their neighbors. This gives the extractor context for entity resolution.

The call is wrapped in a `Consumer<AgentSession>` task and executed via `ParallelLlmExecutor.execute(sessionPipeline, "consolidation", concurrency, systemPrompt, "knowledge-enrichment", tasks)`.

### Applying results

`MindMapExtractor.apply(parsed, tenantId)` handles all graph mutations. Post-apply, the phase adds provenance tracking:

- For each newly created node: set property `source=llm-enrichment`
- For each newly created edge: the edge's confidence is already `INFERRED` from the extraction
- The `ExtractionResult` returned by `apply()` lists created entities and relationships, making post-processing straightforward

### Confidence handling

All LLM-sourced knowledge uses `ConfidenceOrigin.INFERRED`. The enrichment system prompt instructs the LLM to use `"confidence": "INFERRED"` for all outputs. As a safety net, the phase overrides any `STATED` confidence in the parsed output to `INFERRED` before applying.

### Graceful degradation

- **No SessionPipeline:** `run()` checks `sessionPipeline == null` and returns immediately with a log message.
- **No gaps detected:** Returns after gap detection with no LLM calls.
- **LLM call failure:** Caught per-group; failing groups are logged and skipped, other groups proceed.
- **No TypeRegistry:** `InformationGapDetector` works without it (falls back to confidence-only scoring). Schema hints are omitted from prompts for unregistered types.

### Configuration

| Property | Default | Description |
|----------|---------|-------------|
| `casehub.neocortex.enrichment.gap-threshold` | `0.3` | Minimum gap intensity to trigger enrichment |
| `casehub.neocortex.enrichment.max-per-pass` | `20` | Maximum nodes enriched per consolidation pass |
| `casehub.neocortex.enrichment.concurrency` | `3` | Parallel LLM call concurrency |

### Integration with GenerationPipeline

The `GenerationPipeline` orchestrator (from #1363) can include `KnowledgeEnrichmentPhase` in its gestation phase list. Since the phase gates on `SessionPipeline` availability and the generation pipeline currently doesn't wire one, it will be a no-op in that context — activated only when a full cognitive pipeline provides the `SessionPipeline`.

### Test strategy

1. **Unit test without LLM:** Verify gap detection → grouping → prompt construction. Mock `MindMapExtractor` to return canned `ParsedExtraction`. Assert provenance properties are set, confidence is INFERRED.
2. **No-op test:** Verify graceful degradation when `SessionPipeline` is null.
3. **DarwinGestationTest gate:** After gestation with enrichment enabled, assert mean gap intensity decreases (acceptance criterion from #1361).

## References

- `InformationGapDetector.java:87` — detectGaps API
- `InformationGapScore.java` — gap score record with gapIntensity, completeness, unanswered, gapType
- `MindMapExtractor.java:190` — parse method (string input)
- `MindMapExtractor.java:204` — apply method
- `SelfStandardDerivationPhase.java:70` — SessionPipeline injection pattern
- `ContradictionResolutionPhase.java:250` — ParallelLlmExecutor usage
- `TypeRegistry.java:94` — schemaFor method
- `ConfidenceOrigin.java:5` — INFERRED origin
- `ConsolidationPhase.java:16` — setSessionPipeline default method
- Issue #1361, Epic #1353
