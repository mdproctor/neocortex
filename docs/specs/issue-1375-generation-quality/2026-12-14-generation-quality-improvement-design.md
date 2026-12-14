# Generation Quality Improvement — Design Spec

**Issue:** casehubio/neocortex#1375
**Date:** 2026-12-14
**Branch:** issue-1375-generation-quality

## Problem

The generation pipeline uses a single monolithic LLM prompt (`MindMapExtractor.SYSTEM_PROMPT`) that asks the LLM to extract entities of 12 types, relationships, contradictions, mentions, and PAD affect — all in one call per passage. This attention diffusion produces poor-quality graphs:

- **51.6% orphan ratio** — more than half of extracted nodes have no edges
- **24.4% entity reference coverage** — most entities mentioned in memory text are unlinked
- **540 contradictions** post-gestation (up from 123 pre-gestation)
- **614 low-confidence nodes** (45% of post-gestation nodes)

Additionally, the quality baseline (`quality-baseline.json`) is overwritten on every test run, making it impossible to measure improvement. Run-to-run variance (observed: 1369 vs 1370 nodes, 18235 vs 18303 edges) has not been characterized.

Note: the contradiction explosion (123→540) is primarily a gestation problem — consolidation phases create contradictions that other phases then flag, producing an oscillation at ~280 mutations/pass that never converges (#1387). Multi-pass extraction may add more raw material for this cycle (more relationships = more contradiction surface area), but the root cause is in the gestation phases, not extraction quality. This spec does not modify gestation phases.

### Acceptance criteria coverage

This spec covers ACs 1 (cross-subject comparison framework), 2 (prompt versioning and quality tracking), and partially AC 4 (extraction utilities — the multi-pass architecture itself is a reusable extraction pattern). ACs 3 (multi-angle experiment documented with results) and 5 (measurable quality improvement documented with metrics) require running the pipeline and documenting results, which is execution work following this spec. Those ACs are inherently iterative per the issue description.

## Solution

Three workstreams:

1. **Variance envelope** — establish the noise floor so improvement can be distinguished from random variation
2. **Multi-pass extraction** — split the monolithic prompt into focused sequential passes that each do less but do it better
3. **Prompt versioning** — track which prompt version produced which quality metrics

Cross-subject quality comparison is included as infrastructure (the framework) but not exercised with real data until Franklin (#1365) is commissioned.

## Architecture

### Workstream 1: Variance Envelope and Baseline Pinning

#### Pinned vs latest baseline

The current `quality-baseline.json` is overwritten on every `DarwinGestationTest` run. Split into two files:

- `quality-baseline.json` — **pinned reference**, committed to git. Only updated deliberately when a confirmed improvement is accepted as the new floor.
- `quality-latest.json` — **observation**, written by each test run. Not committed. Listed in `.gitignore`.

Tests assert that `quality-latest.json` metrics are within acceptable bounds of (or better than) the pinned baseline.

#### Variance measurement

Add a `VarianceEnvelope` record to `generation-pipeline`:

```java
public record VarianceEnvelope(
    String subject,
    String promptVersion,
    int sampleSize,
    Map<String, MetricRange> metrics,
    Instant measuredAt
) {}

public record MetricRange(
    double mean,
    double stdDev,
    double min,
    double max,
    double coefficientOfVariation
) {}
```

A dedicated test class `GenerationVarianceTest` (tagged `llm-eval-variance`, excluded from normal CI) runs the generation pipeline N times (configurable, default 5) on the same passages and computes the variance envelope. The envelope is written to `biographies/<subject>/variance-envelope.json`.

Quality improvement claims require: `(new_mean - old_mean) > 2 * sqrt(new_stddev^2/n + old_stddev^2/n)` — using combined standard error for a ~95% confidence threshold under normality. With n=5 this is not formally significant but provides a defensible heuristic.

#### DarwinGenerationTest baseline

`DarwinGenerationTest` currently asserts minimal thresholds (5+ entities, 10 memories). Add a generation-pathway quality baseline:

```java
public record GenerationBaseline(
    String subject,
    String promptVersion,
    String pipeline,          // "generation" or "engram-import" — provenance
    Instant generatedAt,
    int passagesProcessed,
    QualitySnapshot preGestation,
    QualitySnapshot postGestation
) {}

public record QualitySnapshot(
    int nodes,
    int edges,
    int memories,
    double orphanRatio,
    double entityReferenceCoverage,
    int contradictions,
    int lowConfidenceNodes,
    Map<String, Integer> nodesBySubgraph,
    Map<String, Integer> edgesByType
) {}
```

The pre/post-gestation distinction separates extraction quality (pre) from gestation quality (post). The `pipeline` field disambiguates `generation-baseline.json` (generation pathway) from `quality-baseline.json` (engram import pathway).

Written to `biographies/darwin/generation-baseline.json` (pinned) and `biographies/darwin/generation-latest.json` (per-run).

### Workstream 2: Multi-Pass Extraction

#### Current flow (single pass)

```
passage → MindMapExtractor.parse(annotated, tenantId) → ParsedExtraction → apply()
```

One LLM call does everything: entities, relationships, contradictions, mentions, PAD.

#### New flow (2-pass + synthesis)

```
passage → Pass 1: structureExtract(annotated) → entities + relationships
        → Pass 2: enrichExtract(entities, passage) → properties, PAD, cognitive content
        → apply combined result

after all passages:
        → Pass 3: synthesize(allEntities) → cross-passage relationships
```

#### Pass 1 — Structure (entity + relationship)

New system prompt focused exclusively on graph structure:

```
You are a knowledge graph structure extraction agent. Given a text passage
and existing graph context, extract ENTITIES and RELATIONSHIPS.

Your primary goal is CONNECTIVITY: every entity MUST connect to at least one
other entity via a relationship. An isolated entity with no relationships is
a failure.

Respond with JSON:
{
  "entities": [
    {"name": "...", "type": "PERSON|PROJECT|RESEARCH_AREA|ORGANISATION|CONCEPT|GENERAL|PLACE|ACTIVITY",
     "confidence": "STATED|INFERRED|SPECULATED"}
  ],
  "relationships": [
    {"source": "entity name", "target": "entity name", "type": "relationship-type",
     "confidence": "STATED|INFERRED|SPECULATED"}
  ],
  "mentions": [
    {"entity": "canonical entity name", "surface": "exact text", "index": 0}
  ]
}

Rules:
- Extract entities and relationships explicitly or strongly implied in the text
- EVERY entity MUST have at least one relationship. If you cannot find a
  relationship for an entity, do not extract it
- Create cross-type relationships: person→concept (influenced-by),
  person→project (created, contributed-to), person→place (lived-in, visited),
  person→organisation (member-of), person→goal (pursues)
- Use existing graph context to avoid duplicates
- Use recently mentioned entities to resolve pronouns
- Report every mention (including pronouns and definite descriptions)
- Respond with valid JSON only
```

This prompt drops: PAD affect, contradictions, cognitive entity types (BELIEF, INTENTION, etc.), properties. It focuses entirely on who/what exists and how they connect.

The user prompt includes the same context as today: existing graph, recently mentioned entities, registered edge types, and type schemas.

#### Pass 2 — Enrichment (properties, affect, cognitive content)

New system prompt focused on depth:

```
You are a knowledge graph enrichment agent. Given a text passage and a list
of entities already extracted from it, extract PROPERTIES, AFFECT, and
COGNITIVE CONTENT for each entity.

Respond with JSON:
{
  "enrichments": [
    {"entity": "canonical name",
     "properties": {"key": "value"},
     "pad": {"pleasure": ..., "arousal": ..., "dominance": ...},
     "cognitiveKind": "belief|intention|prediction|judgment|fear|desire|null"}
  ],
  "contradictions": [
    {"entity": "name", "property": "...", "existing": "old", "extracted": "new",
     "explanation": "why they conflict"}
  ],
  "cognitive_entities": [
    {"name": "...", "type": "BELIEF|INTENTION|PREDICTION|JUDGMENT|FEAR|DESIRE",
     "properties": {"key": "value"},
     "confidence": "STATED|INFERRED|SPECULATED",
     "holder": "entity name that holds this belief/intention/etc"}
  ]
}

Rules:
- For each entity, extract all observable properties from the text
- Include PAD (pleasure, arousal, dominance in [-1, 1]) only when the text
  conveys how the subject feels about the entity. Omit for neutral mentions.
- Extract cognitive content (beliefs, intentions, predictions, judgments,
  fears, desires) as separate cognitive_entities linked to their holder
- Flag contradictions when extracted facts conflict with existing graph data
- Respond with valid JSON only
```

The user prompt includes: the passage text, the list of entities from Pass 1, type schemas from TypeRegistry, and **existing graph state** for each entity (current properties and neighbour edges from the store). The graph context is essential for contradiction detection — without it, Pass 2 can only detect intra-passage contradictions, not conflicts with existing graph data.

**Interaction with KnowledgeEnrichmentPhase:** Pass 2 enriches from passage text evidence. `KnowledgeEnrichmentPhase` (during gestation) enriches from general knowledge via gap detection. These serve different purposes — Pass 2 captures what the text says; the gestation phase fills gaps the text doesn't cover. If they produce conflicting property values, `ContradictionResolutionPhase` resolves them normally. No special coordination is needed.

#### Pass 3 — Cross-Passage Synthesis (once per generation run)

After all passages are processed, one LLM call receives all extracted entity names grouped by type, and asks for missed cross-passage relationships:

```
You are a knowledge graph synthesis agent. Below is a list of entities
extracted from a biographical text, grouped by type, along with passage
excerpts where each entity was mentioned. Identify RELATIONSHIPS between
entities that appeared in different passages and were not connected during
per-passage extraction.

Focus on:
- Mentor/student, collaborator, rival, friend relationships
- Influence chains (person influenced-by concept, concept derived-from project)
- Temporal connections (events that enabled or blocked other events)
- Organisational affiliations

Respond with JSON:
{
  "relationships": [
    {"source": "entity name", "target": "entity name", "type": "relationship-type",
     "confidence": "INFERRED", "reason": "textual evidence from the passages"}
  ]
}

Only include relationships supported by the passage text provided. Do not
add relationships from general knowledge — the extraction pipeline captures
only what the source text contains.
```

The user prompt includes: entity names grouped by subgraph type with passage excerpts where each entity was mentioned, the subject name, and registered edge types. To manage token budget, entities are capped at 500 (prioritized by edge count — entities with fewer edges benefit most from synthesis). If the entity count exceeds 500, synthesis runs in chunked passes partitioned by subgraph type.

#### MindMapExtractor changes

Add new methods alongside the existing `parse()`:

```java
public ParsedExtraction parseStructure(AnnotatedPassage annotated, String tenantId) {
    String enrichedText = buildAnnotatedPrompt(annotated);
    List<String> recentEntityNames = annotated.trieMatches().stream()
                                              .map(ResolvedEntity::entityName).toList();
    Map<String, List<MindMapEdge>> context =
            retrieveContext(enrichedText, tenantId, recentEntityNames);
    String userPrompt = buildUserPrompt(enrichedText, context, recentEntityNames, tenantId);
    String llmResponse = invokeLlm(STRUCTURE_PROMPT, userPrompt);
    if (llmResponse == null) return null;
    return ExtractionJsonParser.parse(llmResponse);
}

public EnrichmentResult parseEnrichment(String passageText,
                                         List<String> entityNames,
                                         String tenantId) {
    String userPrompt = buildEnrichmentUserPrompt(passageText, entityNames, tenantId);
    String llmResponse = invokeLlm(ENRICHMENT_PROMPT, userPrompt);
    if (llmResponse == null) return null;
    return EnrichmentJsonParser.parse(llmResponse);
}

public ParsedExtraction parseSynthesis(Map<String, List<String>> entitiesByType,
                                        String subjectName, String tenantId) {
    String userPrompt = buildSynthesisUserPrompt(entitiesByType, subjectName, tenantId);
    String llmResponse = invokeLlm(SYNTHESIS_PROMPT, userPrompt);
    if (llmResponse == null) return null;
    return ExtractionJsonParser.parse(llmResponse);
}
```

Add a version constant:

```java
public static final String PROMPT_VERSION = "v2-multipass";
```

The existing `parse()` and `extract()` methods remain unchanged for backward compatibility.

#### New types

```java
public record EnrichmentResult(
    List<EntityEnrichment> enrichments,
    List<ParsedContradiction> contradictions,
    List<ParsedEntity> cognitiveEntities
) {}

public record EntityEnrichment(
    String entityName,
    Map<String, String> properties,
    Double pleasure,
    Double arousal,
    Double dominance,
    String cognitiveKind
) {}
```

`EnrichmentJsonParser` parses the enrichment prompt's JSON response into `EnrichmentResult`.

#### GenerationPipeline changes

`GenerationPipeline.generate()` changes from:

```
for each passage:
    extractor.parse(annotated, tenantId) → apply()
```

to:

```
for each passage:
    structure = extractor.parseStructure(annotated, tenantId)
    extractor.apply(structure, tenantId, principalId)  // entities + relationships into graph
    entityNames = structure.entities().stream().map(ParsedEntity::name).toList()
    enrichment = extractor.parseEnrichment(passage.text(), entityNames, tenantId)
    applyEnrichment(enrichment, tenantId)  // property updates, PAD, cognitive entities

after all passages:
    synthesis = extractor.parseSynthesis(allEntitiesByType, subjectName, tenantId)
    extractor.apply(synthesis, tenantId, principalId)  // cross-passage relationships
```

The `applyEnrichment()` method:
1. For each `EntityEnrichment`: resolve the entity by name, call `store.updateNode()` with the new properties and PAD values.
2. For each `cognitiveEntity`: create a new node in the COGNITIVE subgraph with `cognitiveKind` property, then create a typed edge from the holder entity to the cognitive entity using the specific edge type `holds-{cognitiveKind}` (e.g. `holds-belief`, `holds-intention`, `holds-fear`). These edge types are registered via `store.registerEdgeType()` in `GenerationPipeline.createSubgraphs()`. The holder is resolved by name from the graph.

#### Backward compatibility

The existing `parse(String, String, List<String>)` and `extract()` methods remain on `MindMapExtractor` for the conversation pathway (they serve a different caller — real-time conversation extraction, not batch generation). The `parse(AnnotatedPassage, String)` overload is removed — `GenerationPipeline` uses the multi-pass methods unconditionally. No `multiPassEnabled` flag — pre-release, no consumers.

### Workstream 3: Prompt Versioning

#### Version tracking

`MindMapExtractor.PROMPT_VERSION` is a string constant updated whenever prompts change:
- `"v1-monolithic"` — current single-prompt approach
- `"v2-multipass"` — the new 2-pass + synthesis approach

#### Quality file format

Both `generation-baseline.json` and `generation-latest.json` include the version:

```json
{
  "subject": "darwin",
  "promptVersion": "v2-multipass",
  "timestamp": "...",
  "passagesProcessed": 26,
  "nodes": 850,
  "edges": 1200,
  ...
}
```

#### Cross-subject comparison framework

`QualityComparison` record for comparing baselines across subjects:

```java
public record QualityComparison(
    List<GenerationBaseline> baselines,
    Map<String, Double> averageMetrics,
    Map<String, String> outlierNotes
) {
    public static QualityComparison compare(List<GenerationBaseline> baselines) { ... }
}
```

This is infrastructure only — exercised when Franklin (#1365) produces its first baseline.

## Testing Strategy

### Unit tests

- `EnrichmentJsonParserTest` — parse enrichment JSON responses
- `GenerationBaselineTest` — baseline serialization, comparison logic
- `VarianceEnvelopeTest` — metric range computation, signal-to-noise threshold
- `QualityComparisonTest` — cross-subject comparison with synthetic data

### Integration tests (tagged `llm-eval`)

**Experimental protocol — control before treatment:**

1. First: run `DarwinGenerationTest` with 26 passages using the existing single-pass extraction (`v1-monolithic`). This establishes `generation-baseline.json` as the control — the pinned reference.
2. Then: switch to multi-pass extraction (`v2-multipass`) and run again. Compare `generation-latest.json` against the pinned control.

This isolates the extraction method as the only variable. Without step 1, changing both passage count (10→26) and extraction method simultaneously confounds the comparison.

- `DarwinGenerationTest` — updated to run all 26 passages, produce `generation-latest.json`, assert against pinned `generation-baseline.json`
- New assertions: `postGestation.orphanRatio` < pinned baseline, `preGestation.orphanRatio` < pinned baseline (extraction quality), `postGestation.entityReferenceCoverage` > pinned baseline

### Variance test (tagged `llm-eval-variance`)

- `GenerationVarianceTest` — runs pipeline 5 times, computes variance envelope, writes `variance-envelope.json`. Not part of normal CI — run manually to establish the noise floor.

## Scope

| In scope | Out of scope |
|----------|-------------|
| Multi-pass extraction prompts (3 new prompts) | Modifying gestation/consolidation phases |
| `MindMapExtractor` new methods (parseStructure, parseEnrichment, parseSynthesis) | Engram regeneration from biographies |
| Variance envelope infrastructure | Running variance tests in CI |
| Pinned baseline with separate latest snapshot | Cross-subject comparison with real data (needs #1365) |
| Prompt version constant and quality file format | Prompt template externalization |
| Cross-subject comparison framework (infrastructure) | Franklin commissioning (#1365) |
| `GenerationPipeline` multi-pass wiring | Modifying the engram import pathway |
| `DarwinGenerationTest` quality assertions | Changing DarwinGestationTest baseline behaviour |

## Decomposition

| # | Title | Scale | Depends on |
|---|-------|-------|-----------|
| 1 | Variance envelope infrastructure (`VarianceEnvelope`, `MetricRange`, file I/O) | S/Low | — |
| 2 | Baseline pinning (`GenerationBaseline`, `QualitySnapshot`, split baseline/latest, `.gitignore`) | S/Low | — |
| 3 | Prompt version constant and quality file format | XS/Low | #2 |
| 4 | `DarwinGenerationTest` update — full 26 passages, quality assertions, baseline output (v1 control) | M/Med | #2, #3 |
| 5 | Structure extraction prompt + `parseStructure()` + `ExtractionJsonParser` reuse | M/Med | — |
| 6 | Enrichment extraction prompt + `parseEnrichment()` + `EnrichmentJsonParser` + graph context | M/Med | — |
| 7 | Cross-passage synthesis prompt + `parseSynthesis()` + entity cap + chunking | S/Med | — |
| 8 | `GenerationPipeline` multi-pass wiring, remove `parse(AnnotatedPassage)`, register cognitive edge types | M/Med | #5, #6, #7 |
| 9 | Run DarwinGenerationTest with multi-pass (v2), compare against v1 control baseline | M/Med | #4, #8 |
| 10 | Cross-subject comparison framework (`QualityComparison`) | S/Low | #2 |
| 11 | `GenerationVarianceTest` — multi-run variance measurement | S/Med | #1, #8 |

## References

- `MindMapExtractor.java:53-96` — current `SYSTEM_PROMPT`
- `MindMapExtractor.java:357-389` — `buildAnnotatedPrompt()` for pre-matched entity context
- `MindMapExtractor.java:280-355` — `buildUserPrompt()` with graph context, schemas, edge types
- `GenerationPipeline.java` — current single-pass orchestration
- `ExtractionJsonParser.java` — JSON response parser (reused for structure and synthesis passes)
- `biographies/darwin/quality-baseline.json` — current quality metrics (engram pathway)
- `biographies/darwin/corpus/passages.json` — 26 passages, ~2800 chars avg
- `DarwinGenerationTest.java` — current 10-passage generation test
- `DarwinGestationTest.java` — engram-pathway quality baseline producer
- `docs/specs/issue-1363-java-generation-pipeline/2026-12-12-java-generation-pipeline-design.md` — generation pipeline architecture
- `docs/specs/issue-1371-quality-inspection/2026-12-13-quality-inspection-design.md` — quality inspection framework
- `docs/specs/issue-1374-re-ingestion-convergence/2026-12-13-convergence-verification-design.md` — convergence measurement
- casehubio/neocortex#1375 — issue
- casehubio/neocortex#1365 — Franklin commissioning (gates cross-subject comparison)
- casehubio/neocortex#1370 — Epic: end-to-end cognitive pipeline cycle
