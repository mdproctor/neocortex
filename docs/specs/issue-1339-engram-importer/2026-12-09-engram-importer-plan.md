# EngramImporter Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use
> subagent-driven-development (recommended) or executing-plans to
> implement this plan task-by-task. Each task follows TDD
> (test-driven-development) and uses ide-tooling for structural
> editing. Steps use checkbox (`- [ ]`) syntax for tracking.

**Spec:** `docs/specs/issue-1339-engram-importer/2026-12-09-engram-importer-design.md`
**Focal issue:** #1339 — Migrate CorpusImporter.java from mosaic to neocortex
**Issue group:** #1339

**Goal:** Build the gestation bridge — EngramImporter takes an engram and
populates neocortex stores; a Connectome type captures the result as
`connectome-0.json`.

**Architecture:** Decomposed phase-handler pipeline in `memory-seeding/`.
Each phase is a plain Java class consuming engram JSON sections and writing
to store SPIs. Connectome type in `cognition/world` wraps WorldSnapshot with
codex lineage metadata. Personality import reuses the eidos type stack via
`EidosCognitiveProfileBridge`.

**Tech Stack:** Java 21, Jackson, neocortex store SPIs (MindMapStore,
CaseMemoryStore, CapsEngine), eidos-api (AgentDisposition, AmpdFacet),
cognitive-eidos (EidosCognitiveProfileBridge), CognitiveWorld/WorldSnapshot

## Global Constraints

- Java 21 source, Java 26 JVM
- No CDI on EngramImporter itself — plain Java, stores injected via constructor
- All engram field names use snake_case (JSON) → kebab-case (store attributes)
- Existing CorpusImporter patterns (buildMemoryAttributes, buildNodeProperties,
  buildEdgeProperties) are ported and extended, not rewritten from scratch
- Tests use in-memory stores (mindmap-inmem, memory-inmem, caps-testing)
- Every engram field in the gap analysis (#1339 comment) must have a store target

---

## Batch 1: Connectome type + EngramImporter scaffold

### Task 1: Connectome and ConnectomeMetadata records

**Files:**
- Create: `cognition/src/main/java/io/casehub/neocortex/cognition/world/ConnectomeMetadata.java`
- Create: `cognition/src/main/java/io/casehub/neocortex/cognition/world/Connectome.java`
- Create: `cognition/src/main/java/io/casehub/neocortex/cognition/world/ConnectomeWriter.java`
- Test: `cognition/src/test/java/io/casehub/neocortex/cognition/world/ConnectomeTest.java`

**Interfaces:**
- Consumes: `WorldSnapshot`, `WorldJson` (existing in same package)
- Produces: `Connectome(ConnectomeMetadata, WorldSnapshot)`, `ConnectomeWriter.write(Connectome) → String`, `ConnectomeWriter.computeSha(WorldSnapshot) → String`

- [ ] **Step 1: Write ConnectomeMetadata record**

```java
package io.casehub.neocortex.cognition.world;

import org.jspecify.annotations.Nullable;
import java.time.Instant;
import java.util.Objects;

public record ConnectomeMetadata(
    String instance,
    int tick,
    String sha,
    @Nullable String parentSha,
    String inceptionSha,
    @Nullable String forkedFrom,
    @Nullable Integer forkTick,
    Instant createdAt
) {
    public ConnectomeMetadata {
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(sha, "sha");
        Objects.requireNonNull(inceptionSha, "inceptionSha");
        Objects.requireNonNull(createdAt, "createdAt");
        if (tick < 0) throw new IllegalArgumentException("tick must be >= 0");
    }

    public static ConnectomeMetadata incepted(String instance, String sha, Instant createdAt) {
        return new ConnectomeMetadata(instance, 0, sha, null, sha, null, null, createdAt);
    }

    public boolean isIncepted() { return tick == 0 && parentSha == null; }
}
```

- [ ] **Step 2: Write Connectome record**

```java
package io.casehub.neocortex.cognition.world;

import java.util.Objects;

public record Connectome(ConnectomeMetadata metadata, WorldSnapshot snapshot) {
    public Connectome {
        Objects.requireNonNull(metadata, "metadata");
        Objects.requireNonNull(snapshot, "snapshot");
    }
}
```

- [ ] **Step 3: Write ConnectomeWriter**

```java
package io.casehub.neocortex.cognition.world;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public final class ConnectomeWriter {

    private ConnectomeWriter() {}

    public static String write(Connectome connectome) {
        var mapper = WorldJson.mapper();
        try {
            return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(connectome);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static Connectome read(String json) {
        try {
            return WorldJson.mapper().readValue(json, Connectome.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static String computeSha(WorldSnapshot snapshot) {
        String canonical = WorldJson.canonical(snapshot);
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }
}
```

- [ ] **Step 4: Write tests**

Test: round-trip serialization, SHA stability, incepted factory.

```java
@Test void inceptedMetadata_hasSelfReferencingSha() {
    var meta = ConnectomeMetadata.incepted("darwin.0", "abc123", Instant.now());
    assertThat(meta.isIncepted()).isTrue();
    assertThat(meta.inceptionSha()).isEqualTo(meta.sha());
    assertThat(meta.parentSha()).isNull();
}

@Test void connectome_roundTrips() {
    // Build a minimal WorldSnapshot, wrap in Connectome, write, read back
    var snapshot = new WorldSnapshot(1, "tenant-1", Instant.now(),
        new WorldSnapshot.CoreCounters(0, 0), List.of(), Map.of(), List.of());
    var sha = ConnectomeWriter.computeSha(snapshot);
    var meta = ConnectomeMetadata.incepted("darwin.0", sha, Instant.now());
    var connectome = new Connectome(meta, snapshot);
    var json = ConnectomeWriter.write(connectome);
    var restored = ConnectomeWriter.read(json);
    assertThat(restored.metadata().instance()).isEqualTo("darwin.0");
    assertThat(restored.metadata().sha()).isEqualTo(sha);
}

@Test void sha_isDeterministic() {
    var snapshot = new WorldSnapshot(1, "t", Instant.parse("2026-01-01T00:00:00Z"),
        new WorldSnapshot.CoreCounters(0, 0), List.of(), Map.of(), List.of());
    assertThat(ConnectomeWriter.computeSha(snapshot))
        .isEqualTo(ConnectomeWriter.computeSha(snapshot));
}
```

- [ ] **Step 5: Run tests, verify pass**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl cognition -Dtest=ConnectomeTest`

- [ ] **Step 6: Commit**

```
feat(world): Connectome type with metadata and SHA chain

ConnectomeMetadata carries codex lineage (instance, tick, SHA chain).
Connectome wraps WorldSnapshot with metadata. ConnectomeWriter handles
JSON serialization and SHA-256 computation from canonical snapshot.

Refs #1339
```

### Task 2: EngramImporter scaffold and ImportContext

**Files:**
- Modify: `memory-seeding/pom.xml` (add eidos-api, cognitive-eidos deps)
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/ImportConfig.java`
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/ImportContext.java`
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/ImportResult.java`
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/EngramImporter.java`
- Test: `memory-seeding/src/test/java/io/casehub/neocortex/memory/seeding/engram/EngramImporterTest.java`

**Interfaces:**
- Consumes: `MindMapStore`, `CaseMemoryStore`, `CapsEngine` (SPIs), `CognitiveDefaultsRegistry`
- Produces: `EngramImporter.importEngram(InputStream, ImportConfig) → ImportResult`

- [ ] **Step 1: Add dependencies to pom.xml**

Add to memory-seeding/pom.xml dependencies section:

```xml
<dependency>
  <groupId>io.casehub</groupId>
  <artifactId>casehub-eidos-api</artifactId>
</dependency>
<dependency>
  <groupId>io.casehub</groupId>
  <artifactId>casehub-neocortex-cognitive-eidos</artifactId>
</dependency>
```

Verify eidos-api is in the parent BOM. If not, add with appropriate version.

- [ ] **Step 2: Write ImportConfig record**

```java
package io.casehub.neocortex.memory.seeding.engram;

import java.util.Objects;

public record ImportConfig(
    String tenantId,
    String agentId,
    String subjectName,
    String instanceName
) {
    public ImportConfig {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(agentId, "agentId");
        Objects.requireNonNull(subjectName, "subjectName");
        Objects.requireNonNull(instanceName, "instanceName");
    }
}
```

- [ ] **Step 3: Write ImportContext**

Shared mutable state accumulated across phases:

```java
package io.casehub.neocortex.memory.seeding.engram;

import java.util.*;

public final class ImportContext {
    private final Map<String, String> nodeIds = new HashMap<>();
    private final Map<String, String> subgraphIds = new LinkedHashMap<>();
    private final Set<String> edgeTypes = new LinkedHashSet<>();
    private final ImportStats stats = new ImportStats();

    public void putNodeId(String name, String id) { nodeIds.put(name.toLowerCase(), id); }
    public String getNodeId(String name) { return nodeIds.get(name.toLowerCase()); }
    public Map<String, String> nodeIds() { return Collections.unmodifiableMap(nodeIds); }

    public void putSubgraphId(String type, String id) { subgraphIds.put(type, id); }
    public String getSubgraphId(String type) { return subgraphIds.get(type); }
    public Map<String, String> subgraphIds() { return Collections.unmodifiableMap(subgraphIds); }

    public void addEdgeType(String type) { edgeTypes.add(type); }
    public Set<String> edgeTypes() { return Collections.unmodifiableSet(edgeTypes); }

    public ImportStats stats() { return stats; }

    public static final class ImportStats {
        public int nodeCount, edgeCount, memoryCount;
        public int traitsAssigned, nodesWithPad, domainsSplit;
        public int enrichmentsApplied, trajectoriesImported;
        public boolean personalityDerived;
    }
}
```

- [ ] **Step 4: Write ImportResult**

```java
package io.casehub.neocortex.memory.seeding.engram;

public record ImportResult(
    int nodes, int edges, int memories,
    int enrichments, int trajectories,
    boolean personalityDerived,
    String subjectName
) {}
```

- [ ] **Step 5: Write EngramImporter scaffold**

```java
package io.casehub.neocortex.memory.seeding.engram;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.neocortex.caps.CapsEngine;
import io.casehub.neocortex.cognitive.index.CognitiveDefaultsRegistry;
import io.casehub.neocortex.memory.CaseMemoryStore;
import io.casehub.neocortex.mindmap.MindMapStore;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Objects;

public class EngramImporter {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final MindMapStore mindMapStore;
    private final CaseMemoryStore memoryStore;
    private final CapsEngine capsEngine;
    private final CognitiveDefaultsRegistry registry;

    public EngramImporter(MindMapStore mindMapStore, CaseMemoryStore memoryStore,
                          CapsEngine capsEngine, CognitiveDefaultsRegistry registry) {
        this.mindMapStore = Objects.requireNonNull(mindMapStore);
        this.memoryStore = Objects.requireNonNull(memoryStore);
        this.capsEngine = Objects.requireNonNull(capsEngine);
        this.registry = Objects.requireNonNull(registry);
    }

    public ImportResult importEngram(InputStream engram, ImportConfig config) {
        JsonNode root;
        try {
            root = MAPPER.readTree(engram);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to parse engram", e);
        }
        var ctx = new ImportContext();

        // Phases execute in dependency order — added in subsequent tasks
        // Phase 1-11 go here

        var s = ctx.stats();
        return new ImportResult(s.nodeCount, s.edgeCount, s.memoryCount,
                s.enrichmentsApplied, s.trajectoriesImported,
                s.personalityDerived, config.subjectName());
    }
}
```

- [ ] **Step 6: Write skeleton test**

```java
@Test void emptyEngram_producesZeroCounts() {
    var mindMap = new InMemoryMindMapStore();
    var memory = new InMemoryMemoryStore();
    var caps = new InMemoryCapsEngine();
    var registry = new CognitiveDefaultsRegistry();
    var importer = new EngramImporter(mindMap, memory, caps, registry);

    var json = """
        {"format":"v2","subject":"test","nodes":[],"edges":[],
         "memories":[],"entity_enrichments":{},"personality_profile":{},
         "trajectories":{},"stats":{}}
        """;
    var result = importer.importEngram(
        new ByteArrayInputStream(json.getBytes()), 
        new ImportConfig("tenant-1", "agent-1", "Test", "test"));

    assertThat(result.nodes()).isZero();
    assertThat(result.edges()).isZero();
    assertThat(result.memories()).isZero();
}
```

- [ ] **Step 7: Run tests, verify pass**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl memory-seeding -Dtest=EngramImporterTest`

- [ ] **Step 8: Commit**

```
feat(seeding): EngramImporter scaffold with ImportContext

Plain Java orchestrator for engram-to-store gestation. ImportConfig
carries tenant/agent/subject/instance. ImportContext accumulates
phase state. ImportResult returns structured counts.

Refs #1339
```

---

## Batch 2: Graph and memory import phases

### Task 3: Subgraph, node, and edge import phases

Port the graph import logic from CorpusImporter. These are the mechanical
phases that create the MindMap structure.

**Files:**
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/SubgraphCreationPhase.java`
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/NodeImportPhase.java`
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/EdgeImportPhase.java`
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/VocabularyRegistrationPhase.java`
- Modify: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/EngramImporter.java` (wire phases)
- Test: `memory-seeding/src/test/java/io/casehub/neocortex/memory/seeding/engram/GraphImportTest.java`

**Interfaces:**
- Consumes: `JsonNode` (engram sections), `MindMapStore`, `ImportContext`
- Produces: Populated MindMap with nodes, edges, subgraphs, registered vocabulary

- [ ] **Step 1: Write SubgraphCreationPhase**

Port `CorpusImporter.createSubgraphs()`. Creates 8 subgraph types:
PERSON, PLACE, ACTIVITY, GOAL, PROJECT, CONCEPT, ORGANISATION, BEHAVIORAL.
Add COGNITIVE_SCHEMA and COGNITIVE subgraphs (needed by later phases).

- [ ] **Step 2: Write NodeImportPhase**

Port `CorpusImporter.importNodes()` including `buildNodeProperties()` and
`resolveTemporalBounds()`. Full node creation with PAD, traits, properties,
temporal bounds, NodeRef, goal fields, trait properties, source passages.

- [ ] **Step 3: Write EdgeImportPhase**

Port `CorpusImporter.importEdges()` including `buildEdgeProperties()`.
Edge creation with typed relationships, confidence, validation tier.

- [ ] **Step 4: Write VocabularyRegistrationPhase**

Port `CorpusImporter.registerVocabulary()`. Register collected edge types
with MindMapStore vocabulary.

- [ ] **Step 5: Wire phases into EngramImporter**

Add phase instantiation and execution calls in `importEngram()`.

- [ ] **Step 6: Write GraphImportTest**

Test against a minimal engram JSON with 3 nodes, 2 edges. Verify:
- 10 subgraphs created (8 original + COGNITIVE_SCHEMA + COGNITIVE)
- Nodes have correct PAD, traits, properties
- Edges link correct nodes with types
- Vocabulary registered
- Temporal bounds resolved from lifecycle properties

```java
@Test void nodesWithPadAndTraits_imported() { /* ... */ }
@Test void edgesWithProperties_imported() { /* ... */ }
@Test void goalNodeProperties_stored() { /* ... */ }
@Test void temporalBounds_resolved() { /* ... */ }
@Test void vocabularyRegistered() { /* ... */ }
```

- [ ] **Step 7: Run tests, verify pass**

- [ ] **Step 8: Commit**

```
feat(seeding): graph import phases — nodes, edges, subgraphs, vocabulary

Ports CorpusImporter graph logic as decomposed phases. Full node import
with PAD, traits, properties, temporal bounds. Edge import with typed
relationships and metadata. 10 subgraph types created.

Refs #1339
```

### Task 4: Memory import and cooccurrence phases

Port memory import with all 37 attribute fields plus cooccurrence edge
inference from related_entities co-mention.

**Files:**
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/MemoryImportPhase.java`
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/CooccurrenceEdgePhase.java`
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/GoalLinkagePhase.java`
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/MoodBaselinePhase.java`
- Modify: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/EngramImporter.java`
- Test: `memory-seeding/src/test/java/io/casehub/neocortex/memory/seeding/engram/MemoryImportTest.java`
- Test: `memory-seeding/src/test/java/io/casehub/neocortex/memory/seeding/engram/MemoryAttributeTest.java`

**Interfaces:**
- Consumes: `JsonNode` (memories array), `CaseMemoryStore`, `ImportContext`
- Produces: Stored memories with 37-field attributes, cooccurrence edges, mood baseline

- [ ] **Step 1: Write MemoryImportPhase**

Port `CorpusImporter.importMemories()` and `buildMemoryAttributes()`.
The `buildMemoryAttributes` method is the largest single method (~230 lines).
Port it as a package-private static method on `MemoryImportPhase` so the
existing `CorpusImporterAttributeTest` patterns can be migrated directly.

Handle all 37 fields: text, domain, event_type, subject, period,
related_entities, mentioned_entities, source_passage, source_start,
source_end, enrichment_version, extraction_method, extraction_phase,
enrichment_timestamp, pad_justification, drive_justification,
confidence_justification, habituation, caps_inputs, caps_expected_outputs,
goal_impacts, relationship, temporal_period, belief_extraction,
caps_training_labels, defense_mechanisms, moral_reasoning, cultural_context,
pad, occ_emotions, sec_appraisal, action_tendencies, sub_thoughts,
cognitive_distortions, drive_impact, confidence, sec.

New fields not in the old CorpusImporter (must add):
- `belief_extraction` → attribute `belief-extraction` (JSON text)
- `caps_training_labels` → attribute `caps-training-labels` (JSON text)
- `defense_mechanisms` → attribute `defense-mechanisms` (JSON text)
- `moral_reasoning` → attribute `moral-reasoning` (JSON text)
- `cultural_context` → attribute `cultural-context` (JSON text)
- `extraction_phase` → attribute `extraction-phase`
- `mentioned_entities` → attribute `mentioned-entities` (comma-separated)

- [ ] **Step 2: Write CooccurrenceEdgePhase**

Port `CorpusImporter.createCooccurrenceEdges()`. Creates `associated-with`
edges between entities that co-occur in memory related_entities.

- [ ] **Step 3: Write GoalLinkagePhase**

Port `CorpusImporter.linkSubjectToGoals()`. Creates `pursues` edges from
subject person node to all goal-type nodes.

- [ ] **Step 4: Write MoodBaselinePhase**

Port `CorpusImporter.initializeMoodBaseline()`. Averages PAD across all
memories, stores as initial mood state.

- [ ] **Step 5: Wire into EngramImporter**

- [ ] **Step 6: Write MemoryAttributeTest**

Migrate all tests from `CorpusImporterAttributeTest` plus add tests for
the 7 new fields. Static method `MemoryImportPhase.buildMemoryAttributes()`
is the test target.

```java
@Test void beliefExtraction_storedAsAttribute() { /* ... */ }
@Test void capsTrainingLabels_storedAsAttribute() { /* ... */ }
@Test void defenseMechanisms_storedAsAttribute() { /* ... */ }
@Test void moralReasoning_storedAsAttribute() { /* ... */ }
@Test void culturalContext_storedAsAttribute() { /* ... */ }
@Test void extractionPhase_storedAsAttribute() { /* ... */ }
@Test void mentionedEntities_storedAsAttribute() { /* ... */ }
```

- [ ] **Step 7: Write MemoryImportTest**

Integration-level test: import 5 memories with mixed domains, verify
domain split, PAD, confidence, cooccurrence edges, goal linkage, mood
baseline.

- [ ] **Step 8: Run tests, verify pass**

- [ ] **Step 9: Commit**

```
feat(seeding): memory import phases — 37 fields, cooccurrence, mood

Ports and extends CorpusImporter memory logic. All 37 engram memory
fields mapped to store attributes. Cooccurrence edges from
related_entities. Goal linkage. Mood baseline from PAD average.

Refs #1339
```

---

## Batch 3: Entity enrichments, personality, trajectories

### Task 5: EntityEnrichmentPhase — all 12 fields

The most significant new code. Handles all 12 entity enrichment fields
for every entity in the engram (not just the subject).

**Files:**
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/EntityEnrichmentPhase.java`
- Modify: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/EngramImporter.java`
- Test: `memory-seeding/src/test/java/io/casehub/neocortex/memory/seeding/engram/EntityEnrichmentPhaseTest.java`

**Interfaces:**
- Consumes: `JsonNode` (entity_enrichments object), all stores, `ImportContext`
- Produces: Drive baselines on nodes, CAPS state, BEHAVIORAL attractor nodes,
  COGNITIVE_SCHEMA nodes, goal coherence edges, entity identity properties,
  relationship/reflection domain memories

- [ ] **Step 1: Write EntityEnrichmentPhase**

Handle each field:

1. `drive_baselines` — node properties `drive.{axis}` (port from CorpusImporter)
2. `caps_patterns` — `CapsEngine` initialize + settle (port from CorpusImporter.seedCapsWeights)
3. `behavioural_attractors` — BEHAVIORAL subgraph nodes with CapsGenerated trait (port from CorpusImporter)
4. `cognitive_schemas` — COGNITIVE_SCHEMA subgraph nodes with Schemalike trait. Each schema entry has text, type, confidence. Store as node with schema properties.
5. `goal_coherence` — GOAL subgraph edges blocks/enables + theme nodes (port from CorpusImporter.importGoalCoherence)
6. `entity_identity` — node properties: `entity.canonical-name`, `entity.pronouns`, `entity.aliases`, `entity.role-description`
7. `relationship_stages` — CaseMemoryStore domain=relationship: stage name, trust level, duration, description as attributes
8. `relationship_bdi` — CaseMemoryStore domain=reflection: beliefs, desires, intentions as structured text with BDI-typed attributes
9. `theory_of_mind` — CaseMemoryStore domain=reflection: entity's model of the subject as reflection text with enrichment-type=theory-of-mind attribute
10. `relationship_cognitive_state` — CaseMemoryStore domain=relationship: cognitive state aspects as attributes (trust, familiarity, emotional bond)
11. `motivation_taxonomy` — GOAL node properties: motivation type, needs hierarchy tier, goal linkage
12. `synthesis_pass` — skip (diagnostic)

Fields 1-6 apply to subject entity. Fields 1-12 apply to all entities.

- [ ] **Step 2: Write tests for each field**

Test each enrichment field independently with synthetic JSON:

```java
@Test void driveBaselines_storedAsNodeProperties() { /* ... */ }
@Test void capsPatterns_initializeEngine() { /* ... */ }
@Test void behaviouralAttractors_createNodes() { /* ... */ }
@Test void cognitiveSchemas_createNodes() { /* ... */ }
@Test void goalCoherence_createsEdges() { /* ... */ }
@Test void entityIdentity_storedAsProperties() { /* ... */ }
@Test void relationshipStages_storedAsMemories() { /* ... */ }
@Test void relationshipBdi_storedAsReflections() { /* ... */ }
@Test void theoryOfMind_storedAsReflections() { /* ... */ }
@Test void relationshipCognitiveState_storedAsMemories() { /* ... */ }
@Test void motivationTaxonomy_storedAsGoalProperties() { /* ... */ }
@Test void synthesisPass_skipped() { /* ... */ }
@Test void nonSubjectEntity_allFieldsProcessed() { /* ... */ }
```

- [ ] **Step 3: Run tests, verify pass**

- [ ] **Step 4: Commit**

```
feat(seeding): EntityEnrichmentPhase — all 12 fields

Imports drive baselines, CAPS patterns, behavioural attractors,
cognitive schemas, goal coherence, entity identity, relationship
stages, BDI, theory of mind, cognitive state, motivation taxonomy.
Processes all entities, not just subject.

Refs #1339
```

### Task 6: PersonalityImportPhase via eidos bridge

**Files:**
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/PersonalityImportPhase.java`
- Modify: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/EngramImporter.java`
- Test: `memory-seeding/src/test/java/io/casehub/neocortex/memory/seeding/engram/PersonalityImportTest.java`

**Interfaces:**
- Consumes: `JsonNode` (personality_profile), `CognitiveDefaultsRegistry`, eidos bridge
- Produces: `CognitiveDefaults` registered with full PID-5 facets + disposition

- [ ] **Step 1: Write PersonalityImportPhase**

Parse engram personality profile → eidos types → bridge → derive:

1. Extract disposition axes from `personality_profile.disposition` (5 axes as numeric 0-1 → term mapping via thresholds)
2. Extract AMPD/PID-5 facets from `personality_profile.frameworks.ampd` → `List<AmpdFacet>` (name→score, 0-100 scale)
3. Extract MBTI from `personality_profile.frameworks.mbti.type`
4. Extract enneagram from `personality_profile.frameworks.enneagram.type`
5. Extract situational profiles from `personality_profile.situational_profiles` → `List<SituationalProfile>`
6. Build `AgentDisposition` via builder
7. Build `AgentDescriptor` with agentId from config
8. `EidosCognitiveProfileBridge.toDescriptorView()` → `DescriptorView`
9. `CognitiveDerivationEngine.derive()` → `CognitiveDefaults`
10. Register with `CognitiveDefaultsRegistry`

Store remaining frameworks (OCEAN, Jungian, DISC, Belbin, etc.) as
properties on the subject's person node.

- [ ] **Step 2: Write tests**

```java
@Test void disposition_derivesToCognitiveDefaults() { /* ... */ }
@Test void ampdFacets_bridgedToPersonalityFacets() { /* ... */ }
@Test void situationalProfiles_passedThrough() { /* ... */ }
@Test void remainingFrameworks_storedAsNodeProperties() { /* ... */ }
@Test void missingPersonalityProfile_skipped() { /* ... */ }
```

- [ ] **Step 3: Run tests, verify pass**

- [ ] **Step 4: Commit**

```
feat(seeding): PersonalityImportPhase via eidos bridge

Builds AgentDisposition from engram personality profile (disposition
axes, PID-5 facets, MBTI, enneagram, situational profiles). Bridges
to neocortex via EidosCognitiveProfileBridge, derives CognitiveDefaults.
Remaining frameworks stored as subject node properties.

Refs #1339
```

### Task 7: TrajectoryImportPhase

**Files:**
- Create: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/TrajectoryImportPhase.java`
- Modify: `memory-seeding/src/main/java/io/casehub/neocortex/memory/seeding/engram/EngramImporter.java`
- Test: `memory-seeding/src/test/java/io/casehub/neocortex/memory/seeding/engram/TrajectoryImportTest.java`

**Interfaces:**
- Consumes: `JsonNode` (trajectories), `CaseMemoryStore`, `ImportConfig`
- Produces: Domain=trajectory memories for each trajectory type

- [ ] **Step 1: Write TrajectoryImportPhase**

6 trajectory types, each stored as domain=trajectory memories:

- `habituation`: entries with stimulus, response, period, repetition_count → attributes
- `defense_patterns`: entries with mechanism, trigger, context → attributes
- `belief_evolution`: entries with belief, old_evidence, new_evidence, period → attributes
- `relationship_trajectories`: entries with person, stage_from, stage_to, period → attributes
- `theory_of_mind`: entries with person, model_update, accuracy → attributes
- `summary`: single dict → one reflection memory with trajectory-type=summary

Each entry becomes a memory:
```java
MemoryInput.of(subject, new MemoryDomain("trajectory"), tenantId, entry.text)
    .withAttributes(Map.of("trajectory-type", type, ...))
```

- [ ] **Step 2: Write tests**

```java
@Test void habituation_storedWithAttributes() { /* ... */ }
@Test void beliefEvolution_storedWithPeriod() { /* ... */ }
@Test void trajectorySummary_storedAsReflection() { /* ... */ }
@Test void emptyTrajectories_producesZero() { /* ... */ }
```

- [ ] **Step 3: Run tests, verify pass**

- [ ] **Step 4: Commit**

```
feat(seeding): TrajectoryImportPhase — 6 trajectory types

Imports habituation, defense patterns, belief evolution, relationship
trajectories, theory of mind, and summary as domain=trajectory
memories with typed attributes.

Refs #1339
```

---

## Batch 4: Integration test + Python renames

### Task 8: Darwin engram integration test

End-to-end test: import Darwin's real engram, verify store contents,
build connectome.

**Files:**
- Create: `memory-seeding/src/test/java/io/casehub/neocortex/memory/seeding/engram/DarwinEngramIntegrationTest.java`
- Note: Darwin's engram is at `biographies/darwin/engram.json` — copy to test resources or load via path

**Interfaces:**
- Consumes: All phases, real engram
- Produces: Verified import with counts matching engram stats

- [ ] **Step 1: Write integration test**

```java
class DarwinEngramIntegrationTest {

    @Test void darwinEngram_importsCompletely() {
        var mindMap = new InMemoryMindMapStore();
        var memory = new InMemoryMemoryStore();
        var caps = new InMemoryCapsEngine();
        var registry = new CognitiveDefaultsRegistry();
        var importer = new EngramImporter(mindMap, memory, caps, registry);

        var config = new ImportConfig("darwin-tenant", "darwin-agent",
                "Charles Darwin", "darwin");

        ImportResult result;
        try (var is = Files.newInputStream(Path.of("biographies/darwin/engram.json"))) {
            result = importer.importEngram(is, config);
        }

        // Verify counts match engram stats
        assertThat(result.nodes()).isEqualTo(234);
        assertThat(result.edges()).isGreaterThan(618); // includes cooccurrence
        assertThat(result.memories()).isEqualTo(438);

        // Verify enrichments applied
        assertThat(result.enrichments()).isGreaterThan(0);

        // Verify personality derived
        assertThat(result.personalityDerived()).isTrue();
        var defaults = registry.forAgent("darwin-agent");
        assertThat(defaults).isPresent();

        // Verify trajectories
        assertThat(result.trajectories()).isGreaterThan(0);
    }
}
```

- [ ] **Step 2: Run test, verify pass**

Run: `JAVA_HOME=$(/usr/libexec/java_home -v 26) mvn test -pl memory-seeding -Dtest=DarwinEngramIntegrationTest`

- [ ] **Step 3: Commit**

```
test(seeding): Darwin engram integration test

End-to-end import of Darwin's 15/15 RICH engram. Verifies 234 nodes,
438 memories, entity enrichments, personality derivation with PID-5
facets, trajectory import.

Refs #1339
```

### Task 9: Python script renames + docstring fixes

**Files:**
- Rename: `biographies/scripts/assemble_corpus.py` → `assemble_engram.py`
- Rename: `biographies/scripts/verify_corpus.py` → `verify_engram.py`
- Rename: `biographies/scripts/compare_corpus.py` → `compare_engrams.py`
- Rename: `biographies/scripts/convert_corpus.py` → `convert_engram.py`
- Modify: `biographies/scripts/run_pipeline.sh` (3 references)
- Modify: `biographies/scripts/iterate.sh` (2 references)

**Interfaces:**
- Consumes: Existing Python scripts
- Produces: Renamed scripts with updated docstrings and shell references

- [ ] **Step 1: Rename scripts**

Use `git mv` for each:
```bash
git mv biographies/scripts/assemble_corpus.py biographies/scripts/assemble_engram.py
git mv biographies/scripts/verify_corpus.py biographies/scripts/verify_engram.py
git mv biographies/scripts/compare_corpus.py biographies/scripts/compare_engrams.py
git mv biographies/scripts/convert_corpus.py biographies/scripts/convert_engram.py
```

- [ ] **Step 2: Fix docstrings**

Each script: update first-line docstring to reference engram, not corpus.
Update any internal comments or print statements that say "corpus".

- [ ] **Step 3: Update run_pipeline.sh references**

Lines referencing the renamed scripts. Also update any banner text to
reference commissioning/conception terminology.

- [ ] **Step 4: Update iterate.sh references**

Lines referencing `compare_corpus.py`.

- [ ] **Step 5: Verify scripts still work**

Run a quick test: `python3 biographies/scripts/verify_engram.py --help`
(or similar) to confirm the rename didn't break imports.

- [ ] **Step 6: Commit**

```
refactor(scripts): rename corpus → engram (codex terminology)

assemble_corpus.py → assemble_engram.py
verify_corpus.py → verify_engram.py
compare_corpus.py → compare_engrams.py
convert_corpus.py → convert_engram.py

Updated run_pipeline.sh and iterate.sh references. Fixed stale
docstrings that referenced "corpus" terminology.

Refs #1339
```

---

## References

- `docs/specs/issue-1339-engram-importer/2026-12-09-engram-importer-design.md` — design spec
- `docs/specs/carma-codex.md` — codex terminology
- `CorpusImporter.java` (mosaic cognitive-workbench) — source to migrate
- `CorpusImporterAttributeTest.java` (mosaic) — test patterns to migrate
- `memory-seeding/src/main/java/.../biography/EntityEnrichmentHandler.java` — existing enrichment patterns
- `cognitive-eidos/src/main/java/.../EidosCognitiveProfileBridge.java` — personality bridge
- `cognition/src/main/java/.../world/WorldSnapshot.java` — save-point type
- `cognition/src/main/java/.../world/CognitiveWorld.java` — world composition
- `cognition/src/main/java/.../world/WorldJson.java` — canonical serialization
- #1339 comment — full engram field gap analysis
- #1338 — parent epic (inception pipeline)
