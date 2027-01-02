# Engram Provenance Index Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use
> subagent-driven-development (recommended) or executing-plans to
> implement this plan task-by-task. Each task follows TDD
> (test-driven-development) and uses ide-tooling for structural
> editing. Steps use checkbox (`- [ ]`) syntax for tracking.

**Spec:** GitHub issue #1551
**Focal issue:** #1551 — Engram provenance index: bidirectional atom-level mapping to BioML source blocks
**Issue group:** #1551, subsumes #1513

**Goal:** Build a bidirectional atom-level provenance index that maps every engram atom (memory text, attribute, node property, edge) back to the BioML source block and field that produced it.

**Architecture:** A `ProvenanceIndex` accumulates `ProvenanceEntry` records during `BiomlCompiler.compile()`. Each entry maps an atom address (memory ID + field, node ID + property, edge ID) to a BioML source location (block type, block ID, field) and the derivation rule that produced it. The index is returned in `CompileResult` and serialized as a JSON supplement file alongside the engram.

**Tech Stack:** Java 21, Jackson for JSON serialization

## Global Constraints

- No new Maven modules — all types live in `generation-pipeline`
- Provenance is a supplement file, not embedded in the engram — the engram stays lean for LLM consumption
- Atom addresses use store-assigned IDs (memoryId, nodeId, edgeId) captured at call sites
- The index is append-only during compilation — no mutations after initial recording

---

## Batch 1: Provenance data model and index

### Task 1: ProvenanceEntry, AtomAddress, SourceLocation, ProvenanceIndex

**Files:**
- Create: `generation-pipeline/src/main/java/io/casehub/neocortex/generation/bioml/provenance/AtomAddress.java`
- Create: `generation-pipeline/src/main/java/io/casehub/neocortex/generation/bioml/provenance/SourceLocation.java`
- Create: `generation-pipeline/src/main/java/io/casehub/neocortex/generation/bioml/provenance/ProvenanceEntry.java`
- Create: `generation-pipeline/src/main/java/io/casehub/neocortex/generation/bioml/provenance/ProvenanceIndex.java`
- Test: `generation-pipeline/src/test/java/io/casehub/neocortex/generation/bioml/provenance/ProvenanceIndexTest.java`

**Interfaces:**
- Consumes: nothing (leaf types)
- Produces:
  - `AtomAddress` — record with `kind` (MEMORY_TEXT, MEMORY_ATTR, MEMORY_PAD, NODE_PROP, NODE_LABEL, EDGE), `id` (store-assigned), `field` (attribute key or property name, nullable)
  - `SourceLocation` — record with `blockType` (entity, event, cognitive, theme, tension, psych, personality), `blockId`, `field` (which field within the block — description, felt, patterns, when, relates, etc.)
  - `ProvenanceEntry` — record with `atom` (AtomAddress), `source` (SourceLocation), `derivationRule` (String — which compile method/rule produced it, e.g. "compileEvent.observation", "applyScope.period")
  - `ProvenanceIndex` — mutable collector with `record(AtomAddress, SourceLocation, String derivationRule)`, `entries()` returning unmodifiable list, `forAtom(String id)` and `forSource(String blockId)` for bidirectional lookup
- Discovery: Not applicable — pure data types, no CDI

**Test cases:**
1. Record and retrieve entries — basic recording
2. Bidirectional lookup by atom ID — forAtom returns all entries for a given store ID
3. Bidirectional lookup by source block ID — forSource returns all entries for a given BioML block
4. Empty index returns empty lists — edge case
5. Multiple atoms from same source — one event produces memory text + attributes

- [ ] **Step 1: Write failing tests for cases 1-3**

```java
class ProvenanceIndexTest {

    @Test
    void recordAndRetrieve() {
        var index = new ProvenanceIndex();
        var atom = new AtomAddress(AtomAddress.Kind.MEMORY_TEXT, "mem-1", null);
        var source = new SourceLocation("event", "bahia-landing", "description");
        index.record(atom, source, "compileEvent.observation");

        assertEquals(1, index.entries().size());
        var entry = index.entries().getFirst();
        assertEquals(atom, entry.atom());
        assertEquals(source, entry.source());
        assertEquals("compileEvent.observation", entry.derivationRule());
    }

    @Test
    void lookupByAtomId() {
        var index = new ProvenanceIndex();
        index.record(
            new AtomAddress(AtomAddress.Kind.MEMORY_TEXT, "mem-1", null),
            new SourceLocation("event", "bahia-landing", "description"),
            "compileEvent.observation");
        index.record(
            new AtomAddress(AtomAddress.Kind.MEMORY_ATTR, "mem-1", "event-type"),
            new SourceLocation("event", "bahia-landing", null),
            "applyScope.eventType");

        var results = index.forAtom("mem-1");
        assertEquals(2, results.size());
    }

    @Test
    void lookupBySourceBlockId() {
        var index = new ProvenanceIndex();
        index.record(
            new AtomAddress(AtomAddress.Kind.MEMORY_TEXT, "mem-1", null),
            new SourceLocation("event", "bahia-landing", "description"),
            "compileEvent.observation");
        index.record(
            new AtomAddress(AtomAddress.Kind.MEMORY_TEXT, "mem-2", null),
            new SourceLocation("cognitive", "geology-goal", "content"),
            "compileCognitive");

        var results = index.forSource("bahia-landing");
        assertEquals(1, results.size());
        assertEquals("mem-1", results.getFirst().atom().id());
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `mvn test -pl generation-pipeline -Dtest=ProvenanceIndexTest -Dsurefire.failIfNoSpecifiedTests=false`
Expected: Compilation failure (classes don't exist yet)

- [ ] **Step 3: Implement AtomAddress, SourceLocation, ProvenanceEntry, ProvenanceIndex**

```java
// AtomAddress.java
package io.casehub.neocortex.generation.bioml.provenance;

public record AtomAddress(Kind kind, String id, String field) {
    public enum Kind {
        MEMORY_TEXT, MEMORY_ATTR, MEMORY_PAD, NODE_PROP, NODE_LABEL, EDGE
    }
}

// SourceLocation.java
package io.casehub.neocortex.generation.bioml.provenance;

public record SourceLocation(String blockType, String blockId, String field) {}

// ProvenanceEntry.java
package io.casehub.neocortex.generation.bioml.provenance;

public record ProvenanceEntry(AtomAddress atom, SourceLocation source, String derivationRule) {}

// ProvenanceIndex.java
package io.casehub.neocortex.generation.bioml.provenance;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ProvenanceIndex {

    private final List<ProvenanceEntry> entries = new ArrayList<>();

    public void record(AtomAddress atom, SourceLocation source, String derivationRule) {
        entries.add(new ProvenanceEntry(atom, source, derivationRule));
    }

    public List<ProvenanceEntry> entries() {
        return Collections.unmodifiableList(entries);
    }

    public List<ProvenanceEntry> forAtom(String id) {
        return entries.stream()
                .filter(e -> id.equals(e.atom().id()))
                .toList();
    }

    public List<ProvenanceEntry> forSource(String blockId) {
        return entries.stream()
                .filter(e -> blockId.equals(e.source().blockId()))
                .toList();
    }

    public boolean isEmpty() {
        return entries.isEmpty();
    }

    public int size() {
        return entries.size();
    }
}
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `mvn test -pl generation-pipeline -Dtest=ProvenanceIndexTest`
Expected: 3 PASSED

- [ ] **Step 5: Write failing tests for edge cases (4-5)**

```java
    @Test
    void emptyIndexReturnsEmptyLists() {
        var index = new ProvenanceIndex();
        assertTrue(index.isEmpty());
        assertEquals(0, index.size());
        assertTrue(index.entries().isEmpty());
        assertTrue(index.forAtom("nonexistent").isEmpty());
        assertTrue(index.forSource("nonexistent").isEmpty());
    }

    @Test
    void multipleAtomsFromSameSource() {
        var index = new ProvenanceIndex();
        var source = new SourceLocation("event", "bahia-landing", null);
        index.record(new AtomAddress(AtomAddress.Kind.MEMORY_TEXT, "mem-1", null),
                     source, "compileEvent.text");
        index.record(new AtomAddress(AtomAddress.Kind.MEMORY_ATTR, "mem-1", "event-type"),
                     new SourceLocation("event", "bahia-landing", null), "applyScope.eventType");
        index.record(new AtomAddress(AtomAddress.Kind.MEMORY_ATTR, "mem-1", "period"),
                     new SourceLocation("event", "bahia-landing", "when"), "applyScope.period");

        assertEquals(3, index.forSource("bahia-landing").size());
        assertEquals(3, index.forAtom("mem-1").size());
        assertFalse(index.isEmpty());
        assertEquals(3, index.size());
    }
```

- [ ] **Step 6: Run tests to verify they pass (implementation already covers these)**

Run: `mvn test -pl generation-pipeline -Dtest=ProvenanceIndexTest`
Expected: 5 PASSED

- [ ] **Step 7: Commit**

```bash
git add generation-pipeline/src/main/java/io/casehub/neocortex/generation/bioml/provenance/
git add generation-pipeline/src/test/java/io/casehub/neocortex/generation/bioml/provenance/
git commit -m "feat(#1551): add provenance data model — AtomAddress, SourceLocation, ProvenanceEntry, ProvenanceIndex

Refs #1551"
```

---

## Batch 2: Compiler instrumentation

### Task 2: Wire ProvenanceIndex into BiomlCompiler

**Files:**
- Modify: `generation-pipeline/src/main/java/io/casehub/neocortex/generation/bioml/BiomlCompiler.java` (CompileContext, CompileResult, all compile methods)
- Test: `generation-pipeline/src/test/java/io/casehub/neocortex/generation/bioml/BiomlCompilerProvenanceTest.java`

**Interfaces:**
- Consumes: `ProvenanceIndex`, `AtomAddress`, `SourceLocation` from Task 1
- Produces:
  - `CompileResult` gains a `provenanceIndex()` field (ProvenanceIndex)
  - Every `ctx.memory.store()` call captures the returned memoryId and records provenance for text, each attribute, and PAD
  - Every `ctx.mindMap.addNode()` call records provenance for node properties
  - Every `ctx.mindMap.addEdge()` call records provenance for the edge
- Discovery: Not applicable — `CompileResult` is already returned by the existing `compile()` API

**Test cases:**
1. compileEvent produces provenance for memory text — derivation rule "compileEvent.observation"
2. applyScope produces provenance for each attribute (event-type, period, related-entities, mentioned-entities, developmental-period) — each with its own derivation rule
3. compileCognitive produces provenance for cognitive node, holder edge, and reflection memory
4. compileTheme produces provenance for theme memory
5. storePsychMemories produces provenance for each psych type (felt→mood-snapshot, patterns→reflection, mechanisms→reflection, behavioral→observation, triggers→reflection)
6. compileEntity produces provenance for entity node and properties (aliases, born)
7. Provenance index is accessible via CompileResult.provenanceIndex()
8. Bidirectional lookup works end-to-end: given a memoryId from compile output, trace back to BioML block; given a block ID, find all produced atoms

- [ ] **Step 1: Write failing test for case 7 — CompileResult carries provenance**

Use the existing `BiomlCompilerTest` fixtures (Darwin BioML) as a reference for test setup. Create a focused provenance test that compiles a minimal BioML document and checks the provenance index.

```java
class BiomlCompilerProvenanceTest {

    @Test
    void compileResultCarriesProvenanceIndex() {
        var doc = minimalDoc();  // one entity, one event with one participant + psych
        var mindMap = new InMemoryMindMapStore();
        var memory = new InMemoryMemoryStore(PRINCIPAL);

        var result = BiomlCompiler.compile(doc, mindMap, memory, "test-tenant");

        assertNotNull(result.provenanceIndex());
        assertFalse(result.provenanceIndex().isEmpty());
    }
}
```

- [ ] **Step 2: Run test to verify it fails (CompileResult has no provenanceIndex field yet)**

- [ ] **Step 3: Add ProvenanceIndex to CompileContext and CompileResult**

Add `ProvenanceIndex provenance` field to `CompileContext`. Add `ProvenanceIndex provenanceIndex` to `CompileResult` record. Pass it through in the return statement of `compile()`.

- [ ] **Step 4: Run test to verify it passes**

- [ ] **Step 5: Write failing tests for cases 1-2 — event and scope provenance**

```java
    @Test
    void compileEventRecordsMemoryTextProvenance() {
        var doc = minimalDoc();
        var mindMap = new InMemoryMindMapStore();
        var memory = new InMemoryMemoryStore(PRINCIPAL);

        var result = BiomlCompiler.compile(doc, mindMap, memory, "test-tenant");
        var index = result.provenanceIndex();

        var textEntries = index.entries().stream()
                .filter(e -> e.atom().kind() == AtomAddress.Kind.MEMORY_TEXT)
                .toList();
        assertFalse(textEntries.isEmpty(), "Should record text provenance for event memory");

        var first = textEntries.getFirst();
        assertEquals("event", first.source().blockType());
        assertEquals("compileEvent.observation", first.derivationRule());
    }

    @Test
    void applyScopeRecordsAttributeProvenance() {
        var doc = docWithDatedEvent();  // entity with born year + event with when
        var mindMap = new InMemoryMindMapStore();
        var memory = new InMemoryMemoryStore(PRINCIPAL);

        var result = BiomlCompiler.compile(doc, mindMap, memory, "test-tenant");
        var index = result.provenanceIndex();

        var attrEntries = index.entries().stream()
                .filter(e -> e.atom().kind() == AtomAddress.Kind.MEMORY_ATTR)
                .toList();

        var eventTypeEntry = attrEntries.stream()
                .filter(e -> "event-type".equals(e.atom().field()))
                .findFirst();
        assertTrue(eventTypeEntry.isPresent(), "Should record event-type provenance");
        assertEquals("applyScope.eventType", eventTypeEntry.get().derivationRule());

        var periodEntry = attrEntries.stream()
                .filter(e -> "period".equals(e.atom().field()))
                .findFirst();
        assertTrue(periodEntry.isPresent(), "Should record period provenance");
    }
```

- [ ] **Step 6: Instrument compile methods to record provenance**

For each `ctx.memory.store(input)` call site in BiomlCompiler:
1. Capture the returned memoryId: `String memoryId = ctx.memory.store(input);`
2. Record text provenance: `ctx.provenance.record(new AtomAddress(MEMORY_TEXT, memoryId, null), new SourceLocation(...), "rule")`
3. Record attribute provenance for each attribute on the input

For `applyScope`: record provenance for each attribute it adds (event-type, period, related-entities, mentioned-entities, developmental-period).

For `ctx.mindMap.addNode()`: record provenance for each property.

For `ctx.mindMap.addEdge()`: record provenance for the edge.

The instrumentation touches these methods:
- `compileEntity` — node creation, alias, born property
- `compileEvent` — participant memories, no-participant memory
- `compileCognitive` — cognitive node, holder edge, reflection memory
- `compileTheme` — theme memory
- `compileAmbivalentTension` / `compileStancePole` — stance nodes, edges, memory
- `storePsychMemories` — up to 5 memories per psych block
- `applyScope` — 5 scope attributes
- `compilePersonality` — personality nodes

Key change to `applyScope`: it needs the `ProvenanceIndex` and source info. Change signature to accept the source block context, or pass it through `CompileContext`.

- [ ] **Step 7: Run all provenance tests to verify they pass**

Run: `mvn test -pl generation-pipeline -Dtest=BiomlCompilerProvenanceTest`

- [ ] **Step 8: Write failing tests for cases 3-6 (cognitive, theme, psych, entity)**

```java
    @Test
    void compileCognitiveRecordsNodeAndMemoryProvenance() {
        var doc = docWithCognitive();  // entity + cognitive block
        var result = BiomlCompiler.compile(doc, new InMemoryMindMapStore(),
                                           new InMemoryMemoryStore(PRINCIPAL), "t");
        var index = result.provenanceIndex();

        var cogEntries = index.forSource("geology-goal");
        assertFalse(cogEntries.isEmpty());

        assertTrue(cogEntries.stream().anyMatch(
                e -> e.atom().kind() == AtomAddress.Kind.NODE_PROP));
        assertTrue(cogEntries.stream().anyMatch(
                e -> e.atom().kind() == AtomAddress.Kind.MEMORY_TEXT));
    }

    @Test
    void storePsychMemoriesRecordsPerTypeProvenance() {
        var doc = docWithPsych();  // event with psych: felt + patterns
        var result = BiomlCompiler.compile(doc, new InMemoryMindMapStore(),
                                           new InMemoryMemoryStore(PRINCIPAL), "t");
        var index = result.provenanceIndex();

        var psych = index.entries().stream()
                .filter(e -> e.derivationRule().startsWith("storePsych"))
                .toList();
        assertTrue(psych.size() >= 2, "felt + patterns should each produce provenance");
    }
```

- [ ] **Step 9: Verify all tests pass**

Run: `mvn test -pl generation-pipeline -Dtest=BiomlCompilerProvenanceTest`

- [ ] **Step 10: Run existing BiomlCompilerTest to verify no regressions**

Run: `mvn test -pl generation-pipeline -Dtest=BiomlCompilerTest`
Expected: All existing tests pass — provenance is additive, no behaviour changes

- [ ] **Step 11: Commit**

```bash
git add generation-pipeline/src/main/java/io/casehub/neocortex/generation/bioml/BiomlCompiler.java
git add generation-pipeline/src/test/java/io/casehub/neocortex/generation/bioml/BiomlCompilerProvenanceTest.java
git commit -m "feat(#1551): instrument BiomlCompiler to record atom-level provenance

Every memory store, node creation, edge creation, and scope application
now records a ProvenanceEntry mapping the store-assigned ID to the BioML
source block and field. CompileResult carries the ProvenanceIndex.

Refs #1551"
```

---

## Batch 3: Serialization and system verification

### Task 3: Serialize provenance as JSON supplement

**Files:**
- Create: `generation-pipeline/src/main/java/io/casehub/neocortex/generation/bioml/provenance/ProvenanceSerializer.java`
- Test: `generation-pipeline/src/test/java/io/casehub/neocortex/generation/bioml/provenance/ProvenanceSerializerTest.java`

**Interfaces:**
- Consumes: `ProvenanceIndex` from Task 1
- Produces:
  - `ProvenanceSerializer.serialize(ProvenanceIndex) → String` — JSON output
  - `ProvenanceSerializer.deserialize(String) → ProvenanceIndex` — round-trip for downstream consumers
- Discovery: Not applicable — static utility class

**Test cases:**
1. Serialize produces valid JSON with format version
2. JSON contains atomToSource array with correct structure
3. JSON contains sourceToAtoms map for bidirectional lookup
4. Round-trip: serialize then deserialize preserves all entries
5. Empty index serializes to valid JSON with empty arrays

**JSON format:**
```json
{
  "format": "provenance-v1",
  "entries": [
    {
      "atom": { "kind": "MEMORY_TEXT", "id": "mem-1", "field": null },
      "source": { "blockType": "event", "blockId": "bahia-landing", "field": "description" },
      "derivationRule": "compileEvent.observation"
    }
  ],
  "sourceIndex": {
    "bahia-landing": ["mem-1"],
    "geology-goal": ["mem-2", "node-3"]
  }
}
```

- [ ] **Step 1: Write failing tests**

```java
class ProvenanceSerializerTest {

    @Test
    void serializeProducesValidJson() throws Exception {
        var index = indexWithEntries();
        String json = ProvenanceSerializer.serialize(index);

        var mapper = new ObjectMapper();
        var root = mapper.readTree(json);
        assertEquals("provenance-v1", root.get("format").asText());
        assertTrue(root.get("entries").isArray());
        assertTrue(root.get("sourceIndex").isObject());
    }

    @Test
    void roundTripPreservesEntries() {
        var index = indexWithEntries();
        String json = ProvenanceSerializer.serialize(index);
        var restored = ProvenanceSerializer.deserialize(json);

        assertEquals(index.size(), restored.size());
        assertEquals(index.entries().getFirst().atom(), restored.entries().getFirst().atom());
        assertEquals(index.entries().getFirst().source(), restored.entries().getFirst().source());
    }

    @Test
    void emptyIndexSerializesToValidJson() {
        String json = ProvenanceSerializer.serialize(new ProvenanceIndex());
        var restored = ProvenanceSerializer.deserialize(json);
        assertTrue(restored.isEmpty());
    }

    private ProvenanceIndex indexWithEntries() {
        var index = new ProvenanceIndex();
        index.record(
            new AtomAddress(AtomAddress.Kind.MEMORY_TEXT, "mem-1", null),
            new SourceLocation("event", "bahia-landing", "description"),
            "compileEvent.observation");
        index.record(
            new AtomAddress(AtomAddress.Kind.MEMORY_ATTR, "mem-1", "event-type"),
            new SourceLocation("event", "bahia-landing", null),
            "applyScope.eventType");
        return index;
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

- [ ] **Step 3: Implement ProvenanceSerializer**

```java
package io.casehub.neocortex.generation.bioml.provenance;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.*;

public final class ProvenanceSerializer {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ProvenanceSerializer() {}

    public static String serialize(ProvenanceIndex index) {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("format", "provenance-v1");

        ArrayNode entries = root.putArray("entries");
        Map<String, Set<String>> sourceIndex = new LinkedHashMap<>();

        for (var entry : index.entries()) {
            ObjectNode e = entries.addObject();
            ObjectNode atom = e.putObject("atom");
            atom.put("kind", entry.atom().kind().name());
            atom.put("id", entry.atom().id());
            if (entry.atom().field() != null) atom.put("field", entry.atom().field());

            ObjectNode source = e.putObject("source");
            source.put("blockType", entry.source().blockType());
            source.put("blockId", entry.source().blockId());
            if (entry.source().field() != null) source.put("field", entry.source().field());

            e.put("derivationRule", entry.derivationRule());

            sourceIndex.computeIfAbsent(entry.source().blockId(), k -> new LinkedHashSet<>())
                       .add(entry.atom().id());
        }

        ObjectNode si = root.putObject("sourceIndex");
        sourceIndex.forEach((blockId, ids) -> {
            ArrayNode arr = si.putArray(blockId);
            ids.forEach(arr::add);
        });

        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(root);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize provenance", e);
        }
    }

    public static ProvenanceIndex deserialize(String json) {
        try {
            var root = MAPPER.readTree(json);
            var index = new ProvenanceIndex();
            for (var entry : root.get("entries")) {
                var atomNode = entry.get("atom");
                var sourceNode = entry.get("source");
                var atom = new AtomAddress(
                    AtomAddress.Kind.valueOf(atomNode.get("kind").asText()),
                    atomNode.get("id").asText(),
                    atomNode.has("field") ? atomNode.get("field").asText() : null);
                var source = new SourceLocation(
                    sourceNode.get("blockType").asText(),
                    sourceNode.get("blockId").asText(),
                    sourceNode.has("field") ? sourceNode.get("field").asText() : null);
                index.record(atom, source, entry.get("derivationRule").asText());
            }
            return index;
        } catch (Exception e) {
            throw new RuntimeException("Failed to deserialize provenance", e);
        }
    }
}
```

- [ ] **Step 4: Run tests to verify they pass**

Run: `mvn test -pl generation-pipeline -Dtest=ProvenanceSerializerTest`

- [ ] **Step 5: Commit**

```bash
git add generation-pipeline/src/main/java/io/casehub/neocortex/generation/bioml/provenance/ProvenanceSerializer.java
git add generation-pipeline/src/test/java/io/casehub/neocortex/generation/bioml/provenance/ProvenanceSerializerTest.java
git commit -m "feat(#1551): add ProvenanceSerializer with JSON round-trip

Serializes ProvenanceIndex as provenance-v1 JSON with entries array and
bidirectional sourceIndex map. Supports round-trip deserialization.

Refs #1551"
```

### Task 4: System verification — compile Darwin and verify provenance

**Files:**
- No new files — uses existing Darwin BioML test fixture
- Modify: `generation-pipeline/src/test/java/io/casehub/neocortex/generation/bioml/BiomlCompilerProvenanceTest.java` (add integration test)

**Interfaces:**
- Consumes: `BiomlCompiler`, `ProvenanceSerializer`, Darwin BioML fixture
- Produces: None (verification only)
- Discovery: Not applicable

**Test cases:**
1. Full Darwin biography compile produces provenance for all memories, nodes, edges
2. Every stored memory has at least a text provenance entry
3. Every provenance entry references a valid BioML block ID from the document
4. Serialized provenance is valid JSON and round-trips correctly
5. Source index covers all BioML blocks that produce output

- [ ] **Step 1: Write integration test using Darwin fixture**

```java
    @Test
    void darwinCompileProducesComprehensiveProvenance() throws Exception {
        var doc = BiomlParser.parse(darwinBioml());
        var mindMap = new InMemoryMindMapStore();
        var memory = new InMemoryMemoryStore(PRINCIPAL);

        var result = BiomlCompiler.compile(doc, mindMap, memory, "test-tenant");
        var index = result.provenanceIndex();

        // Every compile should produce provenance
        assertFalse(index.isEmpty());

        // Every memory should have at least a text entry
        var memoryTextIds = index.entries().stream()
                .filter(e -> e.atom().kind() == AtomAddress.Kind.MEMORY_TEXT)
                .map(e -> e.atom().id())
                .collect(Collectors.toSet());
        assertEquals(result.memories(), memoryTextIds.size(),
                     "Every stored memory should have text provenance");

        // Every entry should reference a valid block ID
        var blockIds = collectBlockIds(doc);
        for (var entry : index.entries()) {
            assertTrue(blockIds.contains(entry.source().blockId()),
                       "Provenance references unknown block: " + entry.source().blockId());
        }

        // Serialization round-trip
        String json = ProvenanceSerializer.serialize(index);
        var restored = ProvenanceSerializer.deserialize(json);
        assertEquals(index.size(), restored.size());
    }
```

- [ ] **Step 2: Run test**

Run: `mvn test -pl generation-pipeline -Dtest=BiomlCompilerProvenanceTest#darwinCompileProducesComprehensiveProvenance`

- [ ] **Step 3: Fix any failures — ensure every compile path records provenance**

- [ ] **Step 4: Run full test suite to verify no regressions**

Run: `mvn test -pl generation-pipeline`
Expected: All tests pass

- [ ] **Step 5: Commit**

```bash
git add generation-pipeline/src/test/java/io/casehub/neocortex/generation/bioml/BiomlCompilerProvenanceTest.java
git commit -m "test(#1551): verify Darwin compile produces comprehensive provenance

Integration test: every stored memory has text provenance, every
provenance entry references a valid BioML block, serialization
round-trips correctly.

Refs #1551"
```

---

## References

- GitHub #1551 — Engram provenance index design
- GitHub #1513 — EngramSerializer edge provenance (subsumed)
- GitHub #1545 — BioML metamodel overhaul (canonical attributes + MemoryScope)
- GitHub #1412 — SchemaDiscoveryPhase convergence (provenance enables merge decisions)
- `generation-pipeline/.../BiomlCompiler.java` — compiler with 7 compile methods
- `memory-seeding/.../engram/EngramSerializer.java` — engram JSON serializer
- `memory-api/.../CaseMemoryStore.java:50` — `store()` returns memoryId
- `mindmap-api/.../MindMapStore.java:17` — `addNode()` returns nodeId
- `mindmap-api/.../MindMapStore.java:23` — `addEdge()` returns edgeId
- `generation-pipeline/.../MemoryScope.java` — hierarchical context carrier
