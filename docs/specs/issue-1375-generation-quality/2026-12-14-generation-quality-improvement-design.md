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

Quality improvement claims require: `(new_mean - old_mean) > 2 * max(new_stddev, old_stddev)` — a signal-to-noise threshold.

#### DarwinGenerationTest baseline

`DarwinGenerationTest` currently asserts minimal thresholds (5+ entities, 10 memories). Add a generation-pathway quality baseline:

```java
public record GenerationBaseline(
    String subject,
    String promptVersion,
    Instant generatedAt,
    int passagesProcessed,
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

The user prompt includes: the passage text, the list of entities from Pass 1, and the type schemas from TypeRegistry.

#### Pass 3 — Cross-Passage Synthesis (once per generation run)

After all passages are processed, one LLM call receives all extracted entity names grouped by type, and asks for missed cross-passage relationships:

```
You are a knowledge graph synthesis agent. Below is a complete list of
entities extracted from a biographical text, grouped by type. Identify
RELATIONSHIPS between entities that were mentioned in different passages
and may not have been connected during per-passage extraction.

Focus on:
- Mentor/student, collaborator, rival, friend relationships
- Influence chains (person influenced-by concept, concept derived-from project)
- Temporal connections (events that enabled or blocked other events)
- Organisational affiliations

Respond with JSON:
{
  "relationships": [
    {"source": "entity name", "target": "entity name", "type": "relationship-type",
     "confidence": "INFERRED", "reason": "brief explanation"}
  ]
}

Only include relationships that are well-supported by common knowledge about
this subject. Do not speculate.
```

The user prompt includes: all entity names grouped by subgraph type, the subject name, and registered edge types.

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
    enrichment = extractor.parseEnrichment(passage.text(), structure.entityNames(), tenantId)
    applyEnrichment(enrichment, tenantId)  // property updates, PAD, cognitive entities

after all passages:
    synthesis = extractor.parseSynthesis(allEntitiesByType, subjectName, tenantId)
    extractor.apply(synthesis, tenantId, principalId)  // cross-passage relationships
```

The `applyEnrichment()` method:
1. For each `EntityEnrichment`: resolve the entity by name, call `store.updateNode()` with the new properties and PAD values.
2. For each `cognitiveEntity`: create a new node in the COGNITIVE subgraph with `cognitiveKind` property, then create a `holds` edge from the holder entity to the cognitive entity. The holder is resolved by name from the graph.

#### Backward compatibility

The existing single-pass `parse()` and `extract()` methods remain. `GenerationConfig` gains a new field:

```java
public record GenerationConfig(
    // ... existing fields ...
    boolean multiPassEnabled   // default true for new code, false preserves old behaviour
) {}
```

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

- `DarwinGenerationTest` — updated to use multi-pass extraction, produce `generation-latest.json`, assert against pinned `generation-baseline.json`
- New assertions: orphan ratio < pinned baseline, entity reference coverage > pinned baseline, contradiction count < pinned baseline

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
| 2 | Baseline pinning (`GenerationBaseline`, split baseline/latest, `.gitignore`) | S/Low | — |
| 3 | Prompt version constant and quality file format | XS/Low | #2 |
| 4 | Structure extraction prompt + `parseStructure()` + `ExtractionJsonParser` reuse | M/Med | — |
| 5 | Enrichment extraction prompt + `parseEnrichment()` + `EnrichmentJsonParser` | M/Med | — |
| 6 | Cross-passage synthesis prompt + `parseSynthesis()` | S/Med | — |
| 7 | `GenerationPipeline` multi-pass wiring + `GenerationConfig.multiPassEnabled` | M/Med | #4, #5, #6 |
| 8 | `DarwinGenerationTest` update — full 26 passages, quality assertions, baseline output | M/Med | #2, #3, #7 |
| 9 | Cross-subject comparison framework (`QualityComparison`) | S/Low | #2 |
| 10 | `GenerationVarianceTest` — multi-run variance measurement | S/Med | #1, #7 |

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
