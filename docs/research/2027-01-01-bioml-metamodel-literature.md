# BioML Metamodel: Literature Context and Provenance

**Date:** 2027-01-01
**Purpose:** Map BioML's structural decisions to existing literature. For each element of the metamodel,
record what was lifted, what was adapted, what diverges, and what is novel. Enables citation in
publications and grounds design decisions in prior art.

**Scope:** The BioML biographical metamodel — its document structure, block types, classification
taxonomies, temporal hierarchy, and compilation to a runtime connectome. Not the cognitive pipeline
(CARMA), which has its own field survey (`2026-12-10-cognitive-architecture-field-survey.md`).

**How this was assembled:** Web searches across ACM, IEEE, arXiv, Google Scholar, and project-specific
databases for event ontologies, narrative identity models, agent memory architectures, and biographical
knowledge representations. Three systems were examined in depth: McAdams' narrative identity model,
Hindsight (agent memory, Dec 2025), and Kumiho (graph-native cognitive memory, Mar 2026). Event
ontologies (CIDOC-CRM, LODE, SEM) and the Conway & Pleydell-Pearce autobiographical memory model were
surveyed for structural comparison. Searches conducted 2027-01-01.

> **Citation audit note:** The sources below were found via web search in this session. Full texts were
> not read for all — the depth of verification varies and is noted per source. Claims marked
> "from abstract/summary" have not been verified against the full text. This document should be
> updated with full-text verification as sources are read.

---

## 1. The Gap BioML Occupies

No existing model combines all five of BioML's structural properties:

1. Hierarchical temporal structure (periods → events → observations)
2. Psychological observations attached to specific events (psych blocks)
3. Cognitives (beliefs, goals, fears) distinguished from events, with temporal scope
4. Cross-cutting themes that manifest across events
5. Computed appraisal overlay that compiles to a runtime connectome

Each property has precedent. The combination does not.

| Capability | CIDOC-CRM | Conway | McAdams | Hindsight | Kumiho | BioML |
|---|---|---|---|---|---|---|
| Hierarchical temporal (period→event) | Yes | Yes | No | No | No | Yes |
| Psychological observations on events | No | No | Qualitative | No | No | Yes (psych blocks) |
| Cognitives distinct from events | No | No | Yes (Level 2) | Partial (opinions) | Yes (beliefs) | Yes (cognitive blocks) |
| Cognitive temporal scope | No | No | Qualitative | Confidence decay | Revision history | Structural (cognitive.periods) |
| Cross-cutting themes | No | No | Yes (agency/communion) | No | No | Yes (theme blocks) |
| Entity relationships evolving | Bio CRM partial | No | No | No | No | Yes |
| Computed appraisal overlay | No | No | No | No | No | Yes |
| Compiles to runtime | No | Is runtime | No | No | Is runtime | Yes |

---

## 2. Event Ontologies — Temporal Hierarchy

### 2.1 CIDOC-CRM and Bio CRM

**Source:** Doerr, M. (2003). The CIDOC Conceptual Reference Model: An Ontological Approach to Semantic
Interoperability of Metadata. *AI Magazine*, 24(3). ISO 21127:2014. Bio CRM extension: Tuominen, J.,
Hyvönen, E., Leskinen, P. (2017).

**What BioML lifts:** The temporal hierarchy. CIDOC-CRM's `E2 Temporal Entity → E4 Period → E5 Event`
is the structural ancestor of BioML's `@period → @event` nesting. Bio CRM's distinction between
enduring entities (persons, places) and perduring entities (events, periods) maps to BioML's
`@entity` vs `@event`/`@period` block types.

**Where BioML diverges:** CIDOC-CRM models what happened to cultural artefacts. It has no inner life —
no psychological observations, no felt states, no cognitives. BioML attaches `psych` blocks to
events and entities, adding a psychological layer that CIDOC-CRM explicitly excludes from scope.

**Status:** Structural influence, not direct dependency. BioML does not import CIDOC-CRM classes or
use its formal ontology. The hierarchical temporal pattern is common enough that independent invention
is plausible, but CIDOC-CRM is the most rigorous prior formalization.

### 2.2 LODE and Biography Light Ontology

**Source:** Shaw, R., Troncy, R., Hardman, L. (2009). LODE: Linking Open Descriptions of Events.
*ASWC 2009*. Biography Light Ontology extends LODE for health, relationship, and migration events.

**What BioML lifts:** Nothing directly. LODE's 4W model (What/When/Where/Who) is simpler than BioML's
event structure, which adds `relates`, `participants` with roles, `psych` blocks, `grounds`, and
`computed` appraisal overlays.

**Where BioML diverges:** LODE is an interlingua for mapping between event ontologies. BioML is a
first-class representation, not a bridge format. LODE's event decomposition is flat; BioML's is
hierarchical with nested periods and sub-periods.

### 2.3 SEM and EventKG

**Source:** van Hage, W.R., Malaisé, V., Segers, R., Hollink, L., Schreiber, G. (2011). Design and
Use of the Simple Event Model (SEM). *Journal of Web Semantics*. EventKG: Gottschalk, S., Demidova,
E. (2019). EventKG — A Multilingual Event-centric Temporal Knowledge Graph.

**What BioML lifts:** Nothing directly. SEM is a purely factual event graph (690K events in EventKG).
No psychological layer, no cognitives, no themes.

**Noted for:** EventKG's scale (biographical timelines for thousands of people) demonstrates that
event-centric biographical representations can be built at scale. BioML is currently single-subject;
EventKG shows the pattern generalises.

---

## 3. Autobiographical Memory Architecture

### 3.1 Conway & Pleydell-Pearce Self-Memory System

**Source:** Conway, M.A., Pleydell-Pearce, C.W. (2000). The construction of autobiographical memories
in the self-memory system. *Psychological Review*, 107(2), 261-288. Implemented in computational form
by various AAAI AIIDE papers.

**What BioML lifts:** The three-level memory hierarchy — lifetime periods → general events → event-specific
knowledge. This maps directly to BioML's `@period → @event → psych/participant` nesting. The Conway model
provides psychological grounding for why this hierarchy exists: it reflects how humans actually organise
autobiographical memory, with lifetime periods as the highest level of organisation.

**Where BioML diverges:** Conway's model is a retrieval architecture — it describes how memories are
accessed, not what they contain. BioML is a content model — it specifies the full structure of each
memory including psychological observations, appraisal values, entity relationships, and confidence
provenance. Conway also has no concept of cognitives (beliefs, goals, fears) as distinct from episodic
memories.

**Status:** Structural influence. BioML's period→event hierarchy is grounded in Conway's empirically
validated claim that this is how autobiographical memory is naturally organised.

---

## 4. Narrative Identity — McAdams

### 4.1 Core Model

**Source:** McAdams, D.P. (1993). *The Stories We Live By: Personal Myths and the Making of the Self*.
McAdams, D.P. (2001). The psychology of life stories. *Review of General Psychology*, 5(2), 100-122.
McAdams, D.P. (2006). *The Redemptive Self: Stories Americans Live By*. Extensions: McLean, K.C.,
Pasupathi, M., Pals, J.L. (2007). Selves creating stories creating selves.

**Verification depth:** McAdams' coding manuals and published taxonomy were found via web search.
Structural details from published coding dimensions. Full texts not read in this session.

### 4.2 Three-Level Personality Model

McAdams proposes three levels of personality, each capturing a different kind of information:

| Level | What it captures | BioML equivalent |
|---|---|---|
| **Level 1: Dispositional traits** | Big Five, stable tendencies | `@personality` block (facets, disposition axes) |
| **Level 2: Characteristic adaptations** | Goals, motives, coping strategies, values, schemas | `@cognitive` blocks (goal, belief, fear), psych `mechanisms` |
| **Level 3: Narrative identity** | Life story, redemption sequences, imagoes, themes | The BioML document itself — the whole structure |

**What BioML lifts:** The insight that personality requires all three levels. Traits alone are
insufficient; you need the motivational layer (characteristic adaptations) and the narrative layer
(life story). BioML's structure embodies this: `@personality` for traits, `@cognitive` for adaptations,
and the event/period/theme hierarchy for narrative identity.

**Where BioML diverges:** McAdams' three levels are a theoretical framework with qualitative coding.
BioML operationalises them computationally — traits compile to CAPS parameters, adaptations compile to
BDI structures, narrative compiles to episodic memories with appraisal overlays. McAdams never
proposed computational implementation.

### 4.3 Nuclear Episode Classification

McAdams' Life Story Interview classifies key scenes into eight types:

| Episode type | Definition | BioML current mapping | Potential mapping |
|---|---|---|---|
| **High point** | Most wonderful moment | No equivalent | `event-type` value or secondary axis |
| **Low point** | Most distressing moment | No equivalent | `event-type` value or secondary axis |
| **Turning point** | Fundamental identity shift | `formative-experience` (partial) | More specific than formative-experience |
| **Earliest positive memory** | First prominent positive childhood recollection | No equivalent | `developmental-period: childhood` + valence |
| **Earliest negative memory** | First prominent negative childhood recollection | No equivalent | Same |
| **Vivid adult memory** | Significant adult scene | Standard event | Already covered |
| **Wisdom event** | Displayed profound judgment | No equivalent | New `event-type` value |
| **Moral/spiritual event** | Ethical dilemma or spiritual awakening | No equivalent | New `event-type` value |

**Status:** Not yet adopted. BioML's `event-type` taxonomy (observation, action, outcome,
formative-experience, reflection, mood-snapshot) was designed for extraction classification, not
narrative significance. McAdams' episode types classify *significance*, which is an orthogonal axis.

**Recommendation:** Add a `narrative-role` attribute alongside `event-type` rather than conflating the
two axes. An event can be an `action` (what kind) that is also a `turning-point` (how significant).

### 4.4 Agency and Communion Themes

Two master themes scored independently per episode, each with four sub-themes:

**Agency:** Self-mastery, Status/victory, Achievement/responsibility, Empowerment
**Communion:** Love/friendship, Dialogue, Caring/help, Unity/togetherness

**What BioML could lift:** These are well-established coding dimensions with published reliability
data. They could map to event-level attributes: `agency-themes` and `communion-themes`, each a
comma-separated list of active sub-themes.

**Current BioML coverage:** Psych blocks capture `felt` states and `mechanisms` but have no
agency/communion classification. The concepts are implicitly present in event descriptions but not
formally tagged.

**Status:** Not yet adopted. Strong candidate for future enrichment — either during BioML authoring
(LLM classification) or as a consolidation phase that retrospectively classifies existing events.

### 4.5 Redemption and Contamination Sequences

**Redemption:** Narrative arc from negative state → positive outcome. Subtypes: sacrifice, recovery,
growth, learning, atonement. Three bonus categories: enhanced agency, enhanced communion, ultimate
concerns.

**Contamination:** Positive state → overwhelmingly negative outcome, left unredeemed.

**What BioML could lift:** This classifies the *arc* of an event or event sequence, not the event
type. BioML psych blocks already describe arcs narratively in the `pattern` field (e.g., "literary
expectation → lived experience → expectation exceeded → deepened commitment"). A formal
`narrative-arc: redemption` or `narrative-arc: contamination` tag would make these searchable and
aggregable.

**Status:** Not yet adopted. The `pattern` field carries this information implicitly. Formalising it
requires either LLM classification during authoring or a post-hoc classifier.

### 4.6 Imagoes

Idealized self-personifications — the inner cast of characters a person uses to represent aspects of
themselves. Examples: the warrior, the caretaker, the teacher, the survivor. McAdams argues that
adults integrate divergent social roles into imagoes in early adulthood.

**What BioML could lift:** An imago is not a trait (Level 1), not a goal or belief (Level 2), but a
narrative self-character (Level 3). It sits between personality facets and cognitives. An agent
might have a "the scientist" imago and a "the father" imago that activate in different contexts.

**Current BioML coverage:** No equivalent. The closest is `@cognitive kind: reflection` but imagoes
are not reflections — they are active self-representations that shape behaviour.

**Status:** Not yet adopted. Could be `@cognitive kind: imago` or a new top-level block type. Worth
exploring as part of the cognitive pipeline's identity model. See also the Psyche naming work (#1381).

### 4.7 Autobiographical Reasoning Spectrum

McAdams and McLean identify a spectrum of meaning-making applied to past events:

| Level | Description | Consolidation pipeline equivalent |
|---|---|---|
| **Simple recall** | Factual recounting | Raw memory, no consolidation |
| **Lesson** | "I learned that..." | Reflection memory derived from experience |
| **Perspective shift** | Changed how I see things | Theme discovery |
| **Characterological growth** | "This made me who I am" | Formative experience → personality integration |

**What BioML could lift:** This spectrum maps to consolidation maturity. Raw memories start as simple
recall; gestation phases progressively integrate them into lessons, perspective shifts, and identity-
level growth. The spectrum could classify where a memory sits in its consolidation journey.

**Status:** Conceptual alignment with existing consolidation pipeline. Not yet formalised as a
classification axis.

### 4.8 Generativity Script

The anticipated future chapter — how the person plans to contribute to the next generation. Not yet
lived but already imagined. Revised repeatedly through midlife.

**Status:** Not yet adopted. Could be `@cognitive kind: generativity-script`. Richer than `@goal` —
it's an imagined narrative arc, not a single objective.

---

## 5. Agent Memory Architectures

### 5.1 Hindsight

**Source:** Dec 2025, agent memory architecture. Found via web search; read from summary and
architectural descriptions. Full paper not verified against arXiv.

**Architecture:** Four network types — world facts, experiences, entity summaries, opinion network.
CARA personality conditioning (Skepticism, Literalism, Empathy, Bias Strength). Four-way parallel
retrieval with RRF fusion.

**What BioML could lift:**

| Concept | Description | CaseHub status |
|---|---|---|
| **Opinion confidence trajectory** | Beliefs with confidence that shifts as events corroborate (+α), weaken (−α), or contradict (−2α) | CaseHub has static confidence (stated/inferred/speculated). Dynamic confidence evolution is a natural extension |
| **Graph spreading activation** | Traverse entity/causal edges from semantic hits to pull in structurally related memories | CaseHub's RAG does RRF fusion (dense+sparse+BM25) but not graph spreading. Orthogonal improvement |
| **Temporal link decay** | `w = exp(−Δt/σ)` between temporally close memories | Not in CaseHub. Could weight retrieval relevance |
| **CARA personality verbalization** | Convert numeric disposition into natural language behavioral description injected into prompts | CaseHub has disposition axes; verbalization into prompts is done by the cognitive pipeline's brief builder |
| **Causal edge types** | `causes`, `caused_by`, `enables`, `prevents` between events | CaseHub's mindmap edges are relational but don't encode causation between events |

**Where BioML diverges:** Hindsight is a runtime memory system — flat temporal model, no biographical
hierarchy, no psychological observations on events, no developmental periods, no themes. BioML is a
biographical metamodel that compiles to a runtime. Different purpose, different granularity.

### 5.2 Kumiho

**Source:** Mar 2026, graph-native cognitive memory with formal belief revision. Found via web search.

**Architecture:** Dual-store (Redis working memory → Neo4j long-term graph). Node types: conversation,
decision, fact, reflection, error, action, instruction, bundle. Six edge types for provenance.

**What BioML could lift:**

| Concept | Description | CaseHub status |
|---|---|---|
| **Prospective indexing** | At write time, generate hypothetical future queries where this memory would be relevant. Bridges the cue-trigger semantic gap | Not in CaseHub. Could be added during BioML compilation or consolidation |
| **Formal AGM belief revision** | Proves property graph satisfies AGM postulates using immutable revision nodes with mutable tag pointers | CaseHub's BioML has `supersededBy` in BlockMeta — structurally similar but not formally verified against AGM |
| **Typed dependency edges** | `Depends_On`, `Derived_From`, `Supersedes`, `Referenced`, `Contains`, `Created_From` | Richer than CaseHub's current edge vocabulary. `Depends_On` (target invalidated → source unreliable) is valuable |
| **Event extraction with causal consequences** | Structured events preserving causal chains that narrative compression drops | CaseHub already does this more richly via psych blocks |

**Where BioML diverges:** Kumiho is a conversation memory system with no biographical hierarchy, no
psychological observations, no cognitives with temporal scope, no personality model. Different domain.

---

## 6. What Is Novel in BioML

After surveying the literature, the following BioML features have no direct precedent:

### 6.1 Psych Blocks as Structured Observations on Events

No existing model attaches structured psychological observations (felt states, behavioural patterns,
causal mechanisms, triggers, contrasts) to specific events within a hierarchical temporal structure.
McAdams codes agency/communion per episode but uses a simple binary score, not multi-dimensional
structured annotations. CIDOC-CRM has no psychological layer. Agent memory systems store emotional
valence but not the causal mechanism that produced it.

BioML's `psych` block — with `felt`, `patterns`, `mechanisms`, `behavioral`, `triggers`, `contrasts`,
and a `computed` overlay — is a novel contribution.

### 6.2 Cognitive Temporal Scope via Structural Nesting

Hindsight's opinions have confidence decay. Kumiho's beliefs have revision history. McAdams'
themes are qualitatively coded. None of these represent cognitive temporal scope structurally — a
belief that *contains* periods with events, representing the time span over which it was held and
the events that occurred within it.

BioML's `@cognitive` blocks with `periods` (a cognitive that contains its own temporal sub-structure)
is structurally novel. The format does not currently compile these nested periods, but the
representational capacity is unique.

### 6.3 Compilation from Biographical Record to Runtime Connectome

No surveyed system compiles a biographical document into a runtime cognitive architecture. Agent memory
systems *are* the runtime. Event ontologies are static knowledge graphs. Narrative identity is a
qualitative coding framework.

BioML's compile step — `BiomlCompiler` producing MindMap nodes, edges, and episodic memories with
CARMA appraisal values from a versioned, diffable, reviewable document — is a novel contribution.
The calibration loop (measuring divergence between recompiled and lived connectomes) is a further
novel step.

### 6.4 Multi-Resolution with Linked Prose Supplements

The dual representation — structured BioML always loaded, linked prose supplements providing depth
on demand — has no precedent in surveyed literature. Event ontologies are purely structured. Narrative
identity is purely prose. No system combines both with explicit linking.

---

## 7. Adoption Roadmap

Concepts from the literature that are candidates for adoption into BioML, ordered by value and
feasibility:

### Near-term (could influence current work)

| Concept | Source | How it maps |
|---|---|---|
| `narrative-role` axis (high-point, low-point, turning-point) | McAdams §4.3 | New event attribute, orthogonal to `event-type` |
| Autobiographical reasoning spectrum | McAdams §4.7 | Consolidation maturity classifier |
| Causal edge types | Hindsight §5.1 | New edge types in MindMap |

### Medium-term (enrichment phases or pipeline extensions)

| Concept | Source | How it maps |
|---|---|---|
| Agency/communion sub-themes | McAdams §4.4 | Event-level attributes, LLM-classified |
| Redemption/contamination sequence tags | McAdams §4.5 | Event or sequence-level attribute |
| Prospective indexing | Kumiho §5.2 | Memory retrieval enhancement |
| Opinion confidence trajectory | Hindsight §5.1 | Dynamic confidence on cognitive blocks |
| Graph spreading activation | Hindsight §5.1 | RAG retrieval enhancement |

### Long-term (new capabilities)

| Concept | Source | How it maps |
|---|---|---|
| Imagoes (self-personifications) | McAdams §4.6 | New cognitive kind or block type |
| Generativity script | McAdams §4.8 | New cognitive kind |
| Formal AGM belief revision | Kumiho §5.2 | Consolidation pipeline formalization |
| Narrative coherence metric | McAdams (coding) | Quality metric for consolidated life story |

---

## 8. Terminology Register

BioML classifies biographical content by *temporal semantics* — how each content type relates to
time. This taxonomy is novel (§6); no surveyed model uses this axis. The terms below are BioML's
own, each grounded via citation rather than by borrowing a term from a different conceptual axis.

| BioML term | Block type | Definition | Temporal semantics | Literature grounding | Why this term |
|---|---|---|---|---|---|
| **Events** | `@event`, `@period` | Episodes and the psychological observations attached to them | Temporal *moments* — dates inherited through Conway's hierarchy | Conway (2000): "general events," "event-specific knowledge." CIDOC-CRM: `E5 Event`. | Matches BioML's `@event` block type and universal usage across all cited sources. |
| **Cognitives** | `@cognitive` | Goals, beliefs, fears, coping strategies, self-representations (imagoes) | Temporal *scope*, no *moment* — the person held this during a life phase, but it has no specific date | Primarily McAdams Level 2: "characteristic adaptations" (goals, motives, values, schemas). Also includes Level 3 imagoes, which share the same temporal behaviour. | Matches BioML's `@cognitive` block type. "Characteristic adaptations" (McAdams) is the closest literature term but excludes imagoes and belongs to a personality-level axis, not a temporal-semantics axis. |
| **Themes** | `@theme` | Cross-cutting narrative patterns that manifest across events and periods | *Span* — not bound to any one event; patterns visible across the whole life story | McAdams Level 3: "thematic lines" — agency themes (self-mastery, empowerment) and communion themes (love, belonging). | McAdams uses "themes" freely (agency themes, communion themes). Matches BioML's `@theme` block type. |

**Terms considered and rejected:**

| Rejected term | For | Reason |
|---|---|---|
| Happenings | Events | No literature source uses "happenings" as a technical term. Informal shorthand that propagated into specs. |
| Stances | Cognitives | No literature grounding. Covered McAdams Levels 1-2 loosely but was never defined. |
| Characteristic adaptations | Cognitives | McAdams' Level 2 term. Correct for personality structure but wrong axis for temporal semantics. Excludes imagoes (Level 3). Heavy register that clashes with "events" and "themes." |
| Thematic lines | Themes | McAdams' formal compound. Unnecessarily heavy when "themes" is already McAdams' own word. |
| Redemption arcs | Redemption sequences | McAdams uses "sequences" not "arcs." |

**Terms borrowed directly from the literature (no change needed):**

| Term | Source | Used for |
|---|---|---|
| Nuclear episodes | McAdams (1993) | High-point, low-point, turning-point scenes |
| Agency themes / communion themes | McAdams (1993, 2001) | Coding dimensions scored per episode |
| Imagoes | McAdams (1993) | Idealised self-personifications |
| Generativity script | McAdams (2006) | Imagined future arc of contribution |
| Redemption sequences / contamination sequences | McAdams (2006) | Narrative arc patterns |
| Lifetime periods / general events / ESK | Conway & Pleydell-Pearce (2000) | Three-level autobiographical memory hierarchy |
| Dispositional traits | McAdams (2001) | Level 1 personality (Big Five) |
| Characteristic adaptations | McAdams (2001) | Level 2 personality (used in McAdams mapping, not as BioML content category) |
| Narrative identity | McAdams (2001) | Level 3 personality |
| Autobiographical reasoning | McAdams & McLean (2007) | Meaning-making spectrum |

---

## 9. References

- Anderson, J.R. (2007). *How Can the Human Mind Occur in the Physical Universe?* Oxford University Press.
- Conway, M.A., Pleydell-Pearce, C.W. (2000). The construction of autobiographical memories in the self-memory system. *Psychological Review*, 107(2), 261-288.
- Doerr, M. (2003). The CIDOC Conceptual Reference Model. *AI Magazine*, 24(3). ISO 21127:2014.
- Gottschalk, S., Demidova, E. (2019). EventKG — A Multilingual Event-centric Temporal Knowledge Graph.
- McAdams, D.P. (1993). *The Stories We Live By: Personal Myths and the Making of the Self*. Guilford Press.
- McAdams, D.P. (2001). The psychology of life stories. *Review of General Psychology*, 5(2), 100-122.
- McAdams, D.P. (2006). *The Redemptive Self: Stories Americans Live By*. Oxford University Press.
- McLean, K.C., Pasupathi, M., Pals, J.L. (2007). Selves creating stories creating selves. *Personality and Social Psychology Review*, 11(3), 262-278.
- Shaw, R., Troncy, R., Hardman, L. (2009). LODE: Linking Open Descriptions of Events. *ASWC 2009*.
- Tuominen, J., Hyvönen, E., Leskinen, P. (2017). Bio CRM: A Data Model for Representing Biographical Data for Prosopographical Research. *BD 2017*.
- van Hage, W.R., Malaisé, V., Segers, R., Hollink, L., Schreiber, G. (2011). Design and Use of the Simple Event Model (SEM). *Journal of Web Semantics*.
- Hindsight (Dec 2025). Agent memory architecture with opinion networks and CARA personality conditioning. *Source: web search summary; full paper not verified.*
- Kumiho (Mar 2026). Graph-native cognitive memory with formal belief revision. *Source: web search summary; full paper not verified.*
