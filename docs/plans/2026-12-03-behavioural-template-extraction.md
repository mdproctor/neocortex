# Behavioural Template Extraction Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use
> subagent-driven-development (recommended) or executing-plans to
> implement this plan task-by-task. Each task follows TDD
> (test-driven-development) and uses ide-tooling for structural
> editing. Steps use checkbox (`- [ ]`) syntax for tracking.

**Focal issue:** #499 — Behavioural template extraction
**Issue group:** #499

**Goal:** Extract reusable personality templates from processed biographies — capturing instincts (schemas + disposition) without autobiographical memories — and integrate schema revision into the cognitive runtime.

**Architecture:** Python Phase 3 script aggregates enriched corpus data into generalised schemas via LLM, derives disposition axes, and exports a BiographyProfile YAML. Java-side: new CognitiveSchemaHandler imports schemas into a COGNITIVE_SCHEMA MindMap subgraph with Schemalike trait. BeliefRevisionPhase is extended to revise schemas from new experience, emitting disposition signals via DispositionSignalWriter for the existing evolution pipeline.

**Tech Stack:** Java 21 (JVM 26), Quarkus 3.32.2, MindMap SPI, BiographyHandler SPI, CDI, Python 3

## Global Constraints

- Java 21 source, run on Java 26 JVM
- All new Java types in existing modules — no new Maven modules
- All trait interfaces follow the existing pattern in `mindmap-intelligence` (see `Belieflike.java`)
- All BiographyHandler implementations follow the existing pattern (see `EntityEnrichmentHandler.java`)
- All new SubgraphTypes constants follow the existing naming convention (lowercase hyphenated)
- Tests use InMemoryMindMapStore and InMemoryMemoryStore
- Schema-originated disposition signals MUST NOT pass through the authored-profile filter (D7 asymmetry)

---

## Batch 1: Foundation — COGNITIVE_SCHEMA subgraph and Schemalike trait

After this batch: the COGNITIVE_SCHEMA subgraph type exists, nodes can be created with the Schemalike trait, and trait rules assign the trait automatically.

### Task 1: Add COGNITIVE_SCHEMA constant and Schemalike trait interface

**Files:**
- Modify: `mindmap-api/src/main/java/io/casehub/neocortex/mindmap/SubgraphTypes.java:17`
- Create: `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/Schemalike.java`
- Create: `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/SchemalikeTrait Rule.java`
- Create: `mindmap-intelligence/src/test/java/io/casehub/neocortex/mindmap/intelligence/SchemalikeTrait RuleTest.java`

**Interfaces:**
- Consumes: `SubgraphTypes` constants pattern, `TraitRule` SPI, `Belieflike` trait interface pattern
- Produces: `SubgraphTypes.COGNITIVE_SCHEMA = "cognitive-schema"`, `Schemalike` interface (`schemaType()`, `sourceTemplate()`, `relatedSchemaIds()`), `SchemalikeTrait Rule` CDI bean

- [ ] **Step 1: Write failing test for SchemalikeTrait Rule**

```java
package io.casehub.neocortex.mindmap.intelligence;

import io.casehub.neocortex.mindmap.MindMapEdge;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SchemalikeTrait RuleTest {

    private final SchemalikeTrait Rule rule = new SchemalikeTrait Rule();

    @Test
    void matchesNodeInCognitiveSchemaSubgraph() {
        var node = stubNode(SubgraphTypes.COGNITIVE_SCHEMA, "formative");
        assertTrue(rule.matches(node, List.of()));
    }

    @Test
    void doesNotMatchNodeInOtherSubgraph() {
        var node = stubNode(SubgraphTypes.COGNITIVE, "formative");
        assertFalse(rule.matches(node, List.of()));
    }

    @Test
    void doesNotMatchNodeWithoutSchemaType() {
        var node = stubNode(SubgraphTypes.COGNITIVE_SCHEMA, null);
        assertFalse(rule.matches(node, List.of()));
    }

    @Test
    void traitNameIsSchemalike() {
        assertEquals("Schemalike", rule.traitName());
    }

    // stubNode creates a MindMapNode with given subgraphType and schema-type property
    private MindMapNode stubNode(String subgraphType, String schemaType) {
        // Use InMemoryMindMapStore to create a real node in a subgraph of the right type
        var store = new io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore();
        var sgInput = new io.casehub.neocortex.mindmap.SubgraphInput("test-sg", subgraphType);
        store.createSubgraph(sgInput, "tenant");
        var props = new java.util.HashMap<String, String>();
        if (schemaType != null) props.put("schema-type", schemaType);
        var nodeInput = io.casehub.neocortex.mindmap.NodeInput.builder()
                .name("test-schema")
                .properties(props)
                .build();
        return store.addNode("test-sg", nodeInput, "tenant");
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl mindmap-intelligence -Dtest=SchemalikeTrait RuleTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL — class not found

- [ ] **Step 3: Add COGNITIVE_SCHEMA constant to SubgraphTypes**

Use `ide_insert_member` to add after the PERSONALITY_STATE constant in `SubgraphTypes.java`:

```java
public static final String COGNITIVE_SCHEMA = "cognitive-schema";
```

- [ ] **Step 4: Create Schemalike trait interface**

Create `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/Schemalike.java`:

```java
package io.casehub.neocortex.mindmap.intelligence;

import java.util.List;
import java.util.Optional;

public interface Schemalike {
    Optional<String> schemaType();
    Optional<String> sourceTemplate();
    List<String> relatedSchemaIds();
}
```

- [ ] **Step 5: Create SchemalikeTrait Rule**

Create `mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/SchemalikeTrait Rule.java`:

```java
package io.casehub.neocortex.mindmap.intelligence;

import io.casehub.neocortex.mindmap.MindMapEdge;
import io.casehub.neocortex.mindmap.MindMapNode;
import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.TraitRule;
import jakarta.enterprise.context.ApplicationScoped;

import java.util.List;

@ApplicationScoped
public class SchemalikeTrait Rule implements TraitRule {

    @Override
    public String traitName() { return "Schemalike"; }

    @Override
    public boolean matches(MindMapNode node, List<MindMapEdge> edges) {
        return SubgraphTypes.COGNITIVE_SCHEMA.equals(node.subgraphType())
               && node.property("schema-type").isPresent();
    }
}
```

- [ ] **Step 6: Run tests to verify they pass**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl mindmap-intelligence -Dtest=SchemalikeTrait RuleTest`
Expected: PASS — all 4 tests green

- [ ] **Step 7: Commit**

```bash
git add mindmap-api/src/main/java/io/casehub/neocortex/mindmap/SubgraphTypes.java \
        mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/Schemalike.java \
        mindmap-intelligence/src/main/java/io/casehub/neocortex/mindmap/intelligence/SchemalikeTrait Rule.java \
        mindmap-intelligence/src/test/java/io/casehub/neocortex/mindmap/intelligence/SchemalikeTrait RuleTest.java
git commit -m "feat(mindmap): add COGNITIVE_SCHEMA subgraph type and Schemalike trait

Add SubgraphTypes.COGNITIVE_SCHEMA constant for schema subgraphs.
Add Schemalike trait interface (schemaType, sourceTemplate, relatedSchemaIds).
Add SchemalikeTrait Rule that assigns trait to nodes in cognitive-schema
subgraphs with a schema-type property.

Refs #499"
```

---

## Batch 2: Import — CognitiveSchemaHandler and BiographyProfile extension

After this batch: template YAML with `cognitive-schema` entries can be imported via BiographyImportRunner, creating Schemalike nodes in the COGNITIVE_SCHEMA subgraph with inter-schema edges.

### Task 2: Add CognitiveSchemaEntry to BiographyProfile and CognitiveSchemaHandler

**Files:**
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/biography/CognitiveSchemaEntry.java`
- Modify: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/biography/BiographyProfile.java:5-40`
- Modify: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/biography/BiographyTemplateTypes.java:5-45`
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/biography/CognitiveSchemaHandler.java`
- Create: `memory-seeding/src/test/java/io/casehub/neocortex/memory/seeding/biography/CognitiveSchemaHandlerTest.java`

**Interfaces:**
- Consumes: `SubgraphTypes.COGNITIVE_SCHEMA`, `Schemalike` trait, `MindMapStore` SPI, `BiographyHandler` SPI
- Produces: `CognitiveSchemaEntry` record, `CognitiveSchemaHandler` CDI bean, `BiographyTemplateTypes.COGNITIVE_SCHEMA` constant

- [ ] **Step 1: Write failing test for CognitiveSchemaHandler**

```java
package io.casehub.neocortex.memory.seeding.biography;

import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class CognitiveSchemaHandlerTest {

    private final InMemoryMindMapStore mindMapStore = new InMemoryMindMapStore();

    @Test
    void importsSchemaNodesIntoCognitiveSchemaSubgraph() {
        var handler = new CognitiveSchemaHandler(mindMapStore);
        var schema1 = new CognitiveSchemaEntry(
                "s1", "formative",
                "Physical limitation can be transcended through creative expression",
                0.85, "INFERRED", List.of("s2"), Map.of());
        var schema2 = new CognitiveSchemaEntry(
                "s2", "distortion-tendency",
                "Under stress I see situations as total triumph or total failure",
                0.70, "INFERRED", List.of(), Map.of("distortionType", "all-or-nothing", "frequency", "0.73"));
        var profile = profileWith(List.of(schema1, schema2));

        handler.handle(profile, "agent-1", "tenant-1");

        var subgraphs = mindMapStore.listSubgraphs("tenant-1");
        var schemaSg = subgraphs.stream()
                .filter(sg -> SubgraphTypes.COGNITIVE_SCHEMA.equals(sg.type()))
                .findFirst();
        assertTrue(schemaSg.isPresent(), "COGNITIVE_SCHEMA subgraph should be created");

        var nodes = mindMapStore.nodesIn(schemaSg.get().id(), "tenant-1");
        assertEquals(2, nodes.size());

        var formativeNode = nodes.stream()
                .filter(n -> n.property("schema-type").orElse("").equals("formative"))
                .findFirst().orElseThrow();
        assertTrue(formativeNode.traits().contains("Schemalike"));
        assertEquals("Physical limitation can be transcended through creative expression",
                     formativeNode.name());
    }

    @Test
    void createsInterSchemaEdges() {
        var handler = new CognitiveSchemaHandler(mindMapStore);
        var schema1 = new CognitiveSchemaEntry(
                "s1", "formative", "Schema one", 0.85, "INFERRED", List.of("s2"), Map.of());
        var schema2 = new CognitiveSchemaEntry(
                "s2", "distortion-tendency", "Schema two", 0.70, "INFERRED", List.of(), Map.of());
        var profile = profileWith(List.of(schema1, schema2));

        handler.handle(profile, "agent-1", "tenant-1");

        var subgraphs = mindMapStore.listSubgraphs("tenant-1");
        var sgId = subgraphs.stream()
                .filter(sg -> SubgraphTypes.COGNITIVE_SCHEMA.equals(sg.type()))
                .findFirst().orElseThrow().id();
        var nodes = mindMapStore.nodesIn(sgId, "tenant-1");
        var node1 = nodes.stream().filter(n -> "Schema one".equals(n.name())).findFirst().orElseThrow();

        var edges = mindMapStore.edgesOf(node1.id(), "tenant-1");
        assertFalse(edges.isEmpty(), "Inter-schema edge should exist");
        assertEquals("related-schema", edges.get(0).edgeType());
    }

    @Test
    void handlesIdempotentReimport() {
        var handler = new CognitiveSchemaHandler(mindMapStore);
        var schema = new CognitiveSchemaEntry(
                "s1", "formative", "Schema one", 0.85, "INFERRED", List.of(), Map.of());
        var profile = profileWith(List.of(schema));

        handler.handle(profile, "agent-1", "tenant-1");
        handler.handle(profile, "agent-1", "tenant-1");

        var subgraphs = mindMapStore.listSubgraphs("tenant-1");
        var sgId = subgraphs.stream()
                .filter(sg -> SubgraphTypes.COGNITIVE_SCHEMA.equals(sg.type()))
                .findFirst().orElseThrow().id();
        var nodes = mindMapStore.nodesIn(sgId, "tenant-1");
        assertEquals(1, nodes.size(), "Reimport should not duplicate nodes");
    }

    private BiographyProfile profileWith(List<CognitiveSchemaEntry> schemas) {
        return new BiographyProfile("agent-1", "tenant-1",
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), schemas);
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl memory-seeding -Dtest=CognitiveSchemaHandlerTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: FAIL — CognitiveSchemaEntry not found

- [ ] **Step 3: Create CognitiveSchemaEntry record**

Create `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/biography/CognitiveSchemaEntry.java`:

```java
package io.casehub.neocortex.memory.seeding.biography;

import java.util.List;
import java.util.Map;

public record CognitiveSchemaEntry(
    String id,
    String schemaType,
    String text,
    double confidence,
    String origin,
    List<String> relatedSchemas,
    Map<String, String> properties
) {
    public CognitiveSchemaEntry {
        relatedSchemas = relatedSchemas != null ? List.copyOf(relatedSchemas) : List.of();
        properties = properties != null ? Map.copyOf(properties) : Map.of();
    }
}
```

- [ ] **Step 4: Extend BiographyProfile with cognitiveSchemas field**

Use `ide_edit_member` to add `List<CognitiveSchemaEntry> cognitiveSchemas` as the 17th parameter to the BiographyProfile record, with null-safe copy in the compact constructor.

- [ ] **Step 5: Add COGNITIVE_SCHEMA constant to BiographyTemplateTypes**

Use `ide_insert_member` to add `public static final String COGNITIVE_SCHEMA = "cognitive-schema";` and add `Map.entry(COGNITIVE_SCHEMA, 7)` to the LAYER_MAP.

- [ ] **Step 6: Create CognitiveSchemaHandler**

Create `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/biography/CognitiveSchemaHandler.java`:

```java
package io.casehub.neocortex.memory.seeding.biography;

import io.casehub.neocortex.cognitive.Confidence;
import io.casehub.neocortex.cognitive.ConfidenceOrigin;
import io.casehub.neocortex.mindmap.*;
import io.casehub.platform.api.identity.PrincipalId;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.*;
import java.util.logging.Logger;

@ApplicationScoped
public class CognitiveSchemaHandler implements BiographyHandler {

    private static final Logger LOG = Logger.getLogger(CognitiveSchemaHandler.class.getName());
    private static final String PROVENANCE = "template-import";
    private static final String EDGE_TYPE = "related-schema";

    private final MindMapStore mindMapStore;

    @Inject
    public CognitiveSchemaHandler(MindMapStore mindMapStore) {
        this.mindMapStore = mindMapStore;
    }

    @Override
    public Set<String> handledTypes() {
        return Set.of(BiographyTemplateTypes.COGNITIVE_SCHEMA);
    }

    @Override
    public void handle(BiographyProfile profile, String agentId, String tenantId) {
        var schemas = profile.cognitiveSchemas();
        if (schemas.isEmpty()) return;

        var subgraphId = ensureSubgraph(agentId, tenantId);
        var idMap = new HashMap<String, String>();

        for (var schema : schemas) {
            var existing = findExistingSchema(subgraphId, schema.text(), tenantId);
            if (existing != null) {
                idMap.put(schema.id(), existing.id());
                continue;
            }

            var props = new HashMap<>(schema.properties());
            props.put("schema-type", schema.schemaType());
            if (schema.id() != null) props.put("template-id", schema.id());

            var origin = parseOrigin(schema.origin());
            var confidence = new Confidence(origin, schema.confidence(), null);

            var nodeInput = NodeInput.builder()
                    .name(schema.text())
                    .properties(props)
                    .confidence(confidence)
                    .provenance(PROVENANCE)
                    .principalId(PrincipalId.of(agentId))
                    .build();
            var node = mindMapStore.addNode(subgraphId, nodeInput, tenantId);
            idMap.put(schema.id(), node.id());
        }

        for (var schema : schemas) {
            var sourceId = idMap.get(schema.id());
            if (sourceId == null) continue;
            for (var relatedId : schema.relatedSchemas()) {
                var targetId = idMap.get(relatedId);
                if (targetId == null) continue;
                var edgeInput = EdgeInput.builder()
                        .sourceNodeId(sourceId)
                        .targetNodeId(targetId)
                        .edgeType(EDGE_TYPE)
                        .build();
                mindMapStore.addEdge(edgeInput, tenantId);
            }
        }
    }

    private String ensureSubgraph(String agentId, String tenantId) {
        var subgraphs = mindMapStore.listSubgraphs(tenantId);
        for (var sg : subgraphs) {
            if (SubgraphTypes.COGNITIVE_SCHEMA.equals(sg.type())) return sg.id();
        }
        var input = new SubgraphInput(agentId + "-schemas", SubgraphTypes.COGNITIVE_SCHEMA);
        return mindMapStore.createSubgraph(input, tenantId).id();
    }

    private MindMapNode findExistingSchema(String subgraphId, String text, String tenantId) {
        var nodes = mindMapStore.nodesIn(subgraphId, tenantId);
        return nodes.stream().filter(n -> text.equals(n.name())).findFirst().orElse(null);
    }

    private static ConfidenceOrigin parseOrigin(String origin) {
        if (origin == null) return ConfidenceOrigin.INFERRED;
        return switch (origin.toUpperCase()) {
            case "STATED" -> ConfidenceOrigin.STATED;
            case "SPECULATED" -> ConfidenceOrigin.SPECULATED;
            default -> ConfidenceOrigin.INFERRED;
        };
    }
}
```

- [ ] **Step 7: Run tests to verify they pass**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl memory-seeding -Dtest=CognitiveSchemaHandlerTest`
Expected: PASS — all 3 tests green

- [ ] **Step 8: Run full module tests to check for regressions**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl memory-seeding`
Expected: All existing tests pass (BiographyProfile record change is backward-compatible via null default)

- [ ] **Step 9: Commit**

```bash
git add memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/biography/CognitiveSchemaEntry.java \
        memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/biography/CognitiveSchemaHandler.java \
        memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/biography/BiographyProfile.java \
        memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/biography/BiographyTemplateTypes.java \
        memory-seeding/src/test/java/io/casehub/neocortex/memory/seeding/biography/CognitiveSchemaHandlerTest.java
git commit -m "feat(seeding): add CognitiveSchemaHandler for template import

Add CognitiveSchemaEntry record to BiographyProfile.
Register cognitive-schema as BiographyTemplateType (layer 7).
CognitiveSchemaHandler creates Schemalike nodes in COGNITIVE_SCHEMA
subgraph with inter-schema edges and idempotent reimport.

Refs #499"
```

---

## Batch 3: Revision — BeliefRevisionPhase extension and disposition signal emission

After this batch: BeliefRevisionPhase scans COGNITIVE_SCHEMA subgraphs for Schemalike nodes, applies pattern-based contradiction logic, and emits disposition signals via DispositionSignalWriter on schema supersession.

### Task 3: Extend BeliefRevisionPhase for schema revision

**Files:**
- Modify: `cognition/src/main/java/io/casehub/neocortex/cognition/belief/BeliefRevisionPhase.java:84-125`
- Modify: `cognition/src/main/java/io/casehub/neocortex/cognition/belief/BeliefRevisionConfig.java`
- Modify: `cognition/src/test/java/io/casehub/neocortex/cognition/belief/BeliefRevisionPhaseTest.java`

**Interfaces:**
- Consumes: `SubgraphTypes.COGNITIVE_SCHEMA`, `Schemalike` trait name `"Schemalike"`, `DispositionSignalWriter.enqueue(tenantId, agentId, terms)`, `MindMapStore` SPI
- Produces: Extended `BeliefRevisionPhase.run()` that scans both `"cognitive"` and `"cognitive-schema"` subgraphs; schema supersession emits disposition signals

- [ ] **Step 1: Write failing test for schema-aware belief revision**

Add to `BeliefRevisionPhaseTest.java`:

```java
@Test
void schemasRequirePatternBasedContradiction() {
    // Setup: create a Schemalike node in COGNITIVE_SCHEMA subgraph
    var sgInput = new SubgraphInput("test-schema-sg", SubgraphTypes.COGNITIVE_SCHEMA);
    mindMapStore.createSubgraph(sgInput, TENANT);
    var schemaProps = Map.of("schema-type", "appraisal-bias", "agent-id", AGENT);
    var nodeInput = NodeInput.builder()
            .name("I weight abandonment threats heavily")
            .properties(schemaProps)
            .confidence(new Confidence(ConfidenceOrigin.INFERRED, 0.8, null))
            .provenance("template-import")
            .principalId(PrincipalId.of(AGENT))
            .build();
    mindMapStore.addNode("test-schema-sg", nodeInput, TENANT);

    // Add only 1 contradicting evidence (below min threshold of 3)
    addEvidenceNode("Evidence shows trusted people stay", AGENT);

    phase.run(TENANT, List.of());

    // Schema should NOT be superseded with only 1 contradiction
    var nodes = mindMapStore.nodesIn("test-schema-sg", TENANT);
    var schema = nodes.stream().filter(n -> n.name().contains("abandonment")).findFirst();
    assertTrue(schema.isPresent(), "Schema should still exist — 1 contradiction is below threshold");
    assertFalse(mindMapStore.getSupersessionStatus(schema.get().id(), TENANT).superseded());
}

@Test
void schemasSupersededWhenPatternThresholdMet() {
    // Setup: create a Schemalike node
    var sgInput = new SubgraphInput("test-schema-sg", SubgraphTypes.COGNITIVE_SCHEMA);
    mindMapStore.createSubgraph(sgInput, TENANT);
    var schemaProps = Map.of("schema-type", "appraisal-bias", "agent-id", AGENT);
    var nodeInput = NodeInput.builder()
            .name("I weight abandonment threats heavily")
            .properties(schemaProps)
            .confidence(new Confidence(ConfidenceOrigin.INFERRED, 0.8, null))
            .provenance("template-import")
            .principalId(PrincipalId.of(AGENT))
            .build();
    mindMapStore.addNode("test-schema-sg", nodeInput, TENANT);

    // Add 3+ contradicting evidence (meets threshold)
    addEvidenceNode("Evidence 1: trusted person stayed", AGENT);
    addEvidenceNode("Evidence 2: another trusted person remained loyal", AGENT);
    addEvidenceNode("Evidence 3: trust was rewarded", AGENT);

    phase.run(TENANT, List.of());

    // Schema should be superseded with a revised version
    var nodes = mindMapStore.nodesIn("test-schema-sg", TENANT);
    var superseded = nodes.stream()
            .filter(n -> n.name().contains("abandonment"))
            .filter(n -> mindMapStore.getSupersessionStatus(n.id(), TENANT).superseded())
            .count();
    assertTrue(superseded > 0 || nodes.size() > 1,
               "Schema should be superseded or a revised version should exist");
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl cognition -Dtest=BeliefRevisionPhaseTest#schemasRequirePatternBasedContradiction+schemasSupersededWhenPatternThresholdMet`
Expected: FAIL — BeliefRevisionPhase doesn't scan cognitive-schema subgraphs

- [ ] **Step 3: Add schemaMinContradictions to BeliefRevisionConfig**

Use `ide_edit_member` to add `int schemaMinContradictions` parameter (default 3) to BeliefRevisionConfig record.

- [ ] **Step 4: Extend BeliefRevisionPhase.run() to scan COGNITIVE_SCHEMA subgraphs**

Modify the subgraph filter in `run()` method (line ~90) to also include `"cognitive-schema"`:

```java
var cognitiveSubgraphs = subgraphs.stream()
        .filter(sg -> "cognitive".equals(sg.type())
                      || SubgraphTypes.COGNITIVE_SCHEMA.equals(sg.type()))
        .toList();
```

Add Schemalike trait detection alongside Belieflike (line ~110):

```java
private static final String SCHEMA_TRAIT = "Schemalike";
```

In the node scanning loop, collect Schemalike nodes into a separate list per agent.

- [ ] **Step 5: Add schema-specific contradiction logic**

Add a `processAgentSchemas()` method that:
1. Groups contradictions per schema
2. Only supersedes when count >= `config.schemaMinContradictions()`
3. Creates revised schema node with updated text from LLM
4. Supersedes old schema
5. Calls `signalWriter.enqueue(tenantId, agentId, extractDispositionTerms(schema))` on supersession

The `extractDispositionTerms()` method reads schema properties (driveAxis, distortionType, secBias keys) and maps them to canonical disposition vocabulary terms.

- [ ] **Step 6: Wire DispositionSignalWriter injection**

Add `Instance<DispositionSignalWriter>` to the constructor. Graceful degradation — if not resolvable, skip signal emission (log once).

- [ ] **Step 7: Run tests to verify they pass**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl cognition -Dtest=BeliefRevisionPhaseTest`
Expected: PASS — all tests including new schema tests

- [ ] **Step 8: Write test for disposition signal emission**

Add to `BeliefRevisionPhaseTest.java`:

```java
@Test
void schemaSupersessionEmitsDispositionSignals() {
    // Setup with a mock DispositionSignalWriter
    // ... (create schema, add 3+ contradictions, run phase)
    // Verify signalWriter.enqueue() was called with expected terms
}
```

- [ ] **Step 9: Run all tests**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl cognition`
Expected: All existing + new tests pass

- [ ] **Step 10: Commit**

```bash
git add cognition/src/main/java/io/casehub/neocortex/cognition/belief/BeliefRevisionPhase.java \
        cognition/src/main/java/io/casehub/neocortex/cognition/belief/BeliefRevisionConfig.java \
        cognition/src/test/java/io/casehub/neocortex/cognition/belief/BeliefRevisionPhaseTest.java
git commit -m "feat(cognition): extend BeliefRevisionPhase for schema revision

Scan COGNITIVE_SCHEMA subgraphs for Schemalike nodes alongside beliefs.
Apply pattern-based contradiction (min 3 contradictions, configurable).
Emit disposition signals via DispositionSignalWriter on schema
supersession — signals bypass authored-profile filter (D7 asymmetry).

Refs #499"
```

---

## Batch 4: Extraction — Python Phase 3 script

After this batch: `extract_template.py` aggregates enriched corpus data, derives schemas via LLM, derives disposition, and exports BiographyProfile-format YAML.

### Task 4: Write extract_template.py Phase 3 script

**Files:**
- Create: `../../../casehub-mosaic/examples/cognitive-workbench/scripts/extract_template.py`
- Create: `../../../casehub-mosaic/examples/cognitive-workbench/scripts/test_extract_template.py`

**Interfaces:**
- Consumes: `corpus.json` (output of `assemble_corpus.py`), LLM API
- Produces: Template YAML file in BiographyProfile format with `cognitive-schema`, `disposition-profile`, and `entity-enrichment` entries

Note: This task targets the casehub-mosaic repo. The implementer should check whether that repo is available in the slot. If not, create the script in `scripts/` within neocortex as a standalone utility and move it during integration.

- [ ] **Step 1: Write failing test for aggregation step**

```python
# test_extract_template.py
import json
import pytest
from extract_template import aggregate_patterns

def test_aggregate_occ_emotions():
    corpus = {
        "memories": [
            {"enrichment": {"occ_emotions": [{"type": "distress", "intensity": 0.8}]}},
            {"enrichment": {"occ_emotions": [{"type": "distress", "intensity": 0.6}, {"type": "hope", "intensity": 0.5}]}},
        ]
    }
    result = aggregate_patterns(corpus)
    assert "distress" in result["dominant_emotions"]
    assert result["dominant_emotions"]["distress"]["frequency"] == 2
    assert abs(result["dominant_emotions"]["distress"]["avg_intensity"] - 0.7) < 0.01

def test_aggregate_sec_bias():
    corpus = {
        "memories": [
            {"enrichment": {"sec_dimensions": {"relevance": 0.9, "controllability": 0.3}}},
            {"enrichment": {"sec_dimensions": {"relevance": 0.7, "controllability": 0.5}}},
        ]
    }
    result = aggregate_patterns(corpus)
    assert abs(result["sec_bias"]["relevance"] - 0.8) < 0.01
    assert abs(result["sec_bias"]["controllability"] - 0.4) < 0.01

def test_aggregate_distortions():
    corpus = {
        "memories": [
            {"enrichment": {"cognitive_distortions": [{"type": "all-or-nothing", "context": "relationship"}]}},
            {"enrichment": {"cognitive_distortions": [{"type": "all-or-nothing", "context": "work"}]}},
            {"enrichment": {"cognitive_distortions": [{"type": "catastrophizing", "context": "health"}]}},
        ]
    }
    result = aggregate_patterns(corpus)
    assert result["dominant_distortions"]["all-or-nothing"]["frequency"] == 2
    assert result["dominant_distortions"]["catastrophizing"]["frequency"] == 1
```

- [ ] **Step 2: Run test to verify it fails**

Run: `python3 -m pytest test_extract_template.py -v`
Expected: FAIL — module not found

- [ ] **Step 3: Implement aggregate_patterns()**

```python
def aggregate_patterns(corpus):
    emotions = {}
    sec_sums = {}
    sec_counts = {}
    distortions = {}
    drive_sums = {}
    drive_counts = {}
    action_tendencies = {}
    caps_patterns = []

    for memory in corpus.get("memories", []):
        enrichment = memory.get("enrichment", {})

        for emotion in enrichment.get("occ_emotions", []):
            etype = emotion["type"]
            if etype not in emotions:
                emotions[etype] = {"total_intensity": 0, "count": 0}
            emotions[etype]["total_intensity"] += emotion.get("intensity", 0)
            emotions[etype]["count"] += 1

        for dim, val in enrichment.get("sec_dimensions", {}).items():
            sec_sums[dim] = sec_sums.get(dim, 0) + val
            sec_counts[dim] = sec_counts.get(dim, 0) + 1

        for dist in enrichment.get("cognitive_distortions", []):
            dtype = dist["type"]
            if dtype not in distortions:
                distortions[dtype] = {"frequency": 0, "contexts": []}
            distortions[dtype]["frequency"] += 1
            if dist.get("context"):
                distortions[dtype]["contexts"].append(dist["context"])

        for axis, impact in enrichment.get("drive_impacts", {}).items():
            drive_sums[axis] = drive_sums.get(axis, 0) + impact
            drive_counts[axis] = drive_counts.get(axis, 0) + 1

        for tendency in enrichment.get("action_tendencies", []):
            ttype = tendency["type"]
            if ttype not in action_tendencies:
                action_tendencies[ttype] = {"total_readiness": 0, "count": 0}
            action_tendencies[ttype]["total_readiness"] += tendency.get("readiness", 0)
            action_tendencies[ttype]["count"] += 1

    for entry in corpus.get("entity_enrichment", {}).get("caps_patterns", []):
        caps_patterns.append(entry)

    return {
        "dominant_emotions": {k: {"frequency": v["count"], "avg_intensity": v["total_intensity"] / v["count"]}
                             for k, v in emotions.items()},
        "sec_bias": {k: sec_sums[k] / sec_counts[k] for k in sec_sums},
        "dominant_distortions": distortions,
        "drive_profile": {k: drive_sums[k] / drive_counts[k] for k in drive_sums},
        "action_tendencies": {k: {"frequency": v["count"], "avg_readiness": v["total_readiness"] / v["count"]}
                             for k, v in action_tendencies.items()},
        "caps_patterns": caps_patterns,
    }
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `python3 -m pytest test_extract_template.py -v`
Expected: PASS

- [ ] **Step 5: Implement derive_schemas() with LLM + NER validation**

The LLM prompt takes aggregated patterns and generates 15-25 generalised schemas. NER validation scrubs output for proper nouns. Rejected schemas are re-derived with varied prompt emphasis.

- [ ] **Step 6: Implement derive_disposition()**

The LLM maps schemas to 5 disposition axes with canonical vocabulary terms + PID-5 facet estimates.

- [ ] **Step 7: Implement export_template()**

Assembles the BiographyProfile-format YAML with `cognitive-schema`, `disposition-profile`, and `entity-enrichment` entry sections. Writes to output file.

- [ ] **Step 8: Implement CLI entrypoint**

```python
if __name__ == "__main__":
    import argparse
    parser = argparse.ArgumentParser(description="Phase 3: Extract personality template")
    parser.add_argument("--corpus", required=True, help="Path to corpus.json")
    parser.add_argument("--output", required=True, help="Output template YAML path")
    parser.add_argument("--template-name", required=True, help="Template name")
    args = parser.parse_args()
    # load corpus, aggregate, derive, export
```

- [ ] **Step 9: Run all tests**

Run: `python3 -m pytest test_extract_template.py -v`
Expected: PASS

- [ ] **Step 10: Commit**

```bash
git add scripts/extract_template.py scripts/test_extract_template.py
git commit -m "feat(extraction): add Phase 3 template extraction script

aggregate_patterns() computes dominant emotions, SEC bias, distortions,
drive profile, action tendencies from enriched corpus.
derive_schemas() generates generalised schemas via LLM with NER validation.
derive_disposition() maps schemas to disposition axes + PID-5 facets.
export_template() produces BiographyProfile-format YAML.

Refs #499"
```

---

## Batch 5: Integration and documentation

After this batch: end-to-end pipeline works (corpus → template YAML → import → schema revision → disposition signal). Documentation updated.

### Task 5: Integration test and documentation

**Files:**
- Create: `memory-seeding/src/test/java/io/casehub/neocortex/memory/seeding/biography/TemplateIntegrationTest.java`
- Modify: `docs/guides/contributor-guide.md`
- Modify: `CLAUDE.md` (module structure section)

**Interfaces:**
- Consumes: All prior tasks — CognitiveSchemaHandler, BeliefRevisionPhase extension, SubgraphTypes.COGNITIVE_SCHEMA, Schemalike trait
- Produces: Integration test verifying full round-trip, updated documentation

- [ ] **Step 1: Write integration test**

```java
package io.casehub.neocortex.memory.seeding.biography;

import io.casehub.neocortex.mindmap.SubgraphTypes;
import io.casehub.neocortex.mindmap.inmem.InMemoryMindMapStore;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TemplateIntegrationTest {

    @Test
    void fullRoundTrip_templateImport_createsSchemaSubgraph() {
        var mindMapStore = new InMemoryMindMapStore();
        var handler = new CognitiveSchemaHandler(mindMapStore);

        var schemas = List.of(
                new CognitiveSchemaEntry("s1", "formative",
                        "Limitation transcended through expression", 0.85, "INFERRED",
                        List.of("s2"), Map.of()),
                new CognitiveSchemaEntry("s2", "distortion-tendency",
                        "All-or-nothing under stress", 0.70, "INFERRED",
                        List.of(), Map.of("distortionType", "all-or-nothing")),
                new CognitiveSchemaEntry("s3", "appraisal-bias",
                        "High abandonment threat weighting", 0.75, "INFERRED",
                        List.of(), Map.of("secBias.relevance", "0.9")),
                new CognitiveSchemaEntry("s4", "drive-narrative",
                        "Competence through defiance", 0.80, "INFERRED",
                        List.of(), Map.of("driveAxis", "competence")),
                new CognitiveSchemaEntry("s5", "behavioural-pattern",
                        "Withdraw then counter-attack creatively", 0.75, "INFERRED",
                        List.of(), Map.of("capsPattern", "threat-withdraw-create"))
        );

        var profile = new BiographyProfile("agent-1", "tenant-1",
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(), schemas);

        handler.handle(profile, "agent-1", "tenant-1");

        var subgraphs = mindMapStore.listSubgraphs("tenant-1");
        var schemaSg = subgraphs.stream()
                .filter(sg -> SubgraphTypes.COGNITIVE_SCHEMA.equals(sg.type()))
                .findFirst().orElseThrow();
        var nodes = mindMapStore.nodesIn(schemaSg.id(), "tenant-1");
        assertEquals(5, nodes.size());

        var formativeNode = nodes.stream()
                .filter(n -> n.name().contains("Limitation")).findFirst().orElseThrow();
        assertTrue(formativeNode.traits().contains("Schemalike"));
        assertEquals("formative", formativeNode.property("schema-type").orElse(""));

        var edges = mindMapStore.edgesOf(formativeNode.id(), "tenant-1");
        assertEquals(1, edges.size());
        assertEquals("related-schema", edges.get(0).edgeType());
    }
}
```

- [ ] **Step 2: Run integration test**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl memory-seeding -Dtest=TemplateIntegrationTest`
Expected: PASS

- [ ] **Step 3: Update contributor-guide.md**

Add section documenting:
- COGNITIVE_SCHEMA subgraph type and purpose
- Schemalike trait interface and when it's assigned
- CognitiveSchemaHandler import path
- Schema revision via BeliefRevisionPhase
- Disposition signal emission asymmetry (D7)

- [ ] **Step 4: Update CLAUDE.md module structure**

Add CognitiveSchemaHandler to memory-seeding description. Add Schemalike to mindmap-intelligence description. Add COGNITIVE_SCHEMA to mindmap-api SubgraphTypes list.

- [ ] **Step 5: Run full build**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn clean install -DskipTests && JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl mindmap-api,mindmap-intelligence,memory-seeding,cognition`
Expected: Build + tests pass across all affected modules

- [ ] **Step 6: Commit**

```bash
git add memory-seeding/src/test/java/io/casehub/neocortex/memory/seeding/biography/TemplateIntegrationTest.java \
        docs/guides/contributor-guide.md CLAUDE.md
git commit -m "feat(integration): template round-trip test and documentation

Integration test verifies full template import creates 5 schema nodes
with correct traits, properties, and inter-schema edges.
Update contributor guide with COGNITIVE_SCHEMA subgraph documentation.
Update CLAUDE.md module structure.

Closes #499"
```

## References

- [docs/specs/issue-499-behavioural-template-ext/2026-12-03-behavioural-template-extraction-design.md] — design spec
- [mindmap-api/.../SubgraphTypes.java] — subgraph type constants
- [mindmap-intelligence/.../Belieflike.java] — trait interface pattern
- [mindmap-intelligence/.../PersonableTraitRule.java] — trait rule pattern
- [memory-seeding/.../BiographyHandler.java] — biography handler SPI
- [memory-seeding/.../BiographyProfile.java] — biography profile record
- [memory-seeding/.../BiographyTemplateTypes.java] — template type registry
- [memory-seeding/.../EntityEnrichmentHandler.java] — existing handler pattern
- [cognition/.../BeliefRevisionPhase.java] — belief revision consolidation phase
- [cognition/.../DispositionSignalWriter.java] — disposition signal API
- [specs/issue-499-behavioural-template-ext/decisions.md] — 8 design decisions
- [GitHub #499] — focal issue
