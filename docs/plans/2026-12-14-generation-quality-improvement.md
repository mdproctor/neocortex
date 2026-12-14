# Generation Quality Improvement — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use
> subagent-driven-development (recommended) or executing-plans to
> implement this plan task-by-task. Each task follows TDD
> (test-driven-development) and uses ide-tooling for structural
> editing. Steps use checkbox (`- [ ]`) syntax for tracking.

**Spec:** `docs/specs/issue-1375-generation-quality/2026-12-14-generation-quality-improvement-design.md`
**Focal issue:** #1375 — Generation quality improvement
**Issue group:** #1375

**Goal:** Split the monolithic extraction prompt into focused sequential passes (structure, enrichment, synthesis), add variance measurement and baseline pinning infrastructure, and wire prompt versioning — so extraction quality improvement can be measured against a stable reference.

**Architecture:** The generation pipeline currently uses one LLM call per passage that extracts everything at once (entities, relationships, contradictions, mentions, PAD affect). This plan splits it into Pass 1 (entity + relationship structure), Pass 2 (property enrichment + affect + cognitive content), and Pass 3 (cross-passage relationship synthesis). Quality baselines are pinned with pre/post-gestation snapshots and prompt version tracking.

**Tech Stack:** Java 21, Quarkus 3.39.3, JUnit 5, AssertJ

## Global Constraints

- `inference-api` is zero-dep — no casehub imports, no Quarkus
- CDI decorator ordering matters — see contributor-guide §CDI Decorator Priority Chain Summary
- Memory backend exclusivity — do NOT combine `memory-inmem` with `memory-jpa` or `memory-sqlite`
- Use `mvn` not `./mvnw` — wrapper not configured
- All commits reference an issue: `Refs #1375`
- Use IntelliJ MCP (`ide_insert_member`, `ide_replace_member`, `ide_edit_member`) for structural editing
- Use IntelliJ MCP (`ide_find_references`, `ide_find_class`, `ide_search_text`) for navigation

---

## Batch 1: Quality measurement infrastructure

### Task 1: QualitySnapshot and GenerationBaseline records + file I/O

**Files:**
- Create: `generation-pipeline/src/main/java/io/casehub/neocortex/generation/QualitySnapshot.java`
- Create: `generation-pipeline/src/main/java/io/casehub/neocortex/generation/GenerationBaseline.java`
- Create: `generation-pipeline/src/main/java/io/casehub/neocortex/generation/BaselineIO.java`
- Test: `generation-pipeline/src/test/java/io/casehub/neocortex/generation/GenerationBaselineTest.java`

**Interfaces:**
- Produces: `QualitySnapshot(int nodes, int edges, int memories, double orphanRatio, double entityReferenceCoverage, int contradictions, int lowConfidenceNodes, Map<String, Integer> nodesBySubgraph, Map<String, Integer> edgesByType)`
- Produces: `GenerationBaseline(String subject, String promptVersion, String pipeline, Instant generatedAt, int passagesProcessed, QualitySnapshot preGestation, QualitySnapshot postGestation)`
- Produces: `BaselineIO.write(GenerationBaseline, Path)`, `BaselineIO.read(Path) → GenerationBaseline`

- [ ] **Step 1: Write failing test for QualitySnapshot serialization**

```java
package io.casehub.neocortex.generation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

class GenerationBaselineTest {

    @Test
    void baselineRoundTrips(@TempDir Path tmp) throws Exception {
        var snapshot = new QualitySnapshot(100, 200, 50, 0.3, 0.6, 10, 25,
                Map.of("person", 40, "concept", 60),
                Map.of("influenced-by", 80, "created", 120));
        var baseline = new GenerationBaseline("darwin", "v1-monolithic", "generation",
                Instant.parse("2026-12-14T00:00:00Z"), 26, snapshot, snapshot);

        Path file = tmp.resolve("generation-baseline.json");
        BaselineIO.write(baseline, file);
        var loaded = BaselineIO.read(file);

        assertThat(loaded.subject()).isEqualTo("darwin");
        assertThat(loaded.promptVersion()).isEqualTo("v1-monolithic");
        assertThat(loaded.pipeline()).isEqualTo("generation");
        assertThat(loaded.preGestation().nodes()).isEqualTo(100);
        assertThat(loaded.preGestation().orphanRatio()).isEqualTo(0.3);
        assertThat(loaded.postGestation().edgesByType()).containsEntry("influenced-by", 80);
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn test -pl generation-pipeline -Dtest=GenerationBaselineTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: compilation error — classes don't exist yet

- [ ] **Step 3: Implement QualitySnapshot record**

```java
package io.casehub.neocortex.generation;

import java.util.Map;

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

- [ ] **Step 4: Implement GenerationBaseline record**

```java
package io.casehub.neocortex.generation;

import java.time.Instant;

public record GenerationBaseline(
    String subject,
    String promptVersion,
    String pipeline,
    Instant generatedAt,
    int passagesProcessed,
    QualitySnapshot preGestation,
    QualitySnapshot postGestation
) {}
```

- [ ] **Step 5: Implement BaselineIO using jakarta.json**

```java
package io.casehub.neocortex.generation;

import jakarta.json.Json;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;
import jakarta.json.JsonReader;
import jakarta.json.JsonWriter;
import jakarta.json.JsonWriterFactory;
import jakarta.json.stream.JsonGenerator;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

public final class BaselineIO {

    private static final JsonWriterFactory PRETTY =
            Json.createWriterFactory(Map.of(JsonGenerator.PRETTY_PRINTING, true));

    private BaselineIO() {}

    public static void write(GenerationBaseline baseline, Path path) throws IOException {
        JsonObjectBuilder root = Json.createObjectBuilder()
                .add("subject", baseline.subject())
                .add("promptVersion", baseline.promptVersion())
                .add("pipeline", baseline.pipeline())
                .add("generatedAt", baseline.generatedAt().toString())
                .add("passagesProcessed", baseline.passagesProcessed())
                .add("preGestation", snapshotToJson(baseline.preGestation()))
                .add("postGestation", snapshotToJson(baseline.postGestation()));

        var sw = new StringWriter();
        try (JsonWriter writer = PRETTY.createWriter(sw)) {
            writer.writeObject(root.build());
        }
        Files.writeString(path, sw.toString() + "\n");
    }

    public static GenerationBaseline read(Path path) throws IOException {
        String content = Files.readString(path);
        try (JsonReader reader = Json.createReader(new StringReader(content))) {
            JsonObject obj = reader.readObject();
            return new GenerationBaseline(
                    obj.getString("subject"),
                    obj.getString("promptVersion"),
                    obj.getString("pipeline"),
                    Instant.parse(obj.getString("generatedAt")),
                    obj.getInt("passagesProcessed"),
                    jsonToSnapshot(obj.getJsonObject("preGestation")),
                    jsonToSnapshot(obj.getJsonObject("postGestation")));
        }
    }

    private static JsonObjectBuilder snapshotToJson(QualitySnapshot s) {
        var builder = Json.createObjectBuilder()
                .add("nodes", s.nodes())
                .add("edges", s.edges())
                .add("memories", s.memories())
                .add("orphanRatio", s.orphanRatio())
                .add("entityReferenceCoverage", s.entityReferenceCoverage())
                .add("contradictions", s.contradictions())
                .add("lowConfidenceNodes", s.lowConfidenceNodes());

        var subgraphs = Json.createObjectBuilder();
        s.nodesBySubgraph().forEach(subgraphs::add);
        builder.add("nodesBySubgraph", subgraphs);

        var edgeTypes = Json.createObjectBuilder();
        s.edgesByType().forEach(edgeTypes::add);
        builder.add("edgesByType", edgeTypes);

        return builder;
    }

    private static QualitySnapshot jsonToSnapshot(JsonObject obj) {
        Map<String, Integer> nodesBySubgraph = new LinkedHashMap<>();
        obj.getJsonObject("nodesBySubgraph").forEach((k, v) ->
                nodesBySubgraph.put(k, ((jakarta.json.JsonNumber) v).intValue()));
        Map<String, Integer> edgesByType = new LinkedHashMap<>();
        obj.getJsonObject("edgesByType").forEach((k, v) ->
                edgesByType.put(k, ((jakarta.json.JsonNumber) v).intValue()));
        return new QualitySnapshot(
                obj.getInt("nodes"), obj.getInt("edges"), obj.getInt("memories"),
                obj.getJsonNumber("orphanRatio").doubleValue(),
                obj.getJsonNumber("entityReferenceCoverage").doubleValue(),
                obj.getInt("contradictions"), obj.getInt("lowConfidenceNodes"),
                nodesBySubgraph, edgesByType);
    }
}
```

- [ ] **Step 6: Run test to verify it passes**

Run: `mvn test -pl generation-pipeline -Dtest=GenerationBaselineTest`
Expected: PASS

- [ ] **Step 7: Commit**

```bash
git add generation-pipeline/src/main/java/io/casehub/neocortex/generation/QualitySnapshot.java \
       generation-pipeline/src/main/java/io/casehub/neocortex/generation/GenerationBaseline.java \
       generation-pipeline/src/main/java/io/casehub/neocortex/generation/BaselineIO.java \
       generation-pipeline/src/test/java/io/casehub/neocortex/generation/GenerationBaselineTest.java
git commit -m "feat(generation): add GenerationBaseline, QualitySnapshot, and BaselineIO Refs #1375"
```

### Task 2: VarianceEnvelope infrastructure

**Files:**
- Create: `generation-pipeline/src/main/java/io/casehub/neocortex/generation/VarianceEnvelope.java`
- Create: `generation-pipeline/src/main/java/io/casehub/neocortex/generation/MetricRange.java`
- Test: `generation-pipeline/src/test/java/io/casehub/neocortex/generation/VarianceEnvelopeTest.java`

**Interfaces:**
- Consumes: `GenerationBaseline`, `QualitySnapshot` from Task 1
- Produces: `MetricRange(double mean, double stdDev, double min, double max, double coefficientOfVariation)`
- Produces: `VarianceEnvelope(String subject, String promptVersion, int sampleSize, Map<String, MetricRange> metrics, Instant measuredAt)`
- Produces: `VarianceEnvelope.compute(List<GenerationBaseline>)`, `VarianceEnvelope.isSignificant(MetricRange oldMetric, MetricRange newMetric, int n) → boolean`

- [ ] **Step 1: Write failing test**

```java
package io.casehub.neocortex.generation;

import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

class VarianceEnvelopeTest {

    @Test
    void computesMetricRanges() {
        var baselines = List.of(
                baseline(100, 200, 0.3),
                baseline(110, 220, 0.28),
                baseline(105, 210, 0.31),
                baseline(95, 190, 0.33),
                baseline(100, 200, 0.29));

        var envelope = VarianceEnvelope.compute("darwin", "v1-monolithic", baselines);

        assertThat(envelope.sampleSize()).isEqualTo(5);
        assertThat(envelope.metrics()).containsKey("preGestation.nodes");
        var nodesRange = envelope.metrics().get("preGestation.nodes");
        assertThat(nodesRange.mean()).isEqualTo(102.0);
        assertThat(nodesRange.min()).isEqualTo(95.0);
        assertThat(nodesRange.max()).isEqualTo(110.0);
        assertThat(nodesRange.stdDev()).isGreaterThan(0);
    }

    @Test
    void significanceDetectsRealImprovement() {
        var old = new MetricRange(100.0, 5.0, 90, 110, 0.05);
        var improved = new MetricRange(120.0, 5.0, 110, 130, 0.04);
        assertThat(VarianceEnvelope.isSignificant(old, improved, 5)).isTrue();
    }

    @Test
    void significanceRejectsNoise() {
        var old = new MetricRange(100.0, 5.0, 90, 110, 0.05);
        var noise = new MetricRange(103.0, 5.0, 93, 113, 0.05);
        assertThat(VarianceEnvelope.isSignificant(old, noise, 5)).isFalse();
    }

    private GenerationBaseline baseline(int nodes, int edges, double orphanRatio) {
        var snapshot = new QualitySnapshot(nodes, edges, 50, orphanRatio, 0.5, 10, 20,
                Map.of(), Map.of());
        return new GenerationBaseline("darwin", "v1-monolithic", "generation",
                Instant.now(), 26, snapshot, snapshot);
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn test -pl generation-pipeline -Dtest=VarianceEnvelopeTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: compilation error

- [ ] **Step 3: Implement MetricRange record**

```java
package io.casehub.neocortex.generation;

public record MetricRange(
    double mean,
    double stdDev,
    double min,
    double max,
    double coefficientOfVariation
) {}
```

- [ ] **Step 4: Implement VarianceEnvelope**

```java
package io.casehub.neocortex.generation;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

public record VarianceEnvelope(
    String subject,
    String promptVersion,
    int sampleSize,
    Map<String, MetricRange> metrics,
    Instant measuredAt
) {

    public static VarianceEnvelope compute(String subject, String promptVersion,
                                            List<GenerationBaseline> baselines) {
        Map<String, MetricRange> metrics = new LinkedHashMap<>();
        addRange(metrics, "preGestation.nodes", baselines, b -> b.preGestation().nodes());
        addRange(metrics, "preGestation.edges", baselines, b -> b.preGestation().edges());
        addRange(metrics, "preGestation.orphanRatio", baselines, b -> b.preGestation().orphanRatio());
        addRange(metrics, "preGestation.entityReferenceCoverage", baselines, b -> b.preGestation().entityReferenceCoverage());
        addRange(metrics, "preGestation.contradictions", baselines, b -> b.preGestation().contradictions());
        addRange(metrics, "postGestation.nodes", baselines, b -> b.postGestation().nodes());
        addRange(metrics, "postGestation.edges", baselines, b -> b.postGestation().edges());
        addRange(metrics, "postGestation.orphanRatio", baselines, b -> b.postGestation().orphanRatio());
        addRange(metrics, "postGestation.entityReferenceCoverage", baselines, b -> b.postGestation().entityReferenceCoverage());
        addRange(metrics, "postGestation.contradictions", baselines, b -> b.postGestation().contradictions());
        return new VarianceEnvelope(subject, promptVersion, baselines.size(), metrics, Instant.now());
    }

    public static boolean isSignificant(MetricRange oldMetric, MetricRange newMetric, int n) {
        double combinedSE = Math.sqrt(
                (oldMetric.stdDev() * oldMetric.stdDev()) / n +
                (newMetric.stdDev() * newMetric.stdDev()) / n);
        return Math.abs(newMetric.mean() - oldMetric.mean()) > 2.0 * combinedSE;
    }

    private static void addRange(Map<String, MetricRange> metrics, String name,
                                  List<GenerationBaseline> baselines,
                                  ToDoubleFunction<GenerationBaseline> extractor) {
        double[] values = baselines.stream().mapToDouble(extractor).toArray();
        double sum = 0;
        double min = Double.MAX_VALUE;
        double max = Double.MIN_VALUE;
        for (double v : values) {
            sum += v;
            if (v < min) min = v;
            if (v > max) max = v;
        }
        double mean = sum / values.length;
        double variance = 0;
        for (double v : values) {
            variance += (v - mean) * (v - mean);
        }
        double stdDev = Math.sqrt(variance / values.length);
        double cv = mean != 0 ? stdDev / Math.abs(mean) : 0;
        metrics.put(name, new MetricRange(mean, stdDev, min, max, cv));
    }
}
```

- [ ] **Step 5: Run test to verify it passes**

Run: `mvn test -pl generation-pipeline -Dtest=VarianceEnvelopeTest`
Expected: PASS

- [ ] **Step 6: Commit**

```bash
git add generation-pipeline/src/main/java/io/casehub/neocortex/generation/VarianceEnvelope.java \
       generation-pipeline/src/main/java/io/casehub/neocortex/generation/MetricRange.java \
       generation-pipeline/src/test/java/io/casehub/neocortex/generation/VarianceEnvelopeTest.java
git commit -m "feat(generation): add VarianceEnvelope and MetricRange for noise floor measurement Refs #1375"
```

### Task 3: Prompt version constant

**Files:**
- Modify: `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/MindMapExtractor.java`

**Interfaces:**
- Produces: `MindMapExtractor.PROMPT_VERSION` — public static final String

- [ ] **Step 1: Add PROMPT_VERSION constant**

Add to `MindMapExtractor` after line 51 (`private static final int MAX_CONTEXT_NODES = 20;`):

```java
public static final String PROMPT_VERSION = "v1-monolithic";
```

- [ ] **Step 2: Run existing tests to verify nothing breaks**

Run: `mvn test -pl mindmap-intelligence -Dtest=MindMapExtractorTest`
Expected: PASS (no behaviour change)

- [ ] **Step 3: Commit**

```bash
git add mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/MindMapExtractor.java
git commit -m "feat(extraction): add PROMPT_VERSION constant to MindMapExtractor Refs #1375"
```

---

## Batch 2: Multi-pass extraction prompts and parsers

### Task 4: Structure extraction prompt + parseStructure()

**Files:**
- Modify: `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/MindMapExtractor.java`
- Test: `mindmap-intelligence/src/test/java/io/casehub/neocortex/mindmap/intelligence/MindMapExtractorAnnotatedTest.java` (or new test class)

**Interfaces:**
- Consumes: `AnnotatedPassage`, `ExtractionJsonParser.parse()`, `buildAnnotatedPrompt()`, `retrieveContext()`, `buildUserPrompt()`
- Produces: `MindMapExtractor.parseStructure(AnnotatedPassage, String) → ParsedExtraction`

- [ ] **Step 1: Write failing test for parseStructure**

Verify that `parseStructure()` exists and delegates to `invokeLlm()` with the structure-specific prompt. Use a mock LLM provider that returns a known JSON response with entities and relationships but NO contradictions, NO PAD, NO cognitive types.

```java
@Test
void parseStructureReturnsEntitiesAndRelationships() {
    // Set up mock LLM that returns structure-only JSON
    String mockResponse = """
        {"entities": [{"name": "Darwin", "type": "PERSON", "confidence": "STATED"}],
         "relationships": [{"source": "Darwin", "target": "Henslow", "type": "student-of", "confidence": "STATED"}],
         "mentions": [{"entity": "Darwin", "surface": "Charles Darwin", "index": 0}]}
        """;
    // ... wire mock provider

    var annotated = new AnnotatedPassage("Charles Darwin studied under Henslow.",
            List.of(), List.of(), List.of(), null, null, null);
    var result = extractor.parseStructure(annotated, TENANT);

    assertThat(result).isNotNull();
    assertThat(result.entities()).hasSize(1);
    assertThat(result.relationships()).hasSize(1);
    assertThat(result.contradictions()).isEmpty();
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn test -pl mindmap-intelligence -Dtest=MindMapExtractorAnnotatedTest#parseStructureReturnsEntitiesAndRelationships`
Expected: compilation error — `parseStructure` doesn't exist

- [ ] **Step 3: Add STRUCTURE_PROMPT constant and parseStructure method**

Add to `MindMapExtractor`:

```java
private static final String STRUCTURE_PROMPT = """
    You are a knowledge graph structure extraction agent. Given a text passage \
    and existing graph context, extract ENTITIES and RELATIONSHIPS.

    Your primary goal is CONNECTIVITY: every entity MUST connect to at least one \
    other entity via a relationship. An isolated entity with no relationships is \
    a failure.

    Respond with a JSON object:
    {
      "entities": [
        {"name": "...", "type": "PERSON|PROJECT|RESEARCH_AREA|ORGANISATION|CONCEPT|GENERAL|PLACE|ACTIVITY", \
    "confidence": "STATED|INFERRED|SPECULATED"}
      ],
      "relationships": [
        {"source": "entity name", "target": "entity name", "type": "relationship-type", \
    "confidence": "STATED|INFERRED|SPECULATED"}
      ],
      "mentions": [
        {"entity": "canonical entity name", "surface": "exact text", "index": 0}
      ]
    }

    Rules:
    - Extract entities and relationships explicitly or strongly implied in the text
    - EVERY entity MUST have at least one relationship. If you cannot find a \
    relationship for an entity, do not extract it
    - Create cross-type relationships: person→concept (influenced-by), \
    person→project (created, contributed-to), person→place (lived-in, visited), \
    person→organisation (member-of), person→goal (pursues)
    - Use existing graph context to avoid duplicates
    - Use recently mentioned entities to resolve pronouns
    - Report every mention (including pronouns and definite descriptions)
    - Respond with valid JSON only""";

public ParsedExtraction parseStructure(AnnotatedPassage annotated, String tenantId) {
    if (annotated == null || annotated.originalText().isBlank()) return null;
    if (agentProviderInstance.isUnsatisfied()) return null;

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
```

- [ ] **Step 4: Run test to verify it passes**

Run: `mvn test -pl mindmap-intelligence -Dtest=MindMapExtractorAnnotatedTest#parseStructureReturnsEntitiesAndRelationships`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/MindMapExtractor.java \
       mindmap-intelligence/src/test/java/io/casehub/neocortex/mindmap/intelligence/MindMapExtractorAnnotatedTest.java
git commit -m "feat(extraction): add STRUCTURE_PROMPT and parseStructure() for Pass 1 Refs #1375"
```

### Task 5: Enrichment extraction prompt + parseEnrichment() + EnrichmentJsonParser

**Files:**
- Create: `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/EnrichmentResult.java`
- Create: `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/EntityEnrichment.java`
- Create: `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/EnrichmentJsonParser.java`
- Modify: `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/MindMapExtractor.java`
- Test: `mindmap-intelligence/src/test/java/io/casehub/neocortex/mindmap/intelligence/EnrichmentJsonParserTest.java`

**Interfaces:**
- Consumes: `ExtractionJsonParser` (reuses utility methods), `MindMapExtractor.retrieveContext()`, TypeRegistry
- Produces: `EntityEnrichment(String entityName, Map<String, String> properties, Double pleasure, Double arousal, Double dominance, String cognitiveKind)`
- Produces: `EnrichmentResult(List<EntityEnrichment> enrichments, List<ParsedContradiction> contradictions, List<ParsedEntity> cognitiveEntities)`
- Produces: `EnrichmentJsonParser.parse(String) → EnrichmentResult`
- Produces: `MindMapExtractor.parseEnrichment(String passageText, List<String> entityNames, String tenantId) → EnrichmentResult`

- [ ] **Step 1: Write failing test for EnrichmentJsonParser**

```java
package io.casehub.neocortex.mindmap.intelligence;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class EnrichmentJsonParserTest {

    @Test
    void parsesEnrichmentsWithPadAndProperties() {
        String json = """
            {"enrichments": [
                {"entity": "Darwin", "properties": {"born": "1809"}, "pad": {"pleasure": 0.2, "arousal": -0.3, "dominance": 0.5}, "cognitiveKind": null}
            ], "contradictions": [], "cognitive_entities": []}
            """;
        var result = EnrichmentJsonParser.parse(json);
        assertThat(result).isNotNull();
        assertThat(result.enrichments()).hasSize(1);
        assertThat(result.enrichments().get(0).entityName()).isEqualTo("Darwin");
        assertThat(result.enrichments().get(0).properties()).containsEntry("born", "1809");
        assertThat(result.enrichments().get(0).pleasure()).isEqualTo(0.2);
    }

    @Test
    void parsesCognitiveEntities() {
        String json = """
            {"enrichments": [], "contradictions": [],
             "cognitive_entities": [
                {"name": "Evolution by natural selection", "type": "BELIEF", "properties": {"domain": "biology"},
                 "confidence": "STATED", "holder": "Darwin"}
            ]}
            """;
        var result = EnrichmentJsonParser.parse(json);
        assertThat(result.cognitiveEntities()).hasSize(1);
        assertThat(result.cognitiveEntities().get(0).name()).isEqualTo("Evolution by natural selection");
        assertThat(result.cognitiveEntities().get(0).type()).isEqualTo("BELIEF");
    }

    @Test
    void returnsNullForInvalidInput() {
        assertThat(EnrichmentJsonParser.parse(null)).isNull();
        assertThat(EnrichmentJsonParser.parse("")).isNull();
        assertThat(EnrichmentJsonParser.parse("not json")).isNull();
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `mvn test -pl mindmap-intelligence -Dtest=EnrichmentJsonParserTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: compilation error

- [ ] **Step 3: Implement EntityEnrichment and EnrichmentResult records**

```java
// EntityEnrichment.java
package io.casehub.neocortex.mindmap.intelligence;

import java.util.Map;

public record EntityEnrichment(
    String entityName,
    Map<String, String> properties,
    Double pleasure,
    Double arousal,
    Double dominance,
    String cognitiveKind
) {}
```

```java
// EnrichmentResult.java
package io.casehub.neocortex.mindmap.intelligence;

import java.util.List;

public record EnrichmentResult(
    List<EntityEnrichment> enrichments,
    List<ParsedContradiction> contradictions,
    List<ParsedEntity> cognitiveEntities
) {}
```

- [ ] **Step 4: Implement EnrichmentJsonParser**

Reuses `ExtractionJsonParser` static utility methods (make them package-visible if needed: `extractArray`, `splitArrayObjects`, `extractString`, `extractStringMap`, `extractDoubleFromObject`).

```java
package io.casehub.neocortex.mindmap.intelligence;

import io.casehub.neocortex.cognitive.ConfidenceOrigin;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

final class EnrichmentJsonParser {

    private static final Logger LOG = Logger.getLogger(EnrichmentJsonParser.class.getName());

    private EnrichmentJsonParser() {}

    static EnrichmentResult parse(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String json = ExtractionJsonParser.extractFirstJsonObject(raw);
        if (json == null) return null;
        try {
            return parseJsonObject(json);
        } catch (Exception e) {
            LOG.warning("Failed to parse enrichment JSON: " + e.getMessage());
            return null;
        }
    }

    private static EnrichmentResult parseJsonObject(String json) {
        List<EntityEnrichment> enrichments = new ArrayList<>();
        String enrichmentsJson = ExtractionJsonParser.extractArray(json, "enrichments");
        if (enrichmentsJson != null) {
            for (String obj : ExtractionJsonParser.splitArrayObjects(enrichmentsJson)) {
                enrichments.add(parseEnrichment(obj));
            }
        }

        List<ParsedContradiction> contradictions = new ArrayList<>();
        String contradictionsJson = ExtractionJsonParser.extractArray(json, "contradictions");
        if (contradictionsJson != null) {
            for (String obj : ExtractionJsonParser.splitArrayObjects(contradictionsJson)) {
                contradictions.add(parseContradiction(obj));
            }
        }

        List<ParsedEntity> cognitiveEntities = new ArrayList<>();
        String cognitiveJson = ExtractionJsonParser.extractArray(json, "cognitive_entities");
        if (cognitiveJson != null) {
            for (String obj : ExtractionJsonParser.splitArrayObjects(cognitiveJson)) {
                cognitiveEntities.add(parseCognitiveEntity(obj));
            }
        }

        return new EnrichmentResult(enrichments, contradictions, cognitiveEntities);
    }

    private static EntityEnrichment parseEnrichment(String obj) {
        String entity = ExtractionJsonParser.extractString(obj, "entity");
        Map<String, String> props = ExtractionJsonParser.extractStringMap(obj, "properties");
        Double pleasure = ExtractionJsonParser.extractDoubleFromObject(obj, "pad", "pleasure");
        Double arousal = ExtractionJsonParser.extractDoubleFromObject(obj, "pad", "arousal");
        Double dominance = ExtractionJsonParser.extractDoubleFromObject(obj, "pad", "dominance");
        String cognitiveKind = ExtractionJsonParser.extractString(obj, "cognitiveKind");
        if ("null".equals(cognitiveKind)) cognitiveKind = null;
        return new EntityEnrichment(entity, props, pleasure, arousal, dominance, cognitiveKind);
    }

    private static ParsedContradiction parseContradiction(String obj) {
        return new ParsedContradiction(
                ExtractionJsonParser.extractString(obj, "entity"),
                ExtractionJsonParser.extractString(obj, "property"),
                ExtractionJsonParser.extractString(obj, "existing"),
                ExtractionJsonParser.extractString(obj, "extracted"),
                ExtractionJsonParser.extractString(obj, "explanation"));
    }

    private static ParsedEntity parseCognitiveEntity(String obj) {
        String name = ExtractionJsonParser.extractString(obj, "name");
        String type = ExtractionJsonParser.extractString(obj, "type");
        Map<String, String> props = ExtractionJsonParser.extractStringMap(obj, "properties");
        String conf = ExtractionJsonParser.extractString(obj, "confidence");
        ConfidenceOrigin origin;
        try { origin = ConfidenceOrigin.valueOf(conf); }
        catch (Exception e) { origin = ConfidenceOrigin.INFERRED; }
        return new ParsedEntity(name, type, props, origin, null, null, null);
    }
}
```

- [ ] **Step 5: Make ExtractionJsonParser utility methods package-visible**

Change `extractFirstJsonObject`, `extractArray`, `splitArrayObjects`, `extractString`, `extractStringMap`, `extractDoubleFromObject` from `private` to package-private (remove `private` modifier). They are already in the same package.

Note: `extractFirstJsonObject` is currently private — it's called only from `parse()`. Make it `static String` (package-visible).

- [ ] **Step 6: Add ENRICHMENT_PROMPT and parseEnrichment to MindMapExtractor**

Add to `MindMapExtractor`:

```java
private static final String ENRICHMENT_PROMPT = """
    You are a knowledge graph enrichment agent. Given a text passage and a list \
    of entities already extracted from it, extract PROPERTIES, AFFECT, and \
    COGNITIVE CONTENT for each entity.

    Respond with a JSON object:
    {
      "enrichments": [
        {"entity": "canonical name", \
    "properties": {"key": "value"}, \
    "pad": {"pleasure": ..., "arousal": ..., "dominance": ...}, \
    "cognitiveKind": "belief|intention|prediction|judgment|fear|desire|null"}
      ],
      "contradictions": [
        {"entity": "name", "property": "...", "existing": "old", "extracted": "new", \
    "explanation": "why they conflict"}
      ],
      "cognitive_entities": [
        {"name": "...", "type": "BELIEF|INTENTION|PREDICTION|JUDGMENT|FEAR|DESIRE", \
    "properties": {"key": "value"}, \
    "confidence": "STATED|INFERRED|SPECULATED", \
    "holder": "entity name that holds this belief/intention/etc"}
      ]
    }

    Rules:
    - For each entity, extract all observable properties from the text
    - Include PAD (pleasure, arousal, dominance in [-1, 1]) only when the text \
    conveys how the subject feels about the entity. Omit for neutral mentions.
    - Extract cognitive content (beliefs, intentions, predictions, judgments, \
    fears, desires) as separate cognitive_entities linked to their holder
    - Flag contradictions when extracted facts conflict with existing graph data
    - Respond with valid JSON only""";

public EnrichmentResult parseEnrichment(String passageText, List<String> entityNames,
                                         String tenantId) {
    if (passageText == null || passageText.isBlank()) return null;
    if (agentProviderInstance.isUnsatisfied()) return null;

    var sb = new StringBuilder();
    sb.append("Text passage:\n").append(passageText).append("\n\n");
    sb.append("Entities extracted from this passage:\n");
    for (String name : entityNames) {
        sb.append("- ").append(name);
        MindMapNode node = store.resolveNode(name, null, tenantId);
        if (node != null && !node.properties().isEmpty()) {
            sb.append(" (current properties: ");
            node.properties().forEach((k, v) -> sb.append(k).append("=").append(v).append(", "));
            sb.setLength(sb.length() - 2);
            sb.append(")");
        }
        sb.append("\n");
    }

    if (typeRegistry != null) {
        sb.append("\n");
        Map<String, Map<String, io.casehub.neocortex.mindmap.SchemaField>> schemas = new LinkedHashMap<>();
        for (String name : entityNames) {
            MindMapNode node = store.resolveNode(name, null, tenantId);
            if (node != null && node.subgraphType() != null) {
                String type = node.property("cognitiveKind").orElse(node.subgraphType());
                schemas.computeIfAbsent(type, t -> typeRegistry.schemaFor(t, tenantId));
            }
        }
        String hint = buildSchemaHint(schemas);
        if (!hint.isEmpty()) sb.append(hint);
    }

    String llmResponse = invokeLlm(ENRICHMENT_PROMPT, sb.toString());
    if (llmResponse == null) return null;
    return EnrichmentJsonParser.parse(llmResponse);
}
```

- [ ] **Step 7: Run all tests**

Run: `mvn test -pl mindmap-intelligence`
Expected: PASS (all existing tests plus new EnrichmentJsonParserTest)

- [ ] **Step 8: Commit**

```bash
git add mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/EntityEnrichment.java \
       mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/EnrichmentResult.java \
       mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/EnrichmentJsonParser.java \
       mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/MindMapExtractor.java \
       mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/ExtractionJsonParser.java \
       mindmap-intelligence/src/test/java/io/casehub/neocortex/mindmap/intelligence/EnrichmentJsonParserTest.java
git commit -m "feat(extraction): add ENRICHMENT_PROMPT, parseEnrichment(), and EnrichmentJsonParser for Pass 2 Refs #1375"
```

### Task 6: Cross-passage synthesis prompt + parseSynthesis()

**Files:**
- Modify: `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/MindMapExtractor.java`
- Test: existing test file from Task 4

**Interfaces:**
- Consumes: `ExtractionJsonParser.parse()` (synthesis returns same schema as structure pass)
- Produces: `MindMapExtractor.parseSynthesis(Map<String, List<String>> entitiesByType, String subjectName, String tenantId) → ParsedExtraction`

- [ ] **Step 1: Write failing test**

```java
@Test
void parseSynthesisReturnsInferredRelationships() {
    String mockResponse = """
        {"entities": [],
         "relationships": [{"source": "Darwin", "target": "Henslow", "type": "mentor", "confidence": "INFERRED"}],
         "mentions": []}
        """;
    // wire mock provider

    var entitiesByType = Map.of(
            "person", List.of("Darwin", "Henslow", "Hooker"),
            "concept", List.of("Natural Selection"));
    var result = extractor.parseSynthesis(entitiesByType, "Charles Darwin", TENANT);

    assertThat(result).isNotNull();
    assertThat(result.relationships()).isNotEmpty();
}
```

- [ ] **Step 2: Run test to verify it fails**

Expected: compilation error — `parseSynthesis` doesn't exist

- [ ] **Step 3: Add SYNTHESIS_PROMPT and parseSynthesis to MindMapExtractor**

```java
private static final String SYNTHESIS_PROMPT = """
    You are a knowledge graph synthesis agent. Below is a list of entities \
    extracted from a biographical text, grouped by type, along with passage \
    excerpts where each entity was mentioned. Identify RELATIONSHIPS between \
    entities that appeared in different passages and were not connected during \
    per-passage extraction.

    Focus on:
    - Mentor/student, collaborator, rival, friend relationships
    - Influence chains (person influenced-by concept, concept derived-from project)
    - Temporal connections (events that enabled or blocked other events)
    - Organisational affiliations

    Respond with a JSON object:
    {
      "entities": [],
      "relationships": [
        {"source": "entity name", "target": "entity name", "type": "relationship-type", \
    "confidence": "INFERRED"}
      ],
      "mentions": []
    }

    Only include relationships supported by the passage text provided. Do not \
    add relationships from general knowledge.""";

private static final int MAX_SYNTHESIS_ENTITIES = 500;

public ParsedExtraction parseSynthesis(Map<String, List<String>> entitiesByType,
                                        String subjectName, String tenantId) {
    if (entitiesByType.isEmpty()) return null;
    if (agentProviderInstance.isUnsatisfied()) return null;

    var sb = new StringBuilder();
    sb.append("Subject: ").append(subjectName).append("\n\n");
    sb.append("Entities extracted from the biographical text:\n");
    int count = 0;
    for (var entry : entitiesByType.entrySet()) {
        sb.append("\n## ").append(entry.getKey().toUpperCase()).append("\n");
        for (String name : entry.getValue()) {
            if (count >= MAX_SYNTHESIS_ENTITIES) break;
            sb.append("- ").append(name).append("\n");
            count++;
        }
        if (count >= MAX_SYNTHESIS_ENTITIES) break;
    }

    List<EdgeTypeDefinition> edgeTypes = store.registeredEdgeTypes();
    if (!edgeTypes.isEmpty()) {
        sb.append("\nRegistered relationship types (prefer these):\n");
        for (EdgeTypeDefinition def : edgeTypes) {
            sb.append("- ").append(def.canonical()).append("\n");
        }
    }

    String llmResponse = invokeLlm(SYNTHESIS_PROMPT, sb.toString());
    if (llmResponse == null) return null;
    return ExtractionJsonParser.parse(llmResponse);
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `mvn test -pl mindmap-intelligence -Dtest=MindMapExtractorAnnotatedTest`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/MindMapExtractor.java \
       mindmap-intelligence/src/test/java/io/casehub/neocortex/mindmap/intelligence/MindMapExtractorAnnotatedTest.java
git commit -m "feat(extraction): add SYNTHESIS_PROMPT and parseSynthesis() for Pass 3 Refs #1375"
```

---

## Batch 3: Pipeline wiring and test update

### Task 7: Wire multi-pass extraction into GenerationPipeline

**Files:**
- Modify: `generation-pipeline/src/main/java/io/casehub/neocortex/generation/GenerationPipeline.java`
- Modify: `generation-pipeline/src/main/java/io/casehub/neocortex/generation/GenerationResult.java`
- Modify: `generation-pipeline/src/test/java/io/casehub/neocortex/generation/GenerationPipelineTest.java`

**Interfaces:**
- Consumes: `MindMapExtractor.parseStructure()`, `MindMapExtractor.parseEnrichment()`, `MindMapExtractor.parseSynthesis()`, `MindMapExtractor.apply()`, `EnrichmentResult`, `EntityEnrichment`
- Produces: Updated `GenerationPipeline.generate()` using 2-pass + synthesis

- [ ] **Step 1: Update GenerationPipelineTest for multi-pass**

Add a test that verifies the pipeline calls `parseStructure` then `parseEnrichment` for each passage, and `parseSynthesis` once at the end. Use mocks.

- [ ] **Step 2: Run test to verify it fails**

Expected: FAIL (pipeline still uses single-pass `parse`)

- [ ] **Step 3: Register cognitive edge types in createSubgraphs()**

Add to `createSubgraphs()`:

```java
for (String kind : List.of("belief", "intention", "prediction", "judgment", "fear", "desire")) {
    try {
        mindMap.registerEdgeType(new io.casehub.neocortex.mindmap.EdgeTypeInput("holds-" + kind, List.of()), tenantId);
    } catch (Exception e) {
        // edge type may already exist
    }
}
```

Also add `SubgraphTypes.COGNITIVE` to the subgraph creation loop if not already present.

- [ ] **Step 4: Rewrite generate() to use multi-pass extraction**

Replace the extraction loop in `generate()`:

```java
// Replace lines 82-87 (the single-pass extraction) with:
var structure = extractor.parseStructure(annotated, tenantId);
if (structure != null) {
    var result = extractor.apply(structure, tenantId);
    entities += result.entities().size();
    edges += result.relationships().size();

    List<String> entityNames = structure.entities().stream()
            .map(io.casehub.neocortex.mindmap.intelligence.ParsedEntity::name)
            .toList();
    var enrichment = extractor.parseEnrichment(passage.text(), entityNames, tenantId);
    if (enrichment != null) {
        applyEnrichment(enrichment, tenantId);
    }
}
```

After the passage loop, before `derivePersonality`, add synthesis:

```java
// Cross-passage synthesis
var allEntitiesByType = collectEntitiesByType(tenantId);
var synthesis = extractor.parseSynthesis(allEntitiesByType, config.subjectName(), tenantId);
if (synthesis != null) {
    var synthResult = extractor.apply(synthesis, tenantId);
    edges += synthResult.relationships().size();
}
```

- [ ] **Step 5: Implement applyEnrichment() and collectEntitiesByType()**

```java
private void applyEnrichment(io.casehub.neocortex.mindmap.intelligence.EnrichmentResult enrichment,
                              String tenantId) {
    for (var e : enrichment.enrichments()) {
        var node = mindMap.resolveNode(e.entityName(), null, tenantId);
        if (node == null) continue;
        Map<String, String> props = new java.util.HashMap<>(e.properties());
        mindMap.updateNode(node.id(),
                new io.casehub.neocortex.mindmap.NodeUpdate(
                        null, null, null, null, null, null, null, null,
                        e.pleasure(), e.arousal(), e.dominance(), props, null),
                tenantId);
    }

    for (var ce : enrichment.cognitiveEntities()) {
        String sgType = io.casehub.neocortex.mindmap.SubgraphTypes.COGNITIVE;
        String sgId = ensureSubgraph(sgType, tenantId);
        Map<String, String> props = new java.util.HashMap<>(ce.properties() != null ? ce.properties() : Map.of());
        String kind = ce.type() != null ? ce.type().toLowerCase() : "general";
        props.put("cognitiveKind", kind);

        var nodeInput = new io.casehub.neocortex.mindmap.NodeInput(
                ce.name(), sgId,
                io.casehub.neocortex.mindmap.MindMapConfidenceDefaults.forOrigin(ce.origin(), java.time.Instant.now()),
                "llm-extraction", null, null, null, null, null, null, null, props, null, null);
        List<String> ids = mindMap.addNodes(List.of(nodeInput), tenantId);

        String holder = ExtractionJsonParser.extractString(/* from ce */ ce.properties() != null ? ce.properties().getOrDefault("holder", "") : "", "");
        // The holder name comes from the ParsedEntity — need to look it up
        // Actually, cognitiveEntities are ParsedEntity records. The holder is in a property.
        // We'll handle this via a lookup:
        String holderName = ce.properties() != null ? ce.properties().get("holder") : null;
        if (holderName != null && !ids.isEmpty()) {
            var holderNode = mindMap.resolveNode(holderName, null, tenantId);
            if (holderNode != null) {
                String edgeType = "holds-" + kind;
                mindMap.addEdges(List.of(new io.casehub.neocortex.mindmap.EdgeInput(
                        holderNode.id(), ids.get(0), edgeType,
                        io.casehub.neocortex.mindmap.MindMapConfidenceDefaults.forOrigin(ce.origin(), java.time.Instant.now()),
                        "llm-extraction", null, null, null, null, null, Map.of(), null)),
                        tenantId);
            }
        }
    }
}

private String ensureSubgraph(String type, String tenantId) {
    try {
        return mindMap.createSubgraph(new SubgraphInput(type, type, null), tenantId);
    } catch (Exception e) {
        return mindMap.listSubgraphs(tenantId).stream()
                .filter(sg -> sg.type().equals(type))
                .findFirst()
                .map(sg -> sg.id())
                .orElseThrow();
    }
}

private Map<String, List<String>> collectEntitiesByType(String tenantId) {
    Map<String, List<String>> result = new java.util.LinkedHashMap<>();
    for (var sg : mindMap.listSubgraphs(tenantId)) {
        var nodes = mindMap.search(io.casehub.neocortex.mindmap.MindMapQuery.of(tenantId, 1000)
                .withSubgraph(sg.id()));
        if (!nodes.isEmpty()) {
            result.put(sg.type(), nodes.stream()
                    .map(io.casehub.neocortex.mindmap.MindMapNode::name)
                    .toList());
        }
    }
    return result;
}
```

Note: the `applyEnrichment` implementation above needs refinement during implementation. The holder name for cognitive entities needs to come from the enrichment JSON's `holder` field, not from properties. The `ParsedEntity` record for cognitive entities should carry the holder as a property. The implementer should trace through `EnrichmentJsonParser.parseCognitiveEntity()` to verify the holder field is accessible via `ce.properties().get("holder")` — if not, add `holder` to the `ParsedEntity` properties map during parsing, or add a dedicated field.

- [ ] **Step 6: Remove parse(AnnotatedPassage, String) overload**

Remove the `parse(AnnotatedPassage annotated, String tenantId)` method from `MindMapExtractor` (lines 206-212). `GenerationPipeline` now uses `parseStructure` and `parseEnrichment` instead. The old `parse(String, String, List<String>)` and `extract()` methods remain for the conversation pathway.

Use `ide_find_references` to verify no other callers exist for `parse(AnnotatedPassage, String)`.

- [ ] **Step 7: Update PROMPT_VERSION**

Change `PROMPT_VERSION` from `"v1-monolithic"` to `"v2-multipass"` in `MindMapExtractor`.

- [ ] **Step 8: Run all tests**

Run: `mvn test -pl generation-pipeline -Dtest=GenerationPipelineTest`
Run: `mvn test -pl mindmap-intelligence`
Expected: all PASS

- [ ] **Step 9: Commit**

```bash
git add generation-pipeline/src/main/java/io/casehub/neocortex/generation/GenerationPipeline.java \
       generation-pipeline/src/main/java/io/casehub/neocortex/generation/GenerationResult.java \
       generation-pipeline/src/test/java/io/casehub/neocortex/generation/GenerationPipelineTest.java \
       mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/MindMapExtractor.java
git commit -m "feat(generation): wire multi-pass extraction into GenerationPipeline Refs #1375"
```

### Task 8: Update DarwinGenerationTest — 26 passages + quality baseline output

**Files:**
- Modify: `generation-pipeline/src/test/java/io/casehub/neocortex/generation/DarwinGenerationTest.java`
- Modify: `generation-pipeline/src/test/resources/darwin-passages.json` (expand to full 26 passages)
- Create: `biographies/darwin/generation-baseline.json` (pinned after first v1 control run)

**Interfaces:**
- Consumes: `GenerationBaseline`, `QualitySnapshot`, `BaselineIO` from Task 1
- Consumes: `GenerationPipeline.generate()` (multi-pass) from Task 7

**Experimental protocol:** Per the spec, the control baseline must be established first. Task execution should:
1. Run DarwinGenerationTest with the old `v1-monolithic` prompt against 26 passages → pin as `generation-baseline.json`
2. Then switch to `v2-multipass` → compare against pinned baseline

- [ ] **Step 1: Copy full 26 passages to test resources**

Copy all 26 passages from `biographies/darwin/corpus/passages.json` into `generation-pipeline/src/test/resources/darwin-passages.json`. The current file has 10 passages. Replace with the full 26-passage corpus. Use `PassageLoader.load()` format (the test already uses this loader).

- [ ] **Step 2: Update DarwinGenerationTest assertions**

Update `allPassagesProcessed()` to expect 26. Add quality baseline computation and file writing after generation completes:

```java
@Test
void allPassagesProcessed() {
    assertThat(result.passagesProcessed()).isEqualTo(26);
}

@Test
void memoriesCreated() {
    assertThat(result.memoriesCreated()).isEqualTo(26);
}
```

Add a new test method that computes and writes the quality snapshot:

```java
@Test
void qualityBaselineWritten() throws Exception {
    var snapshot = computeSnapshot();
    var baseline = new GenerationBaseline("darwin", MindMapExtractor.PROMPT_VERSION,
            "generation", java.time.Instant.now(), result.passagesProcessed(),
            snapshot, snapshot); // pre=post until gestation is measured separately

    Path latestPath = Path.of("biographies/darwin/generation-latest.json");
    BaselineIO.write(baseline, latestPath);

    System.out.println("=== Quality Snapshot ===");
    System.out.printf("Nodes: %d, Edges: %d%n", snapshot.nodes(), snapshot.edges());
    System.out.printf("Orphan ratio: %.3f%n", snapshot.orphanRatio());
    System.out.printf("Entity ref coverage: %.3f%n", snapshot.entityReferenceCoverage());
    System.out.printf("Contradictions: %d%n", snapshot.contradictions());
    System.out.println("========================");
}
```

Add a helper method to compute the snapshot from the in-memory stores.

- [ ] **Step 3: Run test (tagged llm-eval, requires Vertex credentials)**

Run: `mvn test -pl generation-pipeline -Dtest=DarwinGenerationTest -Dgroups=llm-eval`
Expected: PASS with quality metrics printed

- [ ] **Step 4: Commit**

```bash
git add generation-pipeline/src/test/java/io/casehub/neocortex/generation/DarwinGenerationTest.java \
       generation-pipeline/src/test/resources/darwin-passages.json
git commit -m "feat(test): update DarwinGenerationTest to 26 passages with quality baseline output Refs #1375"
```

---

## Batch 4: Comparison framework

### Task 9: Cross-subject comparison framework

**Files:**
- Create: `generation-pipeline/src/main/java/io/casehub/neocortex/generation/QualityComparison.java`
- Test: `generation-pipeline/src/test/java/io/casehub/neocortex/generation/QualityComparisonTest.java`

**Interfaces:**
- Consumes: `GenerationBaseline`, `QualitySnapshot` from Task 1
- Produces: `QualityComparison(List<GenerationBaseline> baselines, Map<String, Double> averageMetrics, Map<String, String> outlierNotes)`
- Produces: `QualityComparison.compare(List<GenerationBaseline>) → QualityComparison`

- [ ] **Step 1: Write failing test**

```java
package io.casehub.neocortex.generation;

import org.junit.jupiter.api.Test;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

class QualityComparisonTest {

    @Test
    void comparesMultipleSubjects() {
        var darwin = baseline("darwin", 100, 200, 0.3);
        var franklin = baseline("franklin", 80, 150, 0.4);

        var comparison = QualityComparison.compare(List.of(darwin, franklin));

        assertThat(comparison.baselines()).hasSize(2);
        assertThat(comparison.averageMetrics()).containsKey("preGestation.nodes");
        assertThat(comparison.averageMetrics().get("preGestation.nodes")).isEqualTo(90.0);
        assertThat(comparison.averageMetrics().get("preGestation.orphanRatio")).isEqualTo(0.35);
    }

    @Test
    void identifiesOutliers() {
        var darwin = baseline("darwin", 100, 200, 0.3);
        var franklin = baseline("franklin", 80, 150, 0.7);

        var comparison = QualityComparison.compare(List.of(darwin, franklin));

        assertThat(comparison.outlierNotes()).containsKey("franklin");
    }

    private GenerationBaseline baseline(String subject, int nodes, int edges, double orphanRatio) {
        var snapshot = new QualitySnapshot(nodes, edges, 50, orphanRatio, 0.5, 10, 20,
                Map.of(), Map.of());
        return new GenerationBaseline(subject, "v2-multipass", "generation",
                Instant.now(), 26, snapshot, snapshot);
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Expected: compilation error

- [ ] **Step 3: Implement QualityComparison**

```java
package io.casehub.neocortex.generation;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record QualityComparison(
    List<GenerationBaseline> baselines,
    Map<String, Double> averageMetrics,
    Map<String, String> outlierNotes
) {

    public static QualityComparison compare(List<GenerationBaseline> baselines) {
        Map<String, Double> averages = new LinkedHashMap<>();
        averages.put("preGestation.nodes", avg(baselines, b -> b.preGestation().nodes()));
        averages.put("preGestation.edges", avg(baselines, b -> b.preGestation().edges()));
        averages.put("preGestation.orphanRatio", avg(baselines, b -> b.preGestation().orphanRatio()));
        averages.put("preGestation.entityReferenceCoverage", avg(baselines, b -> b.preGestation().entityReferenceCoverage()));
        averages.put("postGestation.nodes", avg(baselines, b -> b.postGestation().nodes()));
        averages.put("postGestation.edges", avg(baselines, b -> b.postGestation().edges()));
        averages.put("postGestation.orphanRatio", avg(baselines, b -> b.postGestation().orphanRatio()));

        Map<String, String> outliers = new LinkedHashMap<>();
        double avgOrphan = averages.get("preGestation.orphanRatio");
        for (var b : baselines) {
            double ratio = b.preGestation().orphanRatio();
            if (Math.abs(ratio - avgOrphan) > 0.2) {
                outliers.put(b.subject(), "orphanRatio %.2f vs avg %.2f".formatted(ratio, avgOrphan));
            }
        }

        return new QualityComparison(baselines, averages, outliers);
    }

    private static double avg(List<GenerationBaseline> baselines,
                               java.util.function.ToDoubleFunction<GenerationBaseline> fn) {
        return baselines.stream().mapToDouble(fn).average().orElse(0);
    }
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `mvn test -pl generation-pipeline -Dtest=QualityComparisonTest`
Expected: PASS

- [ ] **Step 5: Commit**

```bash
git add generation-pipeline/src/main/java/io/casehub/neocortex/generation/QualityComparison.java \
       generation-pipeline/src/test/java/io/casehub/neocortex/generation/QualityComparisonTest.java
git commit -m "feat(generation): add QualityComparison framework for cross-subject analysis Refs #1375"
```

---

## References

- `docs/specs/issue-1375-generation-quality/2026-12-14-generation-quality-improvement-design.md` — design spec
- `mindmap-intelligence/src/main/java/.../MindMapExtractor.java` — current extraction prompts and methods
- `mindmap-intelligence/src/main/java/.../ExtractionJsonParser.java` — JSON parser (reused for enrichment)
- `mindmap-intelligence/src/main/java/.../ParsedExtraction.java` — parsed LLM response record
- `generation-pipeline/src/main/java/.../GenerationPipeline.java` — pipeline orchestration
- `generation-pipeline/src/main/java/.../GenerationConfig.java` — pipeline configuration record
- `generation-pipeline/src/main/java/.../GenerationResult.java` — pipeline result record
- `generation-pipeline/src/test/java/.../DarwinGenerationTest.java` — LLM-eval integration test
- `biographies/darwin/corpus/passages.json` — 26 passages, source data
- `biographies/darwin/quality-baseline.json` — engram pathway baseline (reference)
- casehubio/neocortex#1375 — focal issue
- casehubio/neocortex#1370 — Epic: end-to-end cognitive pipeline cycle
- casehubio/neocortex#1387 — GoalPrioritizationPhase idempotent writes (gestation oscillation root cause)
