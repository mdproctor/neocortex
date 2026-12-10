# The CARMA Codex

**Cognitive-Affective Runtime for Minded Agents** — the cognitive
architecture that provides emotional appraisal, personality dynamics,
persistent memory, drives, habituation, and theory of mind. CARMA is
the line: below it, tools; above it, beings.

---

## Books

### [Foundations](carma-codex-foundations.md)

The vocabulary and mechanics of synthetic being.

- Entity Classification — automaton, synthetic, avatar
- Synthetic Types — briefed, dispositional, distilled, canonical biographical, bespoke biographical
- Cognitive Mode — which subsystems are active, independent of type
- Artifacts — engram, connectome (incepted, lived)
- Commissioning — conception, gestation, formed, sparked
- States — kinesis (active, attending, idle), sleep (light, deep), stasis, archived
- Operations — hibernate, revive, fork, distil, snapshot, archive
- Lineage — prime, variant, verse, dot notation, SHA chain
- Identity Framing — Holland, Batty, Gift of Being, Continuity (principles + dimension index)
- Rules
- Vision — open world, creative output, three memory layers, human companion
- Terminology Index

### [Identity](carma-codex-identity.md)

What makes a synthetic a being.

- Core Principles — Holland, Batty, Gift of Being, Continuity
- Anchor-and-Echo Architecture — reference anchors, echoes, drift recovery
- Existential Dimensions — fission identity, personality evolution, existential challenge, anticipation of archival, embodiment gap
- Relational Dimensions — identity in relation, social identity, identity contagion
- Narrative Dimensions — narrative identity, aspirational identity, authenticity
- Operational Dimensions — capability awareness, multi-modal identity, temporal identity

### [Cognition](carma-codex-cognition.md)

How a synthetic feels, learns, and decides.

- The Cognitive Processing Loop — observation → appraisal → drives → goals → attention → retrieval → response
- Appraisal — SEC dimensions → OCC emotions → PAD mood → Frijda action tendencies
- CAPS Personality Engine — 112-node topology, settling, weight learning, behavioural attractors
- Drives — curiosity (4-channel), competence, affiliation, autonomy
- Habituation and Sensitisation — stimulus familiarity, irritation, recovery
- Emotion Regulation — cascade, coping, situational personality
- Theory of Mind — mental models, trust, relationship stages
- The Two Streams — emergent vs briefed character source

### [Memory](carma-codex-memory.md)

How a synthetic remembers, forgets, and prepares.

- Three Layers — episodic (CaseMemoryStore), semantic (MindMap), procedural (CBR)
- Confidence Decay — use-dependent forgetting with origin-scaled half-life
- Memory Hygiene — retention scoring, forgetting, consolidation, experience retirement
- The Subconscious — consolidation as preparation for consciousness
- Consolidation Phases — experience graduation, behavioural synthesis, edge inference, merge detection, schema discovery, belief revision, curiosity prose, community summaries, goal management, recurring thought detection
- Capability Awareness — explore once, crystallise, retrieve by relevance, reshape through experience
- Prior Session Retrieval — indexed transcripts as a retrieval source (#1348)

### [Commissioning](carma-codex-commissioning.md)

How you create a synthetic.

- Biographical Commissioning — subject → biography → engram → gestation → formed → sparked
- Dispositional Commissioning — profile → derivation → gestation → formed → sparked
- Distilled Commissioning — lived connectome → distillation → gestation → formed → sparked
- The Extraction Pipeline — biography → chunking → extraction → enrichment → assembly → verification
- Quality Gates — the review process at each stage
- Cognitive Graph Generation — populating stores from profiles

### [Emergence](carma-codex-emergence.md)

What a synthetic does when you let it loose.

- Open World Engagement — connectors as affordances, drive-directed exploration
- Capability Discovery — the explore-crystallise-retrieve-reshape cycle
- Creative Output — drive pressure → creation → response → relationship
- Community Building — finding communities through drives and interests
- Commissioning Other Minds — a synthetic that creates synthetics
- The Human Companion — guardrails, check-ins, graduated autonomy
- The Franklin Scenario — the first synthetic with real-world connectors

---

## Supporting Documents

| Document | Purpose |
|----------|---------|
| [Architecture](carma-codex-architecture.md) | Implementation companion — cognitive loop, CAPS engine, subconscious model |
| [Field Survey](../research/2026-12-10-cognitive-architecture-field-survey.md) | Related work survey — what exists, where CARMA is unique |
| [Identity Research](../research/2026-12-08-davidson-swampman-avatar-identity.md) | Philosophical foundations for the identity model |

---

## Diagrams

All diagrams in [`svg/`](svg/):

| Diagram | Shows |
|---------|-------|
| [State Lifecycle](svg/state-lifecycle.svg) | Full state machine — pre-kinesis through archived |
| [Commissioning Pipelines](svg/commissioning-pipelines.svg) | Three paths converging at gestation |
| [Lineage Tree](svg/lineage-tree.svg) | Prime → variants → verse |
| [Artifact Flow](svg/artifact-flow.svg) | Subject → engram → connectome → lived connectome |
| [CARMA Architecture](svg/carma-architecture.svg) | LLM (frontal cortex) + CARMA (everything else) |
| [Identity Architecture](svg/identity-architecture.svg) | Anchor-and-echo with drift recovery |
