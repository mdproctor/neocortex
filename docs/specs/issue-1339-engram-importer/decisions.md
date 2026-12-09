## D1: Import class structure

**Choice:** Decomposed handler pattern — EngramImporter dispatches to typed phase handlers (NodeImportPhase, MemoryImportPhase, etc.)
**Alternatives:**
- Single class with private methods — simpler but 1000+ lines monolith, each section not independently testable
- Reuse BiographyHandlers directly — maximum reuse but formats don't map 1:1, requires adapter layer
**Rationale:** Mirrors the BiographyImportRunner pattern already in memory-seeding. Each phase is independently testable, and phases can be reused or replaced individually.
**Trade-offs:** More files than a single class. Acceptable for a 9-section import pipeline.
**Sources:** memory-seeding/biography/BiographyImportRunner.java, CorpusImporter.java in mosaic
**Exploration:** quick
**Status:** captured

## D2: Connectome type

**Choice:** Create Connectome type now in cognitive-api (package world), wrapping WorldSnapshot + ConnectomeMetadata
**Alternatives:**
- Defer to #1338 — keeps #1339 focused on import, but #1338 and operations (fork, distil, hibernate) will need it anyway
**Rationale:** Small record type that earns its keep immediately. Establishes codex vocabulary in the codebase.
**Trade-offs:** None significant — it's a small type with clear ownership.
**Sources:** docs/specs/carma-codex.md §3 (Artifacts), cognition/src/main/java/.../world/ package
**Exploration:** quick
**Status:** captured

## D3: World vs Connectome relationship

**Choice:** WorldSnapshot is the serialization mechanism (save-point for the whole simulation world). Connectome wraps it with identity and lineage metadata. For 1:1 biographical worlds, the world IS the brain. Multi-agent extraction is a future concern.
**Alternatives:**
- Extend WorldSnapshot with codex metadata — simpler but couples general-purpose save-points to biographical lifecycle
- Side-car metadata file — two files per connectome
**Rationale:** Clean separation of concerns. WorldSnapshot stays infrastructure; Connectome is the domain concept.
**Trade-offs:** For multi-agent worlds, a WorldSnapshot contains multiple brains entangled in shared stores — per-agent extraction would be needed.
**Sources:** docs/specs/carma-codex.md §3, §7 (SHA chain)
**Exploration:** quick
**Status:** captured

## D4: Entity enrichment store targets

**Choice:** All 12 fields imported. 4 fields without existing write paths → CaseMemoryStore domain memories: relationship_bdi → domain=reflection with BDI attributes, theory_of_mind → domain=reflection, relationship_cognitive_state → domain=relationship attributes, motivation_taxonomy → goal node properties.
**Alternatives:**
- MindMap node properties only — simpler but loses domain-specific query paths
- Skip the 4 missing fields — leaves import incomplete
**Rationale:** Consistent with how other enrichments store structured data. Queryable via CaseMemoryStore domain filtering.
**Trade-offs:** Some of these may eventually get dedicated orchestrator write paths; the memory-based storage is a reasonable interim.
**Sources:** #1339 comment (gap analysis), EntityEnrichmentHandler.java
**Exploration:** quick
**Status:** captured

## D5: Trajectory import

**Choice:** Store as CaseMemoryStore domain=trajectory memories with typed attributes (trajectory-type, period, description).
**Alternatives:**
- MindMap node properties — compact but hard to query longitudinally
- Skip trajectories — the cognitive engine derives its own, but the extracted ones represent the progenitor's historical patterns
**Rationale:** Trajectories are longitudinal patterns that should be queryable. Domain=trajectory keeps them separated from runtime-generated data.
**Trade-offs:** Pre-computed trajectories may conflict with trajectories the cognitive engine derives through lived experience. The domain separation mitigates this.
**Sources:** Darwin engram trajectories section (6 types, 128 total entries)
**Exploration:** quick
**Status:** captured

## D6: Personality import via eidos bridge

**Choice:** Build an eidos AgentDisposition from the engram's personality profile (AMPD/PID-5 facets, disposition axes, MBTI, enneagram, situational profiles), bridge to neocortex via EidosCognitiveProfileBridge.toDescriptorView(), then derive CognitiveDefaults via CognitiveDerivationEngine.
**Alternatives:**
- Disposition only (existing CorpusImporter path) — ignores 10 of 11 frameworks and all situational profiles
- Custom YAML format — reinvents what eidos already provides
**Rationale:** Reuses the entire eidos personality stack. The engram's AMPD data maps directly to AmpdFacet records. No custom serialization needed.
**Trade-offs:** Adds dependency on eidos-api and cognitive-eidos for the EngramImporter. Acceptable since cognitive-eidos is a neocortex module.
**Sources:** eidos/api/AgentDisposition.java, cognitive-eidos/EidosCognitiveProfileBridge.java, archetype-situational-profiles.yaml
**Exploration:** quick
**Status:** captured
