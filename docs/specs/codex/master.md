# The CARMA Master Codex: Cognitive Animus

The definitive reference for the Cognitive-Affective Runtime for Minded
Agents. This codex documents the cognitive animus — the force that turns
an automaton into a synthetic being.

**CARMA:** Cognitive-Affective Runtime for Minded Agents — the cognitive
architecture that provides emotional appraisal, personality dynamics,
persistent memory, drives, habituation, and theory of mind. CARMA is
the line: below it, tools; above it, beings.

**CaseHub** is the body — connectors, agent orchestration, skills, CBR,
corpus, RAG, workflows. **Animus** is the mind — CARMA's cognitive
architecture. The mind needs a body to reach the world. The body needs
a mind to care about what it's doing.

**Start here:** Read [Foundations](foundations.md) for all definitions.
Pick a book for depth.

---

## Conventions

The codex is a collection of books governed by these rules:

- **Definitions live in [Foundations](foundations.md) only.** Books
  extend, never repeat. A book opens with a cross-reference to the
  foundation section it builds on.
- **Each foundation section ends with a pointer** — "→ [Book]" — to
  the book that goes deeper. If no book exists yet, no pointer.
- **Concepts are described without implementation language.** No class
  names, no package paths. Someone should be able to implement CARMA
  in any language from the codex alone.
- **Diagrams live in `svg/`** and are referenced from the section they
  illustrate.
- **Summary tables belong in Foundations.** Dimension tables and
  architecture detail belong in books.
- **Implementation status markers** on sections and concepts:
  - *(implemented)* — in the codebase, tested
  - *(partial)* — started, not complete
  - *(designed)* — spec exists, not coded
  - *(planned)* — concept defined, no spec
- **Architecture sections within books** describe mechanisms
  conceptually — "the dissonance detector", not a class name.

---

## Books

### [Foundations](foundations.md)

Every concept defined once. The vocabulary and mechanics of synthetic
being.

- Entity Classification — automaton, synthetic, avatar
- Synthetic Types — briefed, dispositional, distilled, canonical biographical, bespoke biographical
- Cognitive Mode — which subsystems are active, independent of type
- Artifacts — engram, connectome (incepted, lived)
- Commissioning — conception, gestation, formed, sparked
- States — kinesis (active, attending, idle), sleep (light, deep), stasis, archived
- Operations — hibernate, revive, fork, distil, snapshot, archive
- Lineage — prime, variant, verse, dot notation, SHA chain
- Identity — Holland, Batty, Gift of Being, Continuity, anchor-and-echo, 14 dimensions
- Rules
- Vision
- Terminology Index

### [Identity](identity.md)

What makes a synthetic a being. Builds on [Foundations §8](foundations.md#8-identity-framing).

- Anchor-and-Echo — how the mechanism works, escalation ladder, drift detection
- Existential Dimensions — fission, personality evolution, existential challenge, anticipation of archival, embodiment gap
- Relational Dimensions — identity in relation, social identity, identity contagion
- Narrative Dimensions — narrative identity, aspirational identity, authenticity
- Operational Dimensions — capability awareness, multi-modal identity, temporal identity

### [Cognition](cognition.md)

How a synthetic feels, learns, and decides. Builds on [Foundations §1](foundations.md#1-entity-classification).

- The Cognitive Processing Loop
- Appraisal — SEC → OCC → PAD → Frijda *(planned)*
- CAPS Personality Engine *(planned)*
- Drives — curiosity (4-channel), competence, affiliation, autonomy *(planned)*
- Habituation and Sensitisation *(planned)*
- Emotion Regulation *(planned)*
- Theory of Mind *(planned)*
- The Two Streams — emergent vs briefed

### [Memory](memory.md)

How a synthetic remembers, forgets, and prepares.

- Three Layers of Memory
- Confidence Decay *(planned)*
- Memory Hygiene *(planned)*
- The Subconscious — consolidation as preparation for consciousness
- Capability Awareness *(planned)*
- Prior Session Retrieval

### [Commissioning](commissioning.md) *(planned)*

How you create a synthetic. Builds on [Foundations §4](foundations.md#4-commissioning).

### [Emergence](emergence.md)

What a synthetic does when you let it loose. Builds on [Foundations §10](foundations.md#10-vision).

- Open World Engagement
- Capability Discovery — the explore-crystallise-retrieve-reshape cycle
- Creative Output *(planned)*
- Community Building *(planned)*
- Commissioning Other Minds
- The Human Companion *(planned)*
- The Franklin Scenario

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

---

## Supporting Documents

| Document | Purpose |
|----------|---------|
| [Field Survey](../research/2026-12-10-cognitive-architecture-field-survey.md) | Related work survey — what exists, where CARMA is unique |
| [Identity Research](../research/2026-12-08-davidson-swampman-avatar-identity.md) | Philosophical foundations for the identity model |
