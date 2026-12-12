# casehub-neocortex — Consumer Guide

> Neural text inference, RAG integration, CBR memory, and agent memory for the casehub platform.

**GitHub:** [casehubio/neocortex](https://github.com/casehubio/neocortex)
**Tier:** Foundation

---

## Purpose

Five related capabilities in one repo:

**Neural Text Inference** — a standalone, general-purpose ONNX inference layer for JVM projects. Zero casehub domain dependencies. Shared with Hortora. Fills the gap LangChain4j leaves: NLI, classification, regression, SPLADE sparse embeddings, cross-encoder reranking, and raw tensor classification.

**RAG Integration** — casehub-specific LangChain4j RAG pipeline wiring. Tenancy-isolated Qdrant corpus storage, hybrid dense+sparse+BM25 search via configurable fusion (RRF, DBSF, CC). Exposes `EmbeddingIngestor` and `CaseRetriever` SPIs for use by engine case steps and the typed fact space. Pre-ingestion dedup gate, retrieval tracking, corrective RAG, cross-encoder reranking, and query expansion.

**CBR Memory** — case-based reasoning with typed feature-vector similarity search over prior cases. `CbrRecordStore` SPI with multiple backends (in-memory, JPA/PostgreSQL, Qdrant). Typed feature values (7 value types, 9 field types), weighted similarity scoring, plan adaptation, ensemble analysis, temporal decay, trust-weighted retrieval, hierarchical scoping, and outcome feedback loops.

**Agent Memory** — queryable, permission-aware, persistent agent memory. `CaseMemoryStore` SPI with multiple backends (in-memory, JPA/PostgreSQL, SQLite, Mem0, Graphiti). Salience-based ranking, confidence-aware retention, fire-and-forget emission via `MemoryEmitter`.

**Knowledge Pipeline** — external data source integration with SQLite-backed spatial cache, query subsumption, cross-source entity resolution, multi-session research orchestration, and entity promotion to MindMap. Fetches from `LocationPlatform` providers (connectors), caches with field-type TTLs, deduplicates across sources, and promotes user-selected entities to durable MindMap knowledge.

---

## Modules to Depend On

### Inference

| Module | artifactId | What you get |
|--------|-----------|-------------|
| `inference-api` | `casehub-neocortex-inference-api` | `InferenceModel` SPI, `InferenceInput` sealed interface (Text + Tensor variants), `MultiModalEmbedder` interface, `EmbeddingMode` enum — pure Java, zero deps |
| `inference-tasks` | `casehub-neocortex-inference-tasks` | `NliClassifier`, `TextClassifier`, `TensorClassifier`, `ScalarRegressor`, `CrossEncoderReranker` |
| `inference-splade` | `casehub-neocortex-inference-splade` | SPLADE sparse embeddings — `SparseEmbedder.embed()` returns `Map<Integer, Float>` |
| `inference-bge-m3` | `casehub-neocortex-inference-bge-m3` | `BgeM3Embedder` — dense + sparse + ColBERT from a single ONNX model run |
| `inference-quarkus` | `casehub-neocortex-inference-quarkus` | CDI wiring, `@InferenceModel` qualifier, Dev Services, `@QuarkusTest` support |
| `inference-inmem` | `casehub-neocortex-inference-inmem` | Deterministic `InferenceModel` stubs — no JNI, safe in all test contexts |

### RAG

| Module | artifactId | What you get |
|--------|-----------|-------------|
| `rag-api` | `casehub-neocortex-rag-api` | `EmbeddingIngestor`, `CaseRetriever`, `RetrievalTracker`, `RelevanceEvaluator`, `QueryExpander`, `QueryExtractionStrategy`, `RetrievalAnalyzer` SPIs; `CaseContextRetriever` (multi-corpus retrieval with dedup and per-corpus error isolation; strategy-driven overload accepts `QueryExtractionStrategy` for domain-specific case context → query extraction) — pure Java |
| `rag` | `casehub-neocortex-rag` | LangChain4j pipeline, Qdrant, three-leg hybrid search, `MatryoshkaEmbeddingModel`, `DenseQuantization`, `DedupEmbeddingIngestor`, `PayloadBoostCaseRetriever` |
| `rag-tika` | `casehub-neocortex-rag-tika` | Apache Tika document parser — extracts text + metadata from binary documents (PDF, DOCX) for RAG ingestion |
| `rag-crossencoder` | `casehub-neocortex-rag-crossencoder` | Corrective RAG quality-gating + cross-encoder reranking. Config-gated decorators |
| `rag-expansion` | `casehub-neocortex-rag-expansion` | Query expansion — HyDE, step-back, multi-query fan-out with RRF fusion. Config-gated decorator |
| `rag-tracking-core` | `casehub-neocortex-rag-tracking-core` | Framework-neutral retrieval tracking: `SqliteRetrievalTracker`, `TrackingCaseRetriever`, `RetentionScheduler` as plain classes — pure Java |
| `rag-tracking` | `casehub-neocortex-rag-tracking` | Quarkus wiring: SQLite-backed retrieval tracking with retention scheduling. Config-gated decorator |
| `rag-tracking-spring` | `casehub-neocortex-rag-tracking-spring` | Spring Boot wiring of the same: `SqliteRetrievalTracker` bean when `casehub.rag.tracking.sqlite.path` is set; with `casehub.rag.tracking.enabled=true`, every `CaseRetriever` bean is tracked (`RetrievalRecorded` as application events) and retention runs. Same properties as `rag-tracking` |
| `rag-testing` | `casehub-neocortex-rag-testing` | In-memory stubs: `EmbeddingIngestor`, `CaseRetriever`, `CursorStore`, `RetrievalTracker`, `RelevanceEvaluator` for `@QuarkusTest` |

### Fusion

| Module | artifactId | What you get |
|--------|-----------|-------------|
| `fusion-api` | `casehub-neocortex-fusion-api` | `FusionStrategy` enum, `ScoreFusion` utility (RRF + CC), `CamelCaseExpander` — pure Java, zero deps. Shared by RAG and CBR |

### Agent Memory

| Module | artifactId | What you get |
|--------|-----------|-------------|
| `memory-api` | `casehub-neocortex-memory-api` | `CaseMemoryStore`, `GraphCaseMemoryStore` SPIs, `DelegatingCaseMemoryStore` (forwarding base for decorators), `MemoryOrder` (CHRONOLOGICAL, RELEVANCE, SALIENCE), `MemoryInput` with confidence, `MemoryRetentionPolicy`, `MemoryScanRequest` — pure Java |
| `memory` | `casehub-neocortex-memory` | CDI wiring, `MemoryEmitter` fire-and-forget wrapper, `CaseEnrichmentDecorator`, `MemoryRetentionScheduler` |
| `memory-inmem` | `casehub-neocortex-memory-inmem` | In-memory volatile backend — test + ephemeral |
| `memory-jpa` | `casehub-neocortex-memory-jpa` | PostgreSQL + Flyway + FTS via `websearch_to_tsquery` |
| `memory-sqlite` | `casehub-neocortex-memory-sqlite` | SQLite + HikariCP WAL + FTS5 |
| `memory-mem0` | `casehub-neocortex-memory-mem0` | Mem0 REST adapter — vector embeddings + semantic search |
| `memory-graphiti` | `casehub-neocortex-memory-graphiti` | Graphiti REST adapter — temporal knowledge graph |
| `memory-spring` | `casehub-neocortex-memory-spring` | Spring Boot auto-configuration for memory core beans (enrichment, retention, CBR runtime) |
| `memory-spring-jpa` | `casehub-neocortex-memory-spring-jpa` | Spring Data JPA `CaseMemoryStore` — PostgreSQL + Flyway + FTS. Configure: `casehub.memory.jpa.fts.enabled` (default `true`), `casehub.memory.jpa.fts.language` (default `english`) |
| `memory-testing` | `casehub-neocortex-memory-testing` | Test stubs for memory SPIs |

### CBR Memory

| Module | artifactId | What you get |
|--------|-----------|-------------|
| `memory-api` | `casehub-neocortex-memory-api` | `CbrRecordStore` SPI, typed feature values, field schema, similarity specs, `CbrCbrPlanAdapter`, `CbrCbrPlanEnsembleAnalyzer`, `AgentTrustProvider`, `CbrRetrievalTracker`, `PersonalityTransitionSchema` — pure Java |
| `memory` | `casehub-neocortex-memory` | CBR CDI decorator chain — outcome weighting, trust-weighted retrieval, scope decay, temporal decay, trend enrichment, erasure notification. `CbrRetentionScheduler`, `TrustRetentionService`, `CbrOutcomeConsumer` |
| `memory-cbr-inmem` | `casehub-neocortex-memory-cbr-inmem` | In-memory CBR case store for tests |
| `memory-cbr-jpa` | `casehub-neocortex-memory-cbr-jpa` | JPA/PostgreSQL CBR store with JSONB features, plan traces, outcome tracking |
| `memory-qdrant` | `casehub-neocortex-memory-qdrant` | Qdrant vector store backend + multi-leg hybrid fusion + `CbrReconciliationService` |
| `memory-cbr-embedding` | `casehub-neocortex-memory-cbr-embedding` | `EmbeddingTextSimilarity` — LangChain4j `EmbeddingModel`-based semantic text similarity for CBR fields |
| `memory-cbr-crossencoder` | `casehub-neocortex-memory-cbr-crossencoder` | Cross-encoder reranking for CBR retrieval. Config-gated decorator |
| `memory-cbr-spring-jpa` | `casehub-neocortex-memory-cbr-spring-jpa` | Spring Data JPA `CbrRecordStore` — PostgreSQL + Flyway, shared filter matching via `CbrRecordFilterMatcher` |
| `memory-cbr-tracking` | `casehub-neocortex-memory-cbr-tracking` | SQLite-backed CBR retrieval tracking + plan adaptation tracking + ensemble tracking |

### Knowledge Model

| Module | artifactId | What you get |
|--------|-----------|-------------|
| `thing-api` | `casehub-neocortex-thing-api` | `Thing` interface — id, name, type, properties, traits, `is()`/`as()`. Zero deps. Consumer-facing module |
| `cognitive-api` | `casehub-neocortex-cognitive-api` | `Confidence` record, `ConfidenceOrigin` enum, `TemporalMark` sealed hierarchy — cross-cutting cognitive types. Zero deps |
| `mindmap-api` | `casehub-neocortex-mindmap-api` | `MindMapStore` SPI, `MindMapNode` (extends Thing with confidence, PAD, temporal bounds), `MindMapQuery`, `SubgraphTypes`, `SchemaField`, `NodeRef`, `EdgeTypeDefinition`, `ActivityVocabulary` |
| `mindmap` | `casehub-neocortex-mindmap` | CDI wiring, `ConfidenceDecayCdiDecorator` (use-dependent confidence decay), `DerivedEdgeDecorator`, `MindMapAnalyzer` graph analytics |
| `mindmap-inmem` | `casehub-neocortex-mindmap-inmem` | In-memory `MindMapStore` for tests |
| `mindmap-sqlite` | `casehub-neocortex-mindmap-sqlite` | SQLite + HikariCP WAL + FTS5 — production backend for single-node deployments |
| `mindmap-intelligence` | `casehub-neocortex-mindmap-intelligence` | `TypeRegistry`, trait interfaces (`Personable`, `Projectlike`, `Organisational`, `Eventlike`, `Locatable`, `Reviewable`, `Temporal`), `TraitRule` implementations, `MindMapExtractor` (parse/apply decomposition), `ConversationBridge` (principalId + confidence params), `CheckInService` (activity recording), `ActivityQueryService` (CRM queries), the consolidation phases, and model-backed goal recognition and decomposition (`casehub.mindmap.goals.llm.enabled`, default on; nothing without a session pipeline) |
| `mindmap-testing` | `casehub-neocortex-mindmap-testing` | `MindMapStoreContractTest` abstract base (72 tests) |

### Entity Tokenisation

| Module | artifactId | What you get |
|--------|-----------|-------------|
| `entity-token` | `casehub-neocortex-entity-token` | `EntityIdentity` (type-extensible identity record), `TokenFormat` (parse/emit/extractEntityIds for `{{entity_id:variant:surface_form}}` tokens), `SurfaceFormTrie` (Aho-Corasick scanner), `EntityTokeniser`, `EntityRenderer`, `EntityReferenceIndex` SPI — pure Java, zero deps |
| `entity-token-cdi` | `casehub-neocortex-entity-token-cdi` | CDI lifecycle: `EntityIdentityCache`, `SurfaceFormTrieManager` (also the `SurfaceFormTrieProvider` bean), `TokenisingEnrichmentStep` (rewrites memory text into entity tokens at store time — off as a bean unless `casehub.entity-token.enrichment.enabled=true`), `SqliteEntityReferenceIndex`, merge/erasure handlers. Without this module, mindmap-intelligence's `MindMapNameTrieProvider` supplies a trie of node names |
| `entity-token-seeding` | `casehub-neocortex-entity-token-seeding` | Bridge for apps using both entity-token-cdi and memory-seeding: `TokenisingBiographyPreprocessor` (strips `word[alias]` anchors during biography import, rebuilds the surface-form trie afterwards). Kept out of entity-token-cdi so its consumers do not need memory-seeding. |

### Knowledge Pipeline

| Module | artifactId | What you get |
|--------|-----------|-------------|
| `knowledge-pipeline-api` | `casehub-neocortex-knowledge-pipeline-api` | `KnowledgePipelineService` SPI (search + promote), `SpatialCacheStore` SPI, `EntityMatcher<T>` SPI, `SubsumptionRule` SPI, `TermNormalizer` SPI, `QueryClassifier` SPI, `ResearchSessionService` SPI, `KnowledgeQuery` sealed hierarchy (TextSearch, NearbySearch, CategorySearch), value types |
| `knowledge-pipeline` | `casehub-neocortex-knowledge-pipeline` | CDI-ready runtime — `KnowledgePipelineOrchestrator`, `SqliteSpatialCacheStore` (R*Tree), `InMemorySpatialCacheStore` (@Alternative), `SpatialSubsumptionRule`, `EntityResolutionEngine`, `PlaceMatcher`, `EntityPromoter`, `ResearchOrchestrator`, `CacheEvictionScheduler` (@Scheduled via `CacheEvictionTask`), `CacheDecayPolicy`, `KnowledgePipelineMetrics` (Micrometer), `KnowledgePipelineConfig` (@ConfigMapping `casehub.knowledge.*`), `KnowledgePipelineDefaultBeans` (CDI producers). Auto-discovers `LocationPlatform` providers via `Instance<LocationPlatform>`. |

### Cognitive Index

| Module | artifactId | What you get |
|--------|-----------|-------------|
| `cognitive-index` | `casehub-neocortex-cognitive-index` | `TemporalIndex` (cross-store chronological aggregation), `CognitiveProfile` (entity resolution + multi-agent comparison), `SocialComparison` (perspectival divergence metrics), `DomainActivation` (cross-domain DTW correlation + mood/experience context correlation), `CognitiveDefaultsRegistry` (YAML-driven per-agent config), `CognitiveProfileWatcher` (file-watch hot-reload for profiles + rules via `casehub.cognitive.profiles-dir` / `casehub.cognitive.rules-dir`) |
| `schema-generator` | `casehub-neocortex-schema-generator` | JSON Schema generation (Draft 2020-12) for cognitive types — sealed hierarchy `oneOf`, enum inlining, shorthand patterns, YAML output |

### Cognitive Runtime

| Module | artifactId | What you get |
|--------|-----------|-------------|
| `cognitive-runtime` | `casehub-neocortex-cognitive-runtime` | The briefed stream (see *Two kinds of character* below). `CognitiveCapability` SPI (composable cognitive functions), `CognitiveAvatar` (composition root — wires capabilities from YAML profile), `BriefingCapability` (three-layer evocative identity: identity/grounding/echo), `GoalCapability` (active goals → prompt), `TemporalCapability` (temporal awareness → prompt), `MemoryCapability` (recent memories → prompt), `EntityKnowledgeCapability` (entity resolution → prompt), `DispositionCapability` (personality weights → prompt), `BriefingPromptSection`, `ProfileDescriptorViewSource` (@DefaultBean — YAML-backed, no eidos dependency). Depends on cognitive-index + cognition-api; does NOT depend on cognition or caps-* |

### Cognition and CAPS

| Module | artifactId | What you get |
|--------|-----------|-------------|
| `cognition-api` | `casehub-neocortex-cognition-api` | Cognitive pipeline SPIs, orchestrator interfaces, appraisal types (`SecDimensions` incl. optional `self-agency` / `other-agency`), config records, prompt sections |
| `cognition` | `casehub-neocortex-cognition` | The emergent stream (see *Two kinds of character* below). `CognitionCore`, `CognitionCoreFactory`, `CognitivePipelineBuilder`, default beans for every config, strategy and orchestrator (`CognitionDefaultBeans`, `CognitionOrchestratorDefaults`) |
| `caps-api` | `casehub-neocortex-caps-api` | `CapsEngine` SPI (compare-and-set saves, `updateAndSave`), `WeightUpdateContext`, `TeachingSignals`, `CompetitionGroup` |
| `caps-engine` | `casehub-neocortex-caps-engine` | SQLite-backed `CapsEngine`, species topology, settler and learning rule |

### Two kinds of character: emergent and briefed

There are two kinds of character in neocortex. Pick one per agent and keep them apart.

| | Emergent | Briefed |
|---|---|---|
| Module | `cognition` — `CognitionCore`, `CognitivePipelineBuilder`, `CognitionCoreFactory` | `cognitive-runtime` — `CognitiveAvatar`, `BriefingCapability` |
| Where the character comes from | its memories, emotions and personality facets; it is never told who it is | a written brief (identity, grounding, echo) |
| Cognitive models | all of them, including emergent emotion: per-turn appraisal, mood, regulation and coping, CAPS-driven emotional reaction | goals, drives and motivation, memories, entity knowledge, temporal focus, consolidation and learning; no emergent emotion |
| What a prompt may hold | the character's name, description of its state, its personality facets, hard constraints | the brief (the one section that may instruct), and description of state everywhere else |
| Cost | a sub-model call per turn (appraisal) plus regulation, coping and CAPS state | no per-turn emotion call: the brief plus echo is good enough for day-to-day tasks (mentoring, coaching, a persona of a fictional or real person) |

In a briefed agent, reading goals, motivation, memories and what it has learned is by design; it leaves out emergent emotion because of its overhead and cost.

**The switch.** The emergent pipeline runs `CharacterSource.EMERGENT` by default. In that mode no author text that tells the character who it is reaches any prompt or sub-model prompt the module builds: the descriptor's `briefing`, its `voice` fields and its soft constraints are left out (archetype and templates are never rendered by this module). The name and hard constraints stay. A descriptor that carries a briefing is not an error: it is left out and logged once per agent at INFO. To keep the old behaviour, say so in one place:

```java
CognitivePipelineBuilder.create(mood, drives)
        .characterSource(CharacterSource.BRIEFED)   // briefing, voice and soft constraints reach the prompts as before
        ...
        .build();
```

With `CognitionCoreFactory` set `casehub.cognition.character-source=BRIEFED`. In BRIEFED mode the pipeline logs once at startup that it is running briefed. `core.systemPromptRenderer()` gives a `CognitiveSystemPromptRenderer` in the pipeline's mode; `new CognitiveSystemPromptRenderer(config)` is EMERGENT, `new CognitiveSystemPromptRenderer(config, CharacterSource.BRIEFED)` renders as before. `core.capabilityManifest()` (logged at build) has a `character-source` line saying which mode runs and an `emergent-lint` line with the lint policy.

**The lint.** `EmergentLint` (package `io.casehub.neocortex.cognition.character`) finds briefing and scripting where an emergent character must not have them. Each finding has the field path or prompt origin, the text, the rule, its kind (BRIEFING: tells the character who it is or how to behave; SCRIPTING: dictates lines, words or manner; INSTRUCTION: addresses the model or actor) and what the emergent pipeline does with it (IGNORED, NOT_RENDERED, REACHES_PROMPT, REACHES_SUB_MODEL, REPORT_ONLY). Three ways to run it:

1. *Inputs, before a run:* `EmergentLint.check(descriptors…)` and `EmergentLint.check(cognitiveDefaults)` report briefings, voice fields, archetypes, soft constraints, templates, goal or description text written as instructions, and scripting dressed as a hard constraint.
2. *Outputs, at run time:* in EMERGENT mode the pipeline checks the text a host can add — sections added through a section customizer, standing-context sources given to the appraisal, the inner-life channel context and extra sections. `CognitivePipelineBuilder.emergentLint(LintPolicy)` (or `casehub.cognition.emergent-lint`): `OFF`, `WARN` (each distinct finding logged once; the production default) or `FAIL` (rendering throws `EmergentLintException`; this repository's tests run at FAIL). Not applied in BRIEFED mode. Sub-model task prompts may instruct their sub-model ("Respond with JSON", "You are a goal formation analyst"); they are checked for briefing and scripting only.
3. *In your own build:* from a unit test, `EmergentLint.check(myDescriptors).assertClean()` and `EmergentLint.check(renderedPrompt, descriptor).assertClean()` (the descriptor turns on detection of six or more words copied from its briefing or voice). For seeded memories and biography text, `EmergentLint.checkSeedText(where, text)` reports "You always…", second-person imperatives and stage directions; seeded memories are legitimate emergent input, so these findings never fail `assertClean()`.

The patterns are a heuristic: they catch wording, not intent. A brief written entirely as third-person description ("Clara is warm and trusts everyone") or written as a memory ("I have always trusted everyone I meet") passes. Known false positives: a state description that starts a sentence with "You are the …" ("You are the last one awake"); "You never …" describing a learned habit; Markdown emphasis read as a stage direction in seeded text.

### Corpus

| Module | artifactId | What you get |
|--------|-----------|-------------|
| `corpus-api` | `casehub-neocortex-corpus-api` | `CorpusStore`, `CorpusReader`, `ChangeSource` SPIs — pure Java, zero deps |
| `corpus` | `casehub-neocortex-corpus` | Zip, flat filesystem, and composite implementations |
| `corpus-management-api` | `casehub-neocortex-corpus-management-api` | `CorpusCatalogue`, `CorpusEntryStore`, `CorpusSearch`, `CorpusManager` SPIs, `Annotation` — pure Java |
| `corpus-management` | `casehub-neocortex-corpus-management` | `@McpDomain("neocortex/corpus")` runtime — search, web capture, interventions, curation, annotations, research sessions, provenance |

---

## Key Abstractions

### InferenceModel / Task Adapters

`InferenceModel` SPI runs any ONNX model. `InferenceInput` is a sealed interface with two variants:
- `InferenceInput.Text` — tokenized text input (single text or text pair)
- `InferenceInput.Tensor` — raw named float tensors (bypasses tokenization)

Callers work through typed task adapters in `inference-tasks`, never raw tensors.

| Adapter | Input type | Model type | Use case |
|---------|-----------|-----------|----------|
| `NliClassifier` | Text pair | NLI | Hallucination detection — scores LLM output faithfulness against facts |
| `TextClassifier` | Text | Classification | Action risk classification in casehub-openclaw |
| `TensorClassifier` | Tensor | Classification | Multi-dimensional tensor classification with softmax + configurable labels. Used by strategy classifier (#76) |
| `ScalarRegressor` | Text pair | Regression | Epistemic domain confidence estimation in casehub-eidos |
| `CrossEncoderReranker` | Text pair | Cross-encoder | Precision-mode reranking — top-N from top-K candidates |

### SparseEmbedder (inference-splade)

`SparseEmbedder.embed(String text)` returns `Map<Integer, Float>` — sparse term weights after log-saturation (`log(1 + relu(weight))`) and threshold filtering. Output is suitable for direct Qdrant named vector space upsert. Forms the sparse leg of hybrid search.

### EmbeddingIngestor / CaseRetriever (rag-api)

`EmbeddingIngestor` — ingest pre-chunked text into vector store (embedding + storage). Tenancy-scoped via `CorpusRef` (tenant ID + corpus name).

`CaseRetriever` — retrieval entry point for case steps and the fact space. `retrieve(query, CorpusRef)` returns `List<RetrievedChunk>`. Hybrid search: dense + sparse + BM25 fused via configurable `FusionStrategy`.

### Pre-Ingestion Dedup Gate (rag)

`DedupEmbeddingIngestor` — CDI Decorator (Priority 50) on `EmbeddingIngestor`. Before indexing, embeds each chunk and queries Qdrant for existing near-duplicates via cosine similarity. Chunks exceeding the threshold (default 0.95) are skipped. Config: `casehub.rag.ingestion.dedup.enabled` (default `true`), `casehub.rag.ingestion.dedup.threshold` (default `0.95`).

### RetrievalQuery and Per-Query Weight Multipliers (rag-api)

`RetrievalQuery` carries `text`, optional `expandedText` (from query expansion), and `weightMultipliers` — a `Map<String, Double>` of per-leg weight overrides for this specific query. `searchText()` returns `expandedText` when present, `text` otherwise. Dense leg uses `searchText()`; sparse and BM25 legs use `text()`.

Convenience: `withBm25Boost(double)` sets the BM25 multiplier, `withWeightMultiplier(leg, multiplier)` sets any leg. `HybridCaseRetriever.effectiveWeight()` combines global `FusionWeightsConfig` with per-query multipliers.

### MatryoshkaEmbeddingModel (rag)

Truncating `EmbeddingModel` decorator. Takes a delegate model and `targetDimension`, truncates to the first N dimensions and L2-renormalizes. Config-driven: active when `casehub.rag.matryoshka.dimension` is set. `dimension()` returns the truncated size, flowing transparently to `ensureCollection()`.

### Configurable Fusion Strategy (fusion-api, rag)

`FusionStrategy` enum — `RRF` (Reciprocal Rank Fusion), `DBSF` (Distribution-Based Score Fusion), `CC` (Convex Combination). `ScoreFusion` utility implements RRF and CC algorithms with `ScoredLeg`/`FusedResult` records. Config: `casehub.rag.retrieval.fusion-strategy` (default `RRF`).

`FusionWeightsConfig` — unified per-leg weight configuration replacing the former `CcWeightsConfig`. Covers `dense`, `sparse`, `bm25`, and `quality` weights (default 1.0 each). CC uses these directly; weighted RRF auto-falls back to client-side when weights are non-equal. `PayloadBoostCaseRetriever` (Decorator Priority 60) applies the quality weight as post-fusion rescore for RRF/DBSF (CC integrates quality as a fusion leg natively).

### RelevanceEvaluator / ColBERT Relevance (rag-api, rag-crossencoder)

`RelevanceEvaluator` SPI — `evaluateChunks(query, chunks)` returns `List<ScoredGrade>` mapping each chunk to a `RelevanceGrade` (CORRECT, AMBIGUOUS, INCORRECT) with a score.

Two implementations:
- `CrossEncoderRelevanceEvaluator` in `rag-crossencoder` — uses ONNX cross-encoder model
- `ColBertRelevanceEvaluator` in `rag-api` — pure Java score-threshold mapper reading `relevanceScore` from chunks. `calibrate()` factory derives thresholds from sample score distributions at configurable percentiles

### RetrievalAnalyzer (rag-api)

Static utility for analytics over retrieval tracking data. Pure computation — no I/O:

- **Document-level:** `documentStats()` — retrieval count, average score, outcome distribution per document
- **Query-level:** `lowRelevanceQueries()`, `zeroHitQueries()`, `queryFrequency()`
- **Quality signals:** `qualitySignals()` — identifies underperforming documents via configurable thresholds
- **Correlation:** `correlationGraph()` — bipartite query-to-document graph with `EdgeStats` (co-occurrence, average score, outcome distribution). `queryClusters()` — single-linkage Jaccard clustering (MinHash LSH for n > 50 queries, brute-force below). `documentImpact()` — centrality ranking with outcome aggregation

### MultiModalEmbedder / BgeM3 (inference-api, inference-bge-m3)

`MultiModalEmbedder` interface produces all three embedding modes (dense, sparse, ColBERT) from a single model. `embed(String text)`, `embed(Map<EmbeddingMode, String>)`, and `embedSeparate(Map<EmbeddingMode, String>)` for per-leg embedding with different texts. `BgeM3Embedder` implements this for BGE-M3 ONNX models. `SeparateModelEmbedder` in `rag/` bridges LangChain4j `EmbeddingModel` + optional `SparseEmbedder` into the same contract — `@DefaultBean` displaced by BgeM3 when configured.

### CaseMemoryStore (memory-api)

Queryable, permission-aware, persistent memory. Key operations:
- `store(MemoryInput)` — store with optional `Confidence` field (origin + value [0.0-1.0])
- `query(MemoryQuery)` — retrieve with `MemoryOrder` ranking (CHRONOLOGICAL, RELEVANCE, SALIENCE)
- `erase(EraseRequest)`, `eraseEntity()`, `eraseById()`, `eraseEntityAcrossTenants()` — GDPR-compliant deletion
- `scan(MemoryScanRequest)` — paginated admin scan. Ordered by memory id (insertion order) with a stable cursor; `Order.OLDEST_FIRST` by default, `Order.NEWEST_FIRST` when you want the most recent memories. A non-null `callerPrincipalId` filters by the same visibility rule as `query`; to keep only one agent's own memories, also check `Memory.principalId()` or `subject()`
- `purge(MemoryRetentionPolicy)` — confidence-based retention purge
- `discoverTenants()` — cross-tenant admin operation
- `supersede(memoryId, supersedingMemoryId, reason, tenantId)`, `reinstate(memoryId, tenantId)`, `getSupersessionStatus(memoryId, tenantId)` (`MemorySupersessionStatus`), `findSupersededMemories(domain, tenantId)` — capability `MemoryCapability.SUPERSESSION`, the same shape as the CBR store's lifecycle API. A superseded memory keeps its id, text, attributes, affect and created time; default `query` and `scan` leave it out, `MemoryQuery.withIncludeSuperseded(true)` / `MemoryScanRequest.withIncludeSuperseded(true)` return it (principal visibility unchanged); `reinstate` restores it unchanged; every erase removes superseded memories too. Declared by memory-inmem (store clock), memory-sqlite, memory-jpa and memory-spring-jpa (JVM clock, not the database clock); not by memory-mem0 or memory-graphiti, where the defaults throw `MemoryCapabilityException` — check `capabilities()` first. The memory module's `SupersessionNotificationCaseMemoryStore` decorator fires `MemorySuperseded` / `MemoryReinstated`. SQLite and JPA hosts pick up the new columns through the module's Flyway migration (V4).

`MemoryOrder.SALIENCE` — recency x confidence query-time scoring. Non-semantic adapters compute salience from `createdAt` and `confidence`; semantic adapters fall back to RELEVANCE.

`MemoryRetentionScheduler` — scheduled confidence-based purge across discovered tenants. Config-driven: `casehub.memory.retention.enabled`, `casehub.memory.retention.min-confidence`, `casehub.memory.retention.max-age-days`.

### CbrRecordStore (memory-api)

Structured feature-vector similarity search over past cases. Open `CbrRecord` type hierarchy with `recordType()` discriminator: `CbrGuidanceRecord` (with optional `features` and structured `CbrCbrGuidanceStep` list), `CbrFeatureRecord`, `CbrPlanRecord`.

**Typed feature values:** `FeatureValue` sealed interface with seven value types: `StringVal`, `NumberVal`, `RangeVal`, `StringListVal`, `NumberListVal`, `StructVal`, `StructListVal`. Booleans coerced via `FeatureValue.of(Object)`.

**Feature field schema:** `FeatureField` sealed interface with nine permits: `Categorical`, `Numeric`, `Text` (with `semantic` flag), `CategoricalList`, `NumericList`, `NestedObject`, `ObjectList`, `TimeSeries`, `DiscreteSequence`.

**Similarity scoring:** `CbrSimilarityScorer` — pure-Java weighted composite scoring with three-level precedence: caller override, field `SimilaritySpec`, type default. `SimilaritySpec` sealed interface: `CategoricalTable`, `GaussianDecay`, `StepDecay`, `ExponentialDecay`, `DtwSpec`, `EditDistanceSpec`.

**Cross-type retrieval:** `CaseTypeScope` sealed interface — `Specific(caseType)` for single-type queries, `AllInDomain()` for cross-type. `CbrQuery.crossType(tenantId, domain, scope, features, topK)` factory. Results carry `CbrMatch.caseType()` for type identification. Qdrant backend fans out across all collections matching the prefix.

**Retrieval modes:** `CbrQuery.RetrievalMode` — `FEATURE_ONLY`, `SEMANTIC_ONLY`, `HYBRID`. `FusionStrategy` from `fusion-api` for result merging.

**Hierarchical scoping:** `CbrQuery.scope` (required `Path`) for hierarchical visibility. `ScopeDecay` sealed interface (Exponential, Linear, Step) for scope-distance score decay.

**Temporal decay:** `TemporalDecay` sealed interface (HalfLife, Linear, Step) for smooth recency decay applied post-scoring.

**Filters:** `CbrFilter` sealed interface — `Contains`, `ContainsAll`, `ContainsAny`, `NotContains`, `NotContainsAny`, `ContainsRange`, `HasMatch`, `AllOf`.

**Supersession:** `supersede(caseId, tenantId, supersedingCaseId, reason)` and `reinstate(caseId, tenantId)`. `getSupersessionStatus()` and `findSupersededCases()` for audit.

**Outcome feedback:** `recordOutcome(CbrOutcome)` — CBR Revise feedback loop with EMA confidence adjustment.

**Retrieval feedback:** `CbrRetrievalTracker.feedback(traceId, List<CbrRetrievalFeedback>)` — per-result relevance signals with `CbrFeedbackOutcome` (RELEVANT, NOT_RELEVANT, PARTIALLY_RELEVANT, HIGHLY_RELEVANT, OUTDATED). Independent of rag-api's `RetrievalOutcome`.

**Retention:** `purge(CbrRetentionPolicy)` — age + count + trust-based purge. `CbrRetentionScheduler` for scheduled purging. `TrustRetentionService` — evaluates agent trust trajectories via `AgentTrustProvider` and purges cases below `minCurrentTrust`.

**Scan:** `scan(CbrScanRequest)` — paginated scan with tenant/domain/caseType filtering. Returns `List<CbrRecordSummary>` (caseId, entityId, caseType, producerAgentId, trustScore, storedAt).

### CbrPlanAdapter / CbrPlanEnsembleAnalyzer (memory-api)

`CbrCbrPlanAdapter` SPI — transforms retrieved plans for new case contexts. `adapt(caseType, CbrMatch<PlanCbrRecord>, features)` returns `AdaptedPlan` with `AdaptedStep` entries tagged by `AdaptationAction` (RETAINED, SUBSTITUTED, BOOSTED, SUPPRESSED, ADDED, REMOVED). `CbrPlanStep` records audit data with optional `variantId`.

`CbrCbrPlanEnsembleAnalyzer` SPI — cross-plan structural analysis. After per-plan adaptation, examines multiple adapted plans for consensus/divergence and synthesizes an `EnsemblePlan`. `StepConsensus` classifies agreement as UNANIMOUS, CONSENSUS, CONTESTED, MINORITY, or UNIQUE.

### Trust-Weighted Retrieval (memory)

`TrustWeightedCbrRecordStore` (Decorator Priority 60) — modulates retrieval scores by source trust authority + optional trust trajectory via `AgentTrustProvider` SPI. `TrustWeightingFunction` SPI for pluggable score modulation. Default: linear interpolation `score*(1-alpha+alpha*trustScore)` with declining trajectory penalty.

Config-gated: `casehub.cbr.trust-weighting.enabled`, `casehub.cbr.trust-weighting.influence` (default 0.3).

### PersonalityTransitionSchema (memory-api)

Built-in CBR schema for personality evolution memory. Records when an agent's cognitive function profile shifts (e.g. dominant Ti to Fe after JPAF reflection). Case type: `personality-transition`. Features: `agent_id`, `old_dominant`, `new_dominant`, `old_auxiliary`, `new_auxiliary`, `trigger_type`, `outcome`.

### Corpus Ingestion Bridge (rag)

Config-driven bridge that populates a RAG corpus from external sources. `CorpusIngestionService` orchestrates both event-driven ingestion (directory-watcher for filesystem corpora) and scheduled polling (for ZIP-based corpora). `MetadataExtractor` SPI extracts body + metadata from document content. `CursorStore` SPI provides pluggable cursor persistence for incremental polling.

### Web Capture Pipeline (corpus-management)

Corpus-first web content acquisition via `@McpDomain("neocortex/corpus")` MCP tools. Uses the connectors `WebPlatform` SPI for fetch, parse, and image operations.

**webCapture** — fetch a URL into the corpus with dedup and TTL:

1. Agent calls `webCapture(corpusId, url, html, ttlDays, artifactRef)`
2. If a fresh entry exists for the URL (within TTL), returns cached result — no re-parse, no re-fetch
3. On miss: parses HTML to positional markdown, extracts and describes images, stores as a `web-cache` corpus entry
4. Images become separate `web-cache-image` entries with `derived-from` relationships to the page entry

Provide pre-rendered HTML (from Playwright `page.content()`) for JavaScript-heavy pages. Pass `html = null` to let the Java HttpClient fetch directly — works for static pages.

**Intervention workflow** — human-in-the-loop for pages requiring authentication:

1. Agent detects login wall, CAPTCHA, or paywall in fetched content
2. Agent calls `requestIntervention(corpusId, url, reason, screenshotRef)` → returns intervention ID
3. Agent presents the URL and reason to the human
4. Human resolves the challenge in their browser (Playwright MCP)
5. Human's browser cookies transfer to Java HttpClient via `WebPlatform.SessionTransfer`
6. Agent calls `resolveIntervention(corpusId, interventionId, resolvedHtml, ttlDays, artifactRef)`
7. Resolved content is parsed and stored through the normal capture pipeline

Interventions expire after a configurable timeout (default 10 minutes). Expired or unknown IDs return an error result with a non-null `error` field.

Resolution requires nonblank post-resolution HTML. Capture failures leave the request pending for retry; successful capture forwards the HTML to `WebPlatform` and removes the request. Screenshot references are retained by the `CorpusApiBean` instance while pending, so reuse the same facade throughout the intervention lifecycle.

**TTL curation** — `WebCacheCurationService.purgeExpired()` removes entries past their TTL. Entries recently accessed via retrieval are renewed (not purged). Default TTL is 30 days; override per-capture via `ttlDays`.

### Inline Entity Tokenisation (entity-token)

Inline token format `{{entity_id:variant:surface_form}}` replaces literal names in stored text. Tokens are embedded at write time and resolved at read time.

**TokenFormat** — parse, emit, and extract entity IDs from tokenised text:
- `TokenFormat.parse(text)` → `List<ParsedToken>` with entity ID, variant, surface form, and offsets
- `TokenFormat.extractEntityIds(text)` → `Set<String>` of all entity IDs in the text
- `TokenFormat.emit(entityId, variant, surfaceForm)` → `"{{entity_id:variant:surface_form}}"`
- `TokenFormat.stripTokens(text)` → plain text with tokens replaced by their surface forms

**EntityTokeniser** — scans text against a `SurfaceFormTrie` (Aho-Corasick) and replaces matching names with inline tokens. Longest match wins for overlapping forms.

**EntityRenderer** — resolves tokens to current canonical names using entity identity records. `RenderMode.CANONICAL` uses the variant-resolved name; `RenderMode.SURFACE` uses the original surface form.

**EntityIdentity** — type-extensible entity record with canonical name parts, pronouns, preferred forms, and aliases. `surfaceForms()` produces the surface form lookup entries for the trie.

### Thing — The Universal Entity Base (thing-api)

Every entity in the knowledge graph is a `Thing`. The interface provides identity, properties, traits, and a dynamic type system with `instanceof`-style checking and typed property access via JDK Proxy.

```java
Thing entity = store.getNode(nodeId, tenantId);
entity.id();               // unique identifier
entity.name();             // "Emily"
entity.type();             // "person" — derived from subgraph membership
entity.properties();       // {role: "mum", email: "emily@example.com"}
entity.traits();           // {"Personable"}
entity.is("person");       // true — creation type
entity.is("Personable");   // true — trait type
entity.is("project");      // false — neither
```

`thing-api` has zero dependencies. App builders depend on `thing-api` for entity access without pulling in MindMap internals. `MindMapNode extends Thing` — any MindMapNode can be used wherever a Thing is expected.

### is() / as() — Dynamic Type Checking and Typed Access (thing-api)

`is()` checks both the entity's creation type (from subgraph membership) and its trait set. `as()` creates a JDK Proxy that maps interface method names to `property(methodName)` calls:

```java
if (emily.is("Personable")) {
    Personable p = emily.as(Personable.class);
    p.role();     // Optional.of("mum")
    p.email();    // Optional.of("emily@example.com")
    p.birthday(); // Optional.empty() — not set yet
}
```

Return types are coerced automatically:

| Return type | Behaviour |
|-------------|----------|
| `Optional<String>` | `Optional.ofNullable(property value)` |
| `String` | value or `null` |
| `int`, `long`, `double`, `boolean` | parsed, or type default (0, 0L, 0.0, false) |
| `Integer`, `Long`, `Double`, `Boolean` | parsed, or `null` |

### Custom Trait Interfaces (thing-api)

`as()` works with any interface — no platform dependency required. Method names map to property keys:

```java
interface PartyGuest {
    Optional<String> dietary();
    Optional<String> rsvpStatus();
}

PartyGuest guest = john.as(PartyGuest.class);
guest.dietary();    // Optional.of("nut allergy")
guest.rsvpStatus(); // Optional.empty()
```

The platform provides `Personable`, `Projectlike`, `Organisational`, `Eventlike`, `Locatable`, `Reviewable`, and `Temporal` in `mindmap-intelligence`. These are conveniences — consumers define domain-specific traits the same way.

**Convention:** trait names are PascalCase (matching Java interface simple names). Type names are lowercase. Traits come from code; types come from data.

### Types and SubgraphTypes (mindmap-api)

Entity types are dynamic strings, not a fixed enum. A node's type comes from its subgraph membership — a node in a "person" subgraph has type `"person"`.

Well-known types are constants in `SubgraphTypes`:

| Constant | Value |
|----------|-------|
| `PERSON` | `"person"` |
| `PROJECT` | `"project"` |
| `RESEARCH_AREA` | `"research-area"` |
| `ORGANISATION` | `"organisation"` |
| `CONCEPT` | `"concept"` |
| `GENERAL` | `"general"` |
| `TYPE_SYSTEM` | `"type-system"` |
| `ACTIVITY` | `"activity"` |
| `PLACE` | `"place"` |

The LLM can discover new types at runtime without recompilation:

```java
// Well-known type
store.createSubgraph(new SubgraphInput("People", SubgraphTypes.PERSON, null), tenant);

// LLM-discovered type — works identically
store.createSubgraph(new SubgraphInput("Emily's Party", "birthday-party", null), tenant);
```

Type strings are lowercase-normalized in `SubgraphInput`'s constructor — `"Person"`, `"PERSON"`, and `"person"` all resolve to `"person"`.

### TypeRegistry (mindmap-intelligence)

Types are first-class data stored as nodes in a `TYPE_SYSTEM` subgraph. `TypeRegistry` mediates type operations:

```java
@Inject TypeRegistry registry;

registry.typeExists("person", tenant);          // true — core type
registry.javaClass("person", tenant);           // Optional.of(Personable.class)

registry.registerType("birthday-party", "general", tenant);
registry.subtypesOf("general", tenant);         // [..., "birthday-party"]
registry.javaClass("birthday-party", tenant);   // Optional.empty() — no Java interface yet

Map<String, SchemaField> schema = registry.schemaFor("person", tenant);
// {birthday: SchemaField(name=birthday, type=string, required=false),
//  role:     SchemaField(name=role, type=string, required=false), ...}
```

Core types derive their schema from Java trait interfaces via reflection. Dynamic types start with no schema — as the LLM discovers consistent property patterns, schema can be added to the type node. Schema validation is advisory — it documents expectations but doesn't reject novel properties.

The type hierarchy is graph-native. `subtype-of` edges between type nodes. Hierarchy queries are graph traversal. Adding a type is adding a node.

### MindMapNode — Cognitive Extension of Thing (mindmap-api)

`MindMapNode extends Thing`, adding cognitive features for reasoning:

| Field | Purpose |
|-------|---------|
| `confidence()` | Epistemic certainty — `Confidence(origin, value, decayReference)` with `ConfidenceOrigin` (STATED/INFERRED/SPECULATED/UNKNOWN) |
| `pleasure()`, `arousal()`, `dominance()` | PAD emotional dimensions — how the agent feels about this entity |
| `validFrom()`, `validUntil()` | Temporal validity — when this knowledge applies |
| `provenance()` | Where this knowledge came from |
| `refs()` | External references via `NodeRef(scheme, id, qualifier)` |
| `principalId()`, `sharedWith()` | Visibility controls — who can see this node |

Consumers who only need entity access depend on `thing-api`. The cognitive machinery lives in `mindmap-api` and is relevant when building reasoning or agent subsystems.

### Subject Bridge — Cross-Store Entity References (memory-api)

`Subject(String type, String id)` references a Thing by convention. Same type string, same id — no code dependency between modules:

```java
Subject ref = Subject.of("person", emilyId);

Thing resolved = store.getNode(ref.id(), tenantId);
assert resolved.type().equals(ref.type()); // both "person"
```

Memories stored via `CaseMemoryStore` can reference MindMap entities through `Subject` without coupling `memory-api` to `mindmap-api`. The Subject type is lowercase-normalized to match `SubgraphInput`'s convention.

### Knowledge Lifecycle

Knowledge evolves through phases — from raw conversation to structured, retrievable entities:

```
Notes ──→ Entities ──→ Traits ──→ Types
(prose)   (extracted)   (discovered) (named)
```

| Phase | What happens | Speed |
|-------|-------------|-------|
| **Notes** | Conversation captured as "general" nodes with freeform properties | Real-time (during conversation) |
| **Extraction** | Entities identified, typed, and connected with edges | Near-time (after conversation) |
| **Trait discovery** | `TraitRule` implementations evaluate nodes — matching properties/edges assign traits | Near-time |
| **Type registration** | Recurring entity patterns registered as named types via `TypeRegistry` | Background |

In production, the `ConversationBridge` handles real-time capture (creating initial "general" nodes), and the `ConsolidationScheduler` runs near-time and background phases automatically: access-frequency tracking, experience graduation, merge detection, community summaries, goal maintenance and curiosity refresh, among others (see the contributor guide's consolidation pipeline).

**The promotion path:** when a dynamic type crystallises — stable schema, frequently queried, consistent properties — a developer creates a Java trait interface for it. The type node gains a `java-class` property, and consumers get typed access via `as()`.

### CognitiveProfile — Entity Resolution and Multi-Agent Comparison (cognitive-index)

`CognitiveProfile` resolves a unified `EntityKnowledge` record for a single entity across MindMap + Memory stores. Configurable domain set, edge inclusion, memory limit.

**Single-entity resolution:**

```java
@Inject CognitiveProfile profile;

// Shared view (no perspective)
var query = CognitiveProfileQuery.byId(nodeId, tenantId);
Optional<EntityKnowledge> ek = profile.resolve(query);

// Perspectival view — applies agent's overlay before trajectory computation
var query = CognitiveProfileQuery.byId(nodeId, tenantId)
    .withAsSeenBy(PrincipalId.agent("alice"));
Optional<EntityKnowledge> ek = profile.resolve(query);
// ek.get().perceiver() == alice
// ek.get().node().pleasure() reflects alice's overlay PAD
// ek.get().trajectory() computed from alice's principal-scoped affect memories
```

When `asSeenBy` is set, perspective is applied before any derived computation — the overlay merges onto the shared node before trajectory analysis, and memory queries are scoped to the requesting agent via `withCallerPrincipalId`.

**Multi-agent comparison:**

```java
Map<PrincipalId, EntityKnowledge> views = profile.compare(
    CognitiveProfileQuery.byId(nodeId, tenantId),
    Set.of(PrincipalId.agent("alice"), PrincipalId.agent("bob")));
// Single overlay scan for all agents — each gets perspectival node + scoped memories
```

### SocialComparison — Perspectival Divergence Metrics (cognitive-index)

Pure static utility for computing divergence between agents' perspectives on the same entity. Takes the output of `CognitiveProfile.compare()`:

```java
Map<PrincipalId, EntityKnowledge> views = profile.compare(query, agents);
PerspectivalComparison result = SocialComparison.compare(views);

// PAD distance matrix — pairwise Euclidean distances
double dist = result.distances().distance(alice, bob);

// Per-dimension signed differences
double pleasureDiff = result.dimensionDifferences()
    .get(PadDimension.PLEASURE).difference(alice, bob);

// Trajectory alignment — 3D slope vector cosine similarity
TrendAgreement agreement = result.trajectoryAlignment()
    .agreements().get(AgentPair.of(alice, bob));
// ALIGNED, DIVERGENT, MIXED, or INSUFFICIENT
```

Agents with any null PAD dimension are excluded from distance/difference computations and listed in `unassessedAgents`. Trajectory alignment is computed independently — agents with trajectory data but null PAD still participate.

### DomainActivation — Cross-Domain Correlation (cognitive-index)

CDI bean for correlating affect signals across life domains (subgraphs). Uses Dynamic Time Warping on time-bucketed 3D PAD time series to detect cross-domain emotional patterns. Optionally correlates agent mood and experience events against per-subgraph affect trajectories.

```java
@Inject DomainActivation domainActivation;

// Affect-only correlation (existing)
var query = DomainActivationQuery.between(
    PrincipalId.agent("alice"), tenantId, workSubgraphId, familySubgraphId)
    .withFrom(windowStart)
    .withTo(windowEnd)
    .withBucketDuration(Duration.ofHours(24));

Optional<DomainActivationResult> result = domainActivation.correlate(query);
// result.get().correlations() — pairwise DTW similarity per DomainPair
// result.get().domains() — per-subgraph DomainSignal (trajectory, entity/memory counts)

// With mood + experience context correlation (opt-in)
var contextQuery = DomainActivationQuery.between(
    PrincipalId.agent("alice"), tenantId, workSubgraphId, familySubgraphId)
    .withFrom(windowStart).withTo(windowEnd)
    .withContextDomains(Set.of(MoodEvents.DOMAIN, ExperienceEvents.DOMAIN))
    .withEventWindow(Duration.ofDays(1));

Optional<DomainActivationResult> contextResult = domainActivation.correlate(contextQuery);
// contextResult.get().contextCorrelations() — mood ↔ affect DTW per subgraph (with pValue)
// contextResult.get().eventImpacts() — experience → affect Δ(PAD) per subgraph per event type
```

Privacy by construction — `PrincipalId` is required and non-nullable. Only the specified agent's affect memories are queried. Returns `Optional.empty()` when any subgraph has zero entities or zero affect memories. Context correlations degrade gracefully — empty maps when no mood/experience data exists.

### Hosting the Cognitive Pipeline (cognition)

`CognitionCore` runs one cognitive step per agent per `tick`. The current model, mechanism by mechanism, with what is a design choice: `docs/research/2026-11-28-cognitive-model-rationale.md`. Nothing has been validated with a model in the loop.

**Building a core.** With a CBR store, a memory store and a MindMap store on the classpath, `CognitionCoreFactory` builds a complete pipeline from default beans: `CognitionDefaultBeans` for configs and strategies, `CognitionOrchestratorDefaults` for every orchestrator. Your own producers take precedence. If you build your own drive orchestrator, inject the `CuriosityDrive` bean rather than constructing one, so the curiosity prompt section and the search budget read the instance that is evaluated. The factory has a default `CapsEngine` (`VolatileCapsEngine`, in-process; produce your own, e.g. a SQLite one, to persist it), so the CAPS regulation cascade and CAPS learning from regulation run without host wiring; with the builder, pass one with `capsEngine(...)`. An agent's CAPS state is initialised from its disposition and derived coping defaults on its first tick when the engine has none. `capabilityManifest()` reports each subsystem as enabled and wired, or not; a capability that is opt-in (proactive regulation) reads `off` until the host opts in.

**The tick contract.**

```java
core.tick(agentId, tenantId, descriptor, subjectResolver,
          observation,      // what the agent just perceived
          targetAgentId,    // who the exchange was with, or null
          regulationContext);
```

- Appraisal, prospect emotions, habituation, regulation, coping and theory-of-mind inference act only on a tick that carries an `observation`. A tick without one appraises, regulates and infers nothing; the last appraisal stays visible in the prompt.
- Pass `targetAgentId` so the agent forms an impression of the person it dealt with. The impression is inferred from the agent's own appraisal of the exchange — weak, egocentric evidence.
- When an agent sees another act, call `CognitionObservationBuilder.observeCharacterState(characterId, behavior, threat)`. That is the only source of observed evidence about another person, for theory of mind and for the regulation cascade's reading of others, and an observed reading is never overwritten by the tick's impression.

**Prompts with several agents.** Use `promptSections(agentId, tenantId)`. Each agent's tick state is kept separately; the no-argument `promptSections()` and the other no-argument accessors answer for whichever agent ticked last.

**Time.** The pipeline reads time only from a `java.time.Clock`. `CognitivePipelineBuilder.clock(clock)` puts everything the builder and core construct on it; `CognitionCoreFactory` uses the application's `Clock` bean (`CognitionDefaultBeans` supplies a system-UTC `@DefaultBean`, so producing your own moves the whole CDI pipeline). Orchestrators you build yourself take a clock through a constructor overload or `setClock` (`MoodOrchestrator(config, clock)`, `UserModelOrchestrator(..., clock)`, `AffiliationDrive(..., clock)`, `NarrativeOrchestrator(memory, clock)`, `InnerLifeOrchestrator(..., clock)`, `InMemoryMemoryStore(principal, clock)`, `IdleTracker(clock)`). Two pipelines on clocks that start at the same instant and advance alike end every tick in the same state, so a run can be replayed or run on a simulated clock. For a run that replays byte for byte, ids included, give the stores the same clock and a counted id source as well (`InMemoryMindMapStore(clock, ids)`, `InMemoryMemoryStore(principal, clock, ids)`, `InMemoryCbrRecordStore(clock, ids)`, `CognitivePipelineBuilder.idSource(ids)`; see "Saving, restoring and forking a world" below). Without them the stores keep their production behaviour: random UUIDs, `MonotonicId` memory ids, and the MindMap and CBR stores' times from the system clock.

**Mood.** When appraisal is live, the exchange has already moved mood, so the separate post-turn mood appraisal does not run. An explicit mood signal from the host still applies.

**CAPS state.** `CapsEngine.saveState` is a compare-and-set on the state's generation and throws `StaleCapsStateException` if another writer saved since you loaded. Use `updateAndSave(tenantId, agentId, state -> ...)` to apply a change atomically.

**Biography seeding** no longer trains CAPS. A seeded agent starts from disposition-only weights; seeding initialises CAPS state only when the agent has none and never overwrites learned state.

**Disposition vocabulary.** Disposition axes are canonicalised before use. Legacy values (`autonomy: low/high`, `cooperative`, `calculated`, `cautious`) still work; unknown terms are logged once and treated as neutral, so check the log for typos.

**Switches.** Dissonance detection and belief revision run by default when a session pipeline exists; turn them off with `casehub.cognition.dissonance.enabled=false` and `casehub.cognition.belief-revision.enabled=false`. The inner-life orchestrator returns speech for the host to deliver; `tick()` does not call it.

**Prompt framing.** Every built-in section states what is the case for the character; none tells the actor or the model what to do. If you add your own `CognitionPromptRenderer`, keep to the same rule; `io.casehub.neocortex.cognition.prompt.PromptFraming.instructionsIn(text)` returns the instruction forms it finds (empty when the text only describes), and wrapped sections without a preface of their own are introduced as "This is part of your present state:".

The `cognitive-runtime` capability sections are held to the same rule and guarded by `PromptFramingGuardTest`, which renders every capability and scans the module's string literals with a test-scope copy of `PromptFraming`'s patterns. The persona briefings in `cognitive-profiles/` are your content: if you write your own, describe the character there too; the shipped ones still instruct in their grounding and echo layers.

**What personality scales.** Besides resting points (mood baseline, thresholds, habituation rate), the agent's PID-5 facets now scale how strongly an appraised event is felt: `AppraisalWeights.negativeReactivity` (Anxiousness, Emotional Lability, Hostility, Depressivity) and `positiveReactivity` (Anhedonia, Withdrawal), derived in `CognitiveDerivationEngine` with the other appraisal weights and clamped to [0.5, 1.5], are applied to negative- and positive-valence emotion intensities after habituation as `1 − (1 − i)^g` (`ReactivityGain`). Mood push and regulation onset follow through the intensity. It works with any appraisal strategy and does not depend on the model reading the personality. An agent without facets, or with every facet at the midpoint, reacts exactly as before. `AppraisalWeights` keeps its five-argument constructor (neutral reactivity). Rules and labels: rationale §2.8.

**Appraisal prompt and mapping (fixes of the first real-model run).** The appraisal prompt is reproducible: drives and facets print in name order and every number to two decimals, so the same state gives a byte-identical prompt in every JVM. It no longer contains an "Appraisal biases" block; the disposition axes and facets are still described and `ReactivityGain` still scales the felt intensity. The relationship with the interaction partner is described in graded terms instead of the relational schema's role word, in the wording measured on one small model to carry the history into the appraisal of an act: trust on the signed scale the schema holds (`2 × trust − 1`) with the user-model band wording, an unrecovered betrayal named ("You trusted sam until they betrayed you, and that trust has not come back."), intimacy, utility and the schema's description. How well the other is known and how warmly held is shown to the actor (user-model section) but not to the appraisal. Rationale §10.4. The appraisal reply may carry an optional `still-to-come` check (`SecDimensions.STILL_TO_COME`, in [0, 1]: 1 the outcome is still ahead, 0 it has already happened); `EmotionMapper` then weights fear and hope (prospect emotions) by it and maps an already-happened bad, low-control event to distress without avoidance. **Custom `AppraisalStrategy` implementers:** supplying the check is optional; without it fear and hope fire as before. Every hard threshold of `EmotionMapper` is now the centre of a ramp (half-width 0.10): values more than 0.10 from every threshold map exactly as before; a value on a threshold gives a half-strength emotion; anger and distress, remorse and shame blend across controllability 0.5. The mood signal pools the members of such a blend (fear, anger, distress; remorse, shame) before taking the intensity-weighted centre, so an appraisal on a ramp moves mood as far as the same response felt as one emotion (`EmotionCentre.signal`, rationale §3). A check your strategy leaves out keeps its old default and strict comparison. Rationale §2.9–2.11.

**Relationship-aware appraisal.** `AppraisalStrategy.readsRelationship(context)` (default false) declares that the strategy's appraisal read the relationship, so the conduciveness it returned already carries the history with the partner. When it is true for an exchange, `RelationalTrust` does not discount that exchange's trust gain by wariness again (wariness still heals, betrayal memory and the loss side are unchanged). `new LlmAppraisalStrategy(pipeline, true)` declares it when the prompt held a relationship; the default CDI bean is built so (since the follow-up wording run: one small model, repair per exchange came out slower than formation and within the stated tolerance of the scripted wariness path, by a narrow margin; rationale §10.4). Pass `false` to keep wariness for a model you have not measured. `new LlmAppraisalStrategy(pipeline)` (one argument) does not declare it: use it for a scripted stand-in that ignores its prompt. The measurement is for one small model (`claude -p --model haiku`); for another model, check that a good act from a distrusted partner is appraised lower than with no relationship block before relying on `true`. Signals a host records itself (`InteractionSignal.CustomSignal`) take a fourth argument with the same meaning; the three-argument form is not relationship-aware. Rationale §10.4.

**Trust.** The user model holds one trust value per (agent, other person), on the evidence of the good and bad exchanges the agent observed: `UserModelOrchestrator.trust(agentId, subjectId, tenantId)` (an `OptionalDouble` in [0, 1], empty before the first good or bad exchange) and `relationalTrust(...)` for the full state (`RelationalTrust`: value, wariness, event count, last event, the trust held before an unrecovered betrayal). It moves only when you record an exchange (`recordInteraction`, or `UserModelOrchestrator.record`): losses are larger than gains of the same size and a betrayal leaves wariness that slows repair; the rate and the weight of conflict come from the agent's derived social-cognition defaults (the core wires them; a user model built alone has a neutral disposition unless you call `setTrustDisposition`). An exchange's size is its appraised conduciveness; a signal you build yourself can carry one with `new InteractionSignal.CustomSignal(text, quality, size)` (the two-argument form uses 0.5). The relationship stage is read against the lesser of familiarity and trust, so a betrayal moves it back. After each user-model tick the core writes the trust into the agent's relational schema in the MindMap store (person subgraph, overlay node marked `rel.trust-source=user-model`), which is what appraisal, regulation, situational personality and interaction dynamics read; with social inference registered for the agent, regulation uses its evidence-based trust where it has one. The user-model prompt section says how far the character trusts the person and whether it has recovered from a betrayal. Rules and labels: rationale §10.4.

**Acquaintance and familiarity.** Knowing someone is not liking them. `UserProfile.acquaintance()` is how well the agent knows the person (`1 − 1 / (1 + 0.1 × totalInteractions)`): it grows with every exchange whatever its tone and is derived, not stored. `UserProfile.familiarityScore()` is how warmly the agent holds them — the value the stage tiers read: good and neutral exchanges raise it, a bad one earns no exposure credit and lowers it, so someone who only insults the agent is known well and stays at familiarity 0 (stage 'stranger'). It is never above acquaintance. Use acquaintance where you mean "how much do they know about this person", familiarity where you mean "how close are they". `UserModelOrchestrator.computeFamiliarity` is one formula used by the user model and the relationship-stage phase, with the agent's derived trust formation rate and conflict interpretation (the five-argument overload fills in the neutral disposition, the six-argument one a neutral reading of conflict). The prompt section adds one line: "You barely know sam.", "You know sam well and dislike them.", "You know sam well and are close to them." Rules and labels: rationale §10.5.

**Memory hygiene.** With the `memoryHygiene` flag on (as in `CognitionConfig.all()`) and a memory store given to the builder (`CognitivePipelineBuilder.experienceHygiene(store, retention)`; the factory does this with the application's `CaseMemoryStore`), the core's tick retires each agent's experience memories that no reader can still read: older than every registered reader's window, outside every reader's newest-N, already consolidated by experience consolidation (or past its pending window), not formative, and with a retention score below the threshold. A retired memory is superseded in the store (reason `MemoryHygieneOrchestratorImpl.RETIREMENT_REASON`) when the store declares `MemoryCapability.SUPERSESSION`, and `MemoryHygieneOrchestratorImpl.reinstate(memoryId, tenantId)` restores it unchanged and returns the same id; with a store that cannot supersede it is moved to the `experience-retired` domain with `retired-from-id`, `retired-at` and `retired-reason`, and `reinstate(retiredId, tenantId)` moves it back under a new id. Readers of the experience domain see the same memories either way. What the host must do: run experience consolidation (`ExperienceConsolidationPhase`, through the `ConsolidationScheduler` or directly) — without it nothing counts as consolidated and nothing is retired — and register a reader for anything of its own that reads experiences over a window or a cursor (`ExperienceRetention.defaults().withReader(ExperienceReaders.window(name, duration))`, `ExperienceReaders.newest(name, n)`, or an `ExperienceReader`). The factory registers the sub-thought, goal-recognition, recurring-thought and edge-inference phases when they are beans. Turn the flag off, or pass your own `MemoryHygieneOrchestrator` to `memoryHygiene(...)`, to keep every experience. The reader-window table: rationale §9.6.

### What a host must call (cognition)

The core does only what a tick carries. Everything below is the host's job; the scripted harness `cognition/src/test/java/io/casehub/neocortex/cognition/flow/PipelineFlowTest.java` does each of these once, on both the factory and the builder path, and is the worked example (`mvn -o test -pl cognition -Dtest=PipelineFlowTest`, about two seconds).

| When | Call | Without it |
|---|---|---|
| Every step of an agent | `core.tick(agentId, tenantId, descriptor, subjectResolver, observation, targetAgentId, regulationContext)` | Nothing runs. A tick without an `observation` appraises, regulates and infers nothing. `regulationContext` with a location is what proactive regulation reads. |
| Every exchange with someone | `core.recordInteraction(agentId, tenantId, partnerId, ...)` | Trust, familiarity and the relationship stage never move. |
| Every experience worth remembering | store it in the `CaseMemoryStore` under `ExperienceEvents.DOMAIN` (subject = the agent) and, in CDI, fire `ExperienceRecorded` | The core never records experiences itself. Consolidation has nothing to graduate, and `ConsolidationScheduler` (which starts on `ExperienceRecorded`) never runs. |
| Periodically (off the tick) | run consolidation: `ConsolidationScheduler`, or the phases directly | Nothing graduates into the MindMap; memory hygiene retires nothing (it only retires consolidated experiences). |
| Hygiene | nothing: the tick runs it when the `memory-hygiene` flag is on and a memory store is given (`experienceHygiene(store, retention)`; the factory does this). The threshold comes from the `RetentionConfigSupplier` bean (`AdaptiveRetentionConfig`), the same one `HygieneAdaptationPhase` tunes when `casehub.cognition.hygiene-adaptation.enabled=true` (build property). Builder: pass `retentionConfig(supplier)` to share it. | — |
| Inner life | `core.innerLife().observe(event, descriptor)`, `observeResponse(descriptor)` after the agent speaks, `reportDropped(agentId, tenantId, at)` when the user leaves; `innerLife().tick(descriptor, ...)` returns speech for you to deliver | `tick()` never calls inner life. |
| Social events (hidden-role games) | `core.socialBeliefs().register(agent, setup, knowledge, parameters)` once per agent, then `witness(agent, event, readings)` / `hear(agent, teller, event, ...)` | The `social-inference` capability is wired but holds no evidence; no exposure, no mood bias, no CAPS inputs. |
| Anticipation | put dated events in the MindMap (a node with `validFrom` in the future and a valence); the core reads them through `StandingProspects` | No standing prospect, no anticipation bias. |
| Interaction dynamics | `core.noteInterruption(agent, tenant, partner)`, `core.setConversationTopic(agent, tenant, partner, topic)`, `core.ownRepetition(agent, tenant, partner, draft)` before sending a reply | Turn-taking and repetition are not tracked. |
| Clock | one `java.time.Clock` bean (factory) or `builder.clock(clock)` | System time; no replay. |
| Ids | an `IdSource` bean (factory, used when present) or `builder.idSource(ids)`, plus id sources on the stores | Random ids; a restored world does not replay byte for byte. |
| CAPS | nothing with the factory (default `VolatileCapsEngine`); `builder.capsEngine(engine)` with the builder | Builder without an engine: no CAPS settlement, no regulation learning. |
| A model | a `SessionPipeline` bean / `builder.sessionPipeline(...)` | Every LLM-backed part (appraisal, regulation, coping, goal formation, inner life) does nothing. |
| Idle-state eviction | nothing with the factory; `builder.cacheEviction(new CacheEvictionScheduler(clock))` with the builder | Builder: per-agent state for idle agents is never evicted. |
| Proactive regulation (opt-in) | factory: `casehub.cognition.proactive-regulation.enabled=true`; builder: `proactiveRegulation(mode, decayTimeConstant)` | Off. |

**Switches and presets.**

| What | Property / call | Default |
|---|---|---|
| Subsystems | `CognitionConfig.all()` / `none()` / `with(...)` / `without(...)`; from configuration: `CognitionCoreFactory.withConfiguredOverrides(config)` reads `casehub.cognition.subsystem.<name>.enabled` (kebab-case subsystem name, e.g. `appraisal`, `social-inference`) and switches each one that is set, on or off | as passed to `create(config)` |
| Habit automaticity | `casehub.cognition.habit.enabled` | `false` |
| Proactive regulation | `casehub.cognition.proactive-regulation.enabled`, `.mode` (`LOCATION_ONLY`, `LOCATION_AND_AGENTS`, `FULL`), `.decay-time-constant` (ISO duration; design choice) | `false`, `LOCATION_AND_AGENTS`, `PT24H` |
| Social regulation strategies | `casehub.cognition.regulation.social.enabled` (the old `manor.regulation.social.enabled` is still read when the new one is unset) | `true` |
| Dissonance / belief revision | `casehub.cognition.dissonance.enabled`, `casehub.cognition.belief-revision.enabled` | `true` |
| Hygiene adaptation | `casehub.cognition.hygiene-adaptation.enabled` (build property) | `false` |
| Pipeline defaults | `cognition/src/main/resources/cognitive-pipeline-defaults.properties` | — |

### Saving and restoring an agent (cognition)

A host that needs save states (a game with save slots, a simulation that branches into what-ifs, a server that restarts) can take one save point for a whole agent and hand it back later, to the same pipeline or to a new one.

```java
AgentSnapshot saved = core.snapshot("ada", tenantId);   // between ticks
// ... later, or in another pipeline over the same stores:
otherCore.restore(saved);
otherCore.tick("ada", tenantId, descriptor, resolver, observation, partnerId, regulationContext);
```

**What is saved.** `AgentSnapshot` (package `io.casehub.neocortex.cognition.snapshot`) holds everything the pipeline keeps in memory for one agent, one component per subsystem: mood (current mood, baseline, signals not yet applied, standing biases), drives (profile, last evaluations, smoothing baseline, pending appraisal modulations), the curiosity drive's last reading, appraisal (last appraisal, habituation counts, when each stimulus was last met, concern salience, channel weights, regulated wording, CAPS input activations), regulation (last outcome, pending strategy-failure signal, last coping episode, the effectiveness run, the agent's readings of others' distress), the resource pool, the mental models and theory-of-mind readings of others, the user model per person, strategy learning, goal proposals and the goals written to the graph, goal surfacing cooldowns, gut feeling, search budget, situational-personality detection, sub-thoughts, dissonance, anticipation, interaction dynamics and social beliefs, and what the composition root holds itself (the last mood delta, and which people the agent has read by direct observation). A component is null when that subsystem is not wired.

**What the host saves itself.** (For in-memory stores, `CognitiveWorld` saves the stores and every agent in one save point; see the next section.) The stores belong to the host: the case memory store, the MindMap store, the CBR record store, and the CAPS engine's per-agent state. A full save of an agent is those stores plus the snapshot, taken at the same moment. Saved state refers to the stores by id (event nodes, goal nodes, tension nodes), so restore the snapshot over stores saved at the same moment; stores rebuilt by replaying the same inputs hold the same content under different ids. The snapshot does not include state the next tick rebuilds: the descriptor, attention briefing and consolidation artifacts the last tick left for prompt assembly, the narrative, temporal-focus and reflection caches, and the last readings of the affiliation, autonomy and competence drive sources. After a restore the agent has no prompt sections until its next tick, and that tick must carry the agent's descriptor. The inner-life orchestrator, which the host drives directly, is not saved; neither is anything held by host-side objects such as `CognitionObservationBuilder`.

**How the stores are bounded.** Each kind of stored thing has its own identity and bound. *State* (user profiles, mental models, strategy profiles, narrative states in the CBR store) is one current record per identity: `UserProfileMemory`, `MentalModelMemory`, `StrategyMemory` (profiles) and `NarrativeMemory` store through `io.casehub.neocortex.cognition.memory.StateRecords`, which supersedes the previous record with the store's lifecycle API and keeps the three most recent superseded versions (`StateRecords.KEEP_SUPERSEDED_VERSIONS`). `lookup`, `load` and `findByAgent` return exactly one record per identity, the current one; `eraseSubject` removes the superseded versions too. State records carry a caseId of the form `state/<caseType>/<identity>#v<n>`; records written before this convention carry none and are read only while an identity has no record in the new form. *Knowledge* (graduated nodes in the MindMap) is one node per proposition, strengthened by further evidence (`observationCount`, `lastObserved`, raised confidence, a bounded `recent-source-memory-ids` list). *Evidence* (engagement evidence per conversation, disposition transitions, episode memories) is one record per occurrence, kept while something reads it: engagement evidence older than the agent's strategy-reflection horizon is erased when new evidence is stored (`StrategyMemory.storeEvidence(evidence, horizon, now)`), and the newest twenty disposition transitions per agent are kept. Episode memories in the case memory store are retired by memory hygiene once nothing can still read them (see "Memory hygiene" above).

**Time.** Every level is saved with the instant it was set at; nothing is re-based on restore. Decay, recovery and fading are applied on read from the pipeline's clock. An agent restored into a pipeline whose clock reads the snapshot's `takenAt()` carries on exactly as the original did; one restored an hour later shows an hour of mood decay, effort recovery and emotion fading. Give the receiving pipeline the clock you want the agent to wake up at.

**Restore replaces.** `restore` replaces everything the pipeline holds for that agent and tenant; nothing is merged. A wired subsystem whose component is null forgets the agent. Other agents in the pipeline are untouched. The one exception is a mood-fallback seed set with `seedMoodFallback`, which is keyed by agent id in every tenant: it is replaced only when the snapshot carries one.

**Forking for what-ifs.** A snapshot is an immutable value. Restore the same snapshot into two pipelines, each over its own copy of the saved stores, and play different events into each; the branches diverge from the same starting point and the snapshot is unchanged.

**JSON format.** The snapshot is plain values (records, strings, numbers, instants, enums and collections of those) and round-trips through Jackson:

```java
var mapper = new ObjectMapper().registerModule(new JavaTimeModule());
String json = mapper.writeValueAsString(saved);
AgentSnapshot back = mapper.readValue(json, AgentSnapshot.class);   // equals(saved)
```

`formatVersion()` is `AgentSnapshot.FORMAT_VERSION` (currently 1). `restore` refuses a snapshot with a newer version than the code knows, with an `IllegalArgumentException`. Several components reuse the pipeline's own value records (`MoodState`, `DriveProfile`, `AppraisalResult`, `UserProfile` and others), so a change to one of those records changes the JSON and should come with a new format version. Exception made within version 1: `UserProfile.trust` and `UserModelSnapshot.Subject.trust` were added; a snapshot written before them restores with no trust held (or the profile's), and code from before them cannot read a snapshot that has them unless its mapper ignores unknown properties.

The parts can also be saved one at a time: each stateful component has `snapshot(agentId, tenantId)` and `restore(agentId, tenantId, part)` (`InteractionDynamics.restore` and `SocialBeliefs.restore` take the part alone), and `CognitiveResourcePool` has default methods that implementations other than `DefaultCognitiveResourcePool` may override.

### Saving, restoring and forking a world (cognition)

A simulated world (a game such as Traitors, a multi-agent test, a what-if study) is the core, every agent in it and the stores they run over. `CognitiveWorld` (package `io.casehub.neocortex.cognition.world`) takes one save point of all of it, `WorldSnapshot`, and puts it back: into the same world, or into a world built afresh ("load a saved game"). With a simulated clock and counted ids, a run replays byte for byte, and a world restored and continued is byte-identical to one that never stopped.

```java
// 1. One clock and counted ids for everything.
var clock = new SimulatedClock(Instant.parse("2026-01-05T08:00:00Z"));
var mindMap = new InMemoryMindMapStore(clock, IdSource.sequence("node"));
var memory  = new InMemoryMemoryStore(principal, clock, IdSource.sequence("mem"));
var cbr     = new InMemoryCbrRecordStore(clock, IdSource.sequence("case"));
var caps    = new InMemoryCapsEngine();
// ... orchestrators built on `clock` (mood, drives, user model, ...) and over `cbr` ...
var core = CognitivePipelineBuilder.create(mood, drives)
        /* ... */
        .mindMapStore(mindMap).experienceHygiene(memory, null).gutFeeling(memory).capsEngine(caps)
        .socialInference(new InMemorySocialInference())
        .clock(clock).idSource(IdSource.sequence("core"))
        .build();
var behavioural = new BehavioralSynthesisPhase(mindMap, caps, classifier, 20, cbr, defaults);
behavioural.setClock(clock);                       // consolidation phases on the same clock

CognitiveWorld world = CognitiveWorld.of(core, tenant)  // the stores the builder was given
        .with("cbr", cbr)                               // stores handed to orchestrators directly
        .with("behavioural-synthesis", behavioural)     // phases and trackers the host runs
        .agents("ava", "ben")
        .clock(clock);

// 2. Run: advance the clock, tick, record exchanges, run consolidation passes.
// 3. Save.
WorldSnapshot save = world.capture();              // between ticks, between passes
Files.writeString(file, WorldJson.write(save));

// 4. Load: build the same pipeline again (new stores, new core, same names), then
freshWorld.restore(WorldJson.read(Files.readString(file)));
// the clock now reads save.takenAt(); continue with the next tick, which carries the agent's descriptor.

// 5. Fork: restore the same save point into two fresh worlds and play different events.
branchA.restore(save);  branchB.restore(save);
// ... play X into A and Y into B; each branch is independent, and the same branch twice is identical.
String diff = WorldJson.canonical(branchA.capture());   // diff against WorldJson.canonical(branchB.capture())
```

**What is captured.** Every agent's `AgentSnapshot` (see the previous section; deep-copied, ordered by agent id); for each named component that implements `io.casehub.neocortex.cognitive.world.Snapshottable`, its snapshot for the tenant; the core's tick count and id-source position (`WorldSnapshot.CoreCounters`); the clock reading (`takenAt`). The components that implement it:

| Component | Snapshot type | Holds |
|---|---|---|
| `InMemoryMindMapStore` | `MindMapStoreSnapshot` (mindmap-api) | subgraphs, nodes (superseded too, with supersession state), edges, aliases, registered edge types, id position. Consolidation cursors and pending sets live on sentinel nodes here. |
| `InMemoryMemoryStore` | `MemoryStoreSnapshot` (memory-api) | every memory, superseded ones with their supersession state, id position |
| `InMemoryCbrRecordStore` | `CbrStoreSnapshot` (memory-api) | cases in storage order (records carry outcome and confidence), superseded cases, schemas, id position |
| `InMemoryCapsEngine` | `CapsEngineSnapshot` (caps-api) | each agent's learned weights, node states and generation |
| `EffectiveCognitiveDefaults` | its `Saved` | the base descriptor views; restore re-derives the defaults from them |
| `MemoryHygieneOrchestratorImpl` | its `Saved` | each agent's knowledge-gap summary |
| `BehavioralSynthesisPhase` | its `Saved` | the last pass's settling result and CAPS inputs per agent (the core reads them at tick time) |
| `RetrievalAccessTracker`, `SignificanceAccumulator`, `CognitiveAttentionAccumulator`, `IdleTracker`, `ConsolidationScheduler` | their `Saved` | pending accesses, accumulated significance, pending attention signals and PAD readings, last write, pass count and starvation bookkeeping |

`CognitiveWorld.of(core, tenant)` already includes what the builder registered (`mindmap`, `memory`, `caps`, `defaults`, `hygiene`; see `CognitionCore.worldComponents()`). Add the rest with `with(name, component)`, under the same names in every world that should read the save point.

**What is derived, not saved.** Restore recomputes it, or the next tick or pass replaces it before it is read: the effective defaults (from the saved base views), `ExperienceConsolidationPhase`'s and `RecurringThoughtPhase`'s per-pass signal and artifact buffers (empty between passes) and the recurring-thought cache (recomputed at the start of each pass), and everything the agent snapshot lists as rebuilt by the next tick. Standing prospects and social inference are saved inside each agent's snapshot.

**What is not captured.** A component the world is given that does not implement `Snapshottable` is listed by name and class in `WorldSnapshot.notCaptured()`, never silently skipped. That is the case for the durable backends (`SqliteMindMapStore`, `SqliteMemoryStore`, `JpaMemoryStore`, `SqliteCapsEngine`, `QdrantCbrRecordStore`, ...): they persist themselves, so back up their database at the moment you take the save point, and restore the database together with the save point. Also not saved: metrics counters, the inner-life orchestrator's buffer (host-driven), `DomainActivationParticipant`'s one shared recompute gate, and host-side objects such as `CognitionObservationBuilder`.

**Restore.** `restore` replaces the world's state with the save point's; nothing is merged. Before anything changes it checks the format version, the tenant, that the save point and the world have the same snapshottable components by name (a mismatch names both sets), that each component's JSON reads as its snapshot type, and the agent snapshots' versions; each store then validates its own content before changing anything (an id held by another tenant, a conflicting edge type). A failure in those checks leaves the world as it was. Agents the world names that the save point does not hold are forgotten. A `SimulatedClock` given with `clock(...)` is set to `takenAt`; any other clock is left alone, and the agents then show the time that has passed. Id sequences move to the saved position, or past the highest id another tenant of the same store still holds, so no id is handed out twice; with one tenant per store (a simulated world) that is exactly the saved position.

**Exact replay.** What makes a run replay byte for byte: one `Clock` for the builder, every store, every consolidation phase (`setClock`) and anything else you construct; an `IdSource.sequence(...)` for each store and for the core; and stable iteration, which the in-memory stores now have (sorted by id, so creation order when ids are counted), as do `AgentCapsState` (weights and node states sorted by key; with `Map.copyOf` the weight sum differed in its last bits between JVMs), `Memory.attributes` and the CBR records' and queries' feature, weight and filter maps. Hosts must also pass explicit timestamps to `Observation`, `Action`, `Outcome`, `FormativeExperience`, `MoodState`, `RelationshipEvent`, `EngagementEvent` and `ReflectionEvent`: a null timestamp still defaults to the system clock.

**Canonical JSON.** `WorldJson.canonical(value)` writes a save point (or any part of one) with object keys sorted at every level, map entries sorted, set elements sorted and lists in their own stable order, pretty-printed: equal worlds give byte-identical text, so a host can diff two worlds or two branches with any text diff. `WorldJson.write` / `WorldJson.read` are the compact form and its reader; `WorldJson.mapper()` is the Jackson mapper they use (the `JavaTimeModule` setup of `AgentSnapshot`, plus an `"@type"` property on the polymorphic store values `CbrRecord`, `FeatureValue`, `FeatureField`, `SimilaritySpec`, `WarpingConstraint`). The cognition module declares Jackson databind and jsr310 as provided: put them on your runtime classpath.

**Versioning.** `WorldSnapshot.FORMAT_VERSION` is 1. A save point with a newer version is refused with an `IllegalArgumentException` naming both versions; so is an agent snapshot inside it with a newer agent format. The component snapshot types are records in the API modules; changing one changes the JSON and should come with a new format version. Unknown JSON properties are ignored on read, so an added field with a null default reads old save points.

**Writing your own snapshottable component.** Implement `Snapshottable<S>`: `snapshotType()`, `snapshot(tenantId)` returning plain values in a stable order that share nothing with the live component, and `restore(S)` replacing that tenant's part after validating it. Register it with `with(name, component)` or `core.registerWorldComponent(name, component)`. The world-level completeness guard (`WorldSnapshotCompletenessTest` in cognition) lists every stateful field of the built-in world classes as saved, derived, configuration or not saved; extend it when you add one.

---

## Relationship to LangChain4j

This module sits **below** LangChain4j for inference, and **above** LangChain4j for RAG:

| Capability | Where it lives |
|---|---|
| Dense float-vector embeddings | LangChain4j `OnnxEmbeddingModel` |
| RAG pipeline, chunking, vector stores | LangChain4j |
| Sparse embeddings (SPLADE) | `inference-splade` (this module) |
| Multi-modal embeddings (dense+sparse+ColBERT) | `inference-bge-m3` (this module) |
| NLI, classification, regression | `inference-tasks` (this module) |
| Tensor classification (softmax + labels) | `inference-tasks` (this module) |
| Cross-encoder reranking | `inference-tasks` + `rag-crossencoder` (this module) |
| Score fusion algorithms (RRF, CC) | `fusion-api` (this module) — pure Java, zero deps |
| BM25 text retrieval | `rag` (this module) — in-memory inverted index, third retrieval leg |
| casehub-specific RAG wiring + tenancy | `rag` / `rag-api` (this module) |
| Matryoshka dimension reduction + L2 renorm | `rag` (this module) — decorator above LangChain4j `EmbeddingModel` |
| Dense + ColBERT vector quantization + oversampling | `rag` (this module) — Qdrant collection config + search params |
| Pre-ingestion dedup gate | `rag` (this module) — cosine similarity check before indexing |
| Retrieval analytics (document stats, query clusters, correlation) | `rag-api` (this module) — pure computation over tracker data |
| CBR typed feature similarity (DTW, edit distance, decay) | `memory-api` (this module) |
| Retrieval tracking + feedback measurement | `rag-tracking` + `memory-cbr-tracking` (this module) |

---

## Shared with Hortora

`inference-api`, `inference-runtime`, `inference-tasks`, `inference-splade`, `inference-inmem` have zero casehub/Quarkus/LangChain4j dependencies. Hortora depends on these directly and wires them into their own stack.

`rag-api`, `rag`, and `rag-testing` are also consumed by Hortora — Hortora's garden retrieval engine uses these modules for Qdrant/ingestion. Tenancy enforcement is optional: active when `CurrentPrincipal` is on the classpath, no-ops when absent via `TenantGuard`.

ArchUnit enforced from day one: zero-domain-dep constraint on all `inference-*` modules.

---

## Native Image — JVM Mode by Design

The inference service is long-running — native image's fast startup provides no benefit, and HotSpot's JIT optimisation outperforms AOT for sustained workloads. `inference-*` modules operate in JVM mode.

The C2 native image gate passed (ONNX Runtime JNI + HuggingFace Tokenizers JNI both work in Quarkus native image on macOS ARM). Reachability metadata ships in `inference-quarkus` for downstream consumers that distribute as native binaries.

---

## Configuration

Properties marked with `†` are **build-time** (`@IfBuildProperty`) — they gate CDI bean activation and cannot be changed at runtime. All others are runtime properties. For the full reference including internal tuning parameters, see the [contributor guide](contributor-guide.md#configuration-reference).

### Inference

| Property | Default | Description |
|----------|---------|-------------|
| `casehub.inference.models.<name>.model-path` | *(required)* | Path to ONNX model file |
| `casehub.inference.models.<name>.tokenizer-path` | *(required)* | Path to HuggingFace tokenizer JSON |
| `casehub.inference.models.<name>.max-sequence-length` | `512` | Maximum input token length |

### RAG — Connection and Storage

| Property | Default | Description |
|----------|---------|-------------|
| `casehub.rag.qdrant.host` | `localhost` | Qdrant gRPC host |
| `casehub.rag.qdrant.port` | `6334` | Qdrant gRPC port |
| `casehub.rag.qdrant.api-key` | — | Qdrant API key |
| `casehub.rag.qdrant.use-tls` | `false` | Enable TLS for Qdrant connection |
| `casehub.corpus.corpora.<name>.source` | *(required)* | Filesystem path to corpus source |
| `casehub.corpus.corpora.<name>.mode` | `FLAT` | Storage mode: `FLAT` or `ZIP` |

### RAG — Retrieval

| Property | Default | Description |
|----------|---------|-------------|
| `casehub.rag.retrieval.fusion-strategy` | `RRF` | Fusion strategy: `RRF`, `DBSF`, or `CC` |
| `casehub.rag.retrieval.weights.dense` | `1.0` | Dense leg weight for fusion |
| `casehub.rag.retrieval.weights.sparse` | `1.0` | Sparse leg weight for fusion |
| `casehub.rag.retrieval.weights.bm25` | `1.0` | BM25 leg weight for fusion |
| `casehub.rag.retrieval.weights.quality` | `0.0` | Quality/payload boost weight |
| `casehub.rag.bm25-enabled` | `true` | Enable BM25 as third retrieval leg |
| `casehub.rag.matryoshka.dimension` | — | Matryoshka truncation dimension (disabled if unset) |
| `casehub.rag.quantization.type` | `NONE` | Dense quantization: `NONE`, `BINARY`, `SCALAR` |

### RAG — Feature Toggles

| Property | Default | Description |
|----------|---------|-------------|
| `casehub.rag.crag.enabled` | `false` | `†` Enable corrective RAG quality-gating |
| `casehub.rag.reranking.enabled` | `false` | `†` Enable cross-encoder reranking |
| `casehub.rag.expansion.enabled` | `false` | `†` Enable query expansion |
| `casehub.rag.expansion.mode` | — | `†` Expansion mode: `llm`, `step-back`, or `template` |
| `casehub.rag.tracking.enabled` | — | `†` Enable retrieval tracking |
| `casehub.rag.tracking.retention.days` | `90` | Tracking trace retention period (days) |
| `casehub.rag.embedding-cache.enabled` | `false` | Enable embedding cache |
| `casehub.rag.ingestion.dedup.enabled` | `true` | Enable pre-ingestion dedup gate |
| `casehub.rag.ingestion.dedup.threshold` | `0.95` | Cosine similarity threshold for dedup |

### RAG — Ingestion

| Property | Default | Description |
|----------|---------|-------------|
| `casehub.rag.ingestion.interval` | `30s` | Polling interval for corpus ingestion |
| `casehub.rag.ingestion.corpora.<name>.tenant-id` | *(required)* | Tenant ID for corpus |
| `casehub.rag.ingestion.corpora.<name>.corpus-name` | *(required)* | Corpus name in Qdrant |
| `casehub.rag.ingestion.corpora.<name>.chunking` | `none` | Chunking strategy |
| `casehub.rag.tika.chunk-size` | `512` | Tika document chunk size in tokens |
| `casehub.rag.tika.chunk-overlap` | `64` | Tika chunk overlap in tokens |

### Agent Memory — Backend Selection

| Property | Default | Description |
|----------|---------|-------------|
| `casehub.memory.sqlite.path` | *(required)* | SQLite backend: database path |
| `casehub.memory.sqlite.fts.enabled` | `true` | SQLite backend: enable FTS5 full-text search |
| `casehub.memory.jpa.fts.enabled` | `true` | JPA/PostgreSQL backend: enable full-text search |
| `casehub.memory.jpa.fts.language` | `english` | JPA/PostgreSQL backend: FTS language |
| `casehub.memory.mem0.api-key` | *(required)* | Mem0 backend: API bearer token |
| `casehub.memory.graphiti.api-key` | — | Graphiti backend: API bearer token |

### Agent Memory — Retention

| Property | Default | Description |
|----------|---------|-------------|
| `casehub.memory.retention.enabled` | `false` | Enable scheduled confidence-based retention purge |
| `casehub.memory.retention.domain` | — | Memory domain to purge |
| `casehub.memory.retention.max-age-days` | — | Maximum age before purge eligibility |
| `casehub.memory.retention.min-confidence` | — | Minimum confidence to retain |

### CBR — Connection

| Property | Default | Description |
|----------|---------|-------------|
| `casehub.memory.cbr.qdrant.host` | `localhost` | Qdrant gRPC host for CBR |
| `casehub.memory.cbr.qdrant.port` | `6334` | Qdrant gRPC port for CBR |
| `casehub.memory.cbr.qdrant.api-key` | — | Qdrant API key |
| `casehub.memory.cbr.qdrant.use-tls` | `false` | Enable TLS for Qdrant connection |
| `casehub.memory.cbr.qdrant.collection-prefix` | `cbr` | Qdrant collection name prefix |

### CBR — Feature Toggles

| Property | Default | Description |
|----------|---------|-------------|
| `casehub.cbr.reranking.enabled` | `false` | `†` Enable cross-encoder reranking for CBR |
| `casehub.cbr.tracking.enabled` | — | `†` Enable CBR retrieval tracking |
| `casehub.cbr.tracking.retention-days` | `90` | CBR tracking trace retention period (days) |
| `casehub.cbr.adaptation-tracking.enabled` | — | `†` Enable plan adaptation tracking |
| `casehub.cbr.ensemble-tracking.enabled` | — | `†` Enable ensemble analysis tracking |
| `casehub.cbr.diversity.enabled` | `false` | `†` Enable MMR diversity injection |
| `casehub.cbr.outcome-weighting.enabled` | `false` | `†` Enable outcome-based score modulation |
| `casehub.cbr.trust-weighting.enabled` | `false` | `†` Enable trust-based score modulation |

### CBR — Retention

| Property | Default | Description |
|----------|---------|-------------|
| `casehub.cbr.retention.enabled` | `false` | Enable scheduled CBR retention purge |
| `casehub.cbr.retention.domain` | — | CBR domain to purge |
| `casehub.cbr.retention.case-types` | — | Case types subject to retention |
| `casehub.cbr.retention.max-age-days` | — | Maximum case age before purge |
| `casehub.cbr.retention.max-cases-per-type` | — | Maximum cases per type per tenant |
| `casehub.cbr.trust-retention.enabled` | `false` | Enable trust-trajectory-based purge |
| `casehub.cbr.trust-retention.min-current-trust` | `0.3` | Minimum current trust score threshold |

### MindMap

| Property | Default | Description |
|----------|---------|-------------|
| `casehub.mindmap.sqlite.path` | *(required)* | SQLite database path |
| `casehub.mindmap.confidence.half-life-days` | `30` | Base confidence half-life (days). Decay runs from the node's last use (re-observation, retrieval, progress) and slows with repeated use |
| `casehub.mindmap.confidence.origin-factor.stated` / `.inferred` / `.speculated` / `.unknown` | `4.0` / `1.0` / `0.5` / `1.0` | Half-life multiplier by confidence origin |
| `casehub.mindmap.consolidation.graduation.min-corroboration` | `2` | Other memories of the same proposition (same agent, subject, kind and valence sign) needed before an experience graduates; the corroborated cluster becomes one node, and later memories of the proposition strengthen it |
| `casehub.mindmap.goals.llm.enabled` | `true` | `†` Model-backed goal recognition and decomposition |
| `casehub.entity-token.enrichment.enabled` | `false` | Let entity-token-cdi rewrite stored memory text into entity tokens |

### Cognitive

| Property | Default | Description |
|----------|---------|-------------|
| `casehub.cognitive.profiles-dir` | — | Directory to watch for cognitive profile YAML files |
| `casehub.cognitive.rules-dir` | — | Directory to watch for rule YAML files |
| `casehub.cognition.dissonance.enabled` | `true` | Cognitive dissonance detection (needs a session pipeline) |
| `casehub.cognition.belief-revision.enabled` | `true` | Belief revision (needs a session pipeline) |
| `manor.regulation.social.enabled` | `true` | Allow interpersonal emotion regulation. Set `false` before constructing the regulation generation phase to offer only the five intrapersonal strategies; social results returned by the model are rejected. Other emotion regulation remains enabled. |
