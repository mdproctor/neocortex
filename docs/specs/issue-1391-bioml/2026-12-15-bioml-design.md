# BioML: Structured Cognitive Model Format

## Problem

The current generation pipeline writes prose biography, then extracts entities and relationships from it, then compiles a knowledge graph. Two lossy encode/decode steps:

1. Prose authoring encodes knowledge into narrative — the LLM picks entities that serve the story and silently drops ones that don't fit (31.8% coverage of checklist entities in unguided prose).
2. Extraction decodes narrative back into structured data — parsing prose to recover what was encoded.

Both writer and reader are LLMs. Prose is an unnecessary intermediate optimised for neither.

## Solution

BioML is a structured markup language for representing a character's identity, relationships, psychological patterns, and life events. It is the portable representation of a mind.

### Core properties

- **Persistent source of truth** — stored in the repository, versioned, diffable, reviewable. Starts as authored biography, grows through the import loop, optionally receives stream updates from the living agent.
- **Compiles to the connectome** — deterministic compilation to MindMap nodes, edges, and experience memories. The connectome is the ephemeral runtime form; BioML is what persists.
- **Multi-resolution** — core BioML is structured and always loaded. Linked prose supplements provide depth on demand, matching Psyche's consolidation hierarchy.
- **Layered psychological vocabulary** — human-readable annotations (what the LLM generates) plus a computed overlay (what the pipeline reads). No lossy interpretation step.
- **Sufficient for behavioral restoration** — an enriched BioML can restore a behaviorally equivalent agent without a connectome snapshot. The snapshot exists for exact numerical replay (scientific use) but is not required for normal operation.

## BioML and the Connectome

BioML and the connectome serve different purposes:

| | BioML | Connectome |
|---|---|---|
| **Purpose** | Life record — what happened | Current mind — what's held now |
| **Information** | Complete, never forgets | Deliberately lossy (merges, forgetting, decay) |
| **Persistence** | Stored, versioned | Ephemeral, compiled from BioML |
| **Growth** | Append-mostly via import loop and stream updates | Evolves through cognitive processing |
| **Restoration** | Compile → fresh connectome (good enough) | AgentSnapshot → exact replay (optional) |

The import loop converges BioML toward completeness:

1. Inventory → generate BioML + prose supplements
2. Compile BioML → initial connectome
3. Gestation phases run → discover gaps, contradictions, merge candidates
4. Gaps feed back → enrich BioML
5. Re-compile → richer connectome
6. Loop until convergence

### Stream updates

When the agent lives, significant events and useful computed data optionally stream back to BioML during connectome save:

- Behavioral attractors CAPS settled to → entity-level psych annotations
- Trust and familiarity values → relationship annotations
- Graduated experience propositions → new event entries
- Evidence weight from CAPS learning → epistemic metadata

What does NOT stream back: access frequency counters, merge detection internals, consolidation scheduling state, community summary hashes.

### Evidence weight continuum

BioML entries carry evidence weight on a continuum:

| Level | Source | Example |
|---|---|---|
| **Declared** | Heuristic from confidence + source count | Biographical entity with 3 cited sources |
| **Partially computed** | After import loop gestation cycles | CAPS has settled on biographical data |
| **Fully computed** | From lived experience with real CAPS precision | 200 interactions with real precision history |

The connectome treats all three the same. The provenance layer records which kind it is. Each save-and-enrich cycle narrows the round-trip gap — recompiling from enriched BioML produces an agent closer to where the lived agent was.

### Restoration tiers

1. **BioML alone** — good enough for most use (fork, transfer, restart). Gestation converges the compiled connectome.
2. **BioML + calibrated annotations** — experimentally tuned for minimal behavioral divergence. The production sweet spot.
3. **Full connectome snapshot** — exact numerical replay for scientific reproducibility. Optional.

The calibration loop — measuring divergence between recompiled and lived connectomes, then adjusting what BioML captures — is a research contribution. It reveals which state is load-bearing for behavior and which is implementation noise.

## Format Specification

### Syntax

Custom indentation-based DSL. `@` markers delineate blocks; indentation provides scoping. No curly braces. Nesting depth is at most 4 levels (entity → period → psych → computed).

```
@marker name
  key: value
  key: value1, value2
  key: [value1, "value with spaces", value3]
  
  @nested-marker name
    key: value
```

Multi-line text values use continuation indentation:

```
  description:
    First line of description continues
    onto subsequent lines at the same indent.
```

### Document header

```
@bioml
  version: 1
  subject: charles-darwin
  subject-name: "Charles Robert Darwin"
  created: 2026-12-15
  layer: 0
  sources: darwin-autobiography, darwin-correspondence, beagle-diary
```

### Pipeline status

A metadata block that records pipeline progress. Excluded from block-id uniqueness, layer/supersession, and compilation. Used by D4 tier detectability to determine the restoration tier of the document.

```
@pipeline-status
  seed: complete
  seed-restructure: complete
  cycle-1: complete
  cycle-2: complete
  cycle-3: pending
  cycle-4: not-started
```

### Entity blocks

Entities describe who or what something is — standing identity, personality, and accumulated psychological patterns.

```
@entity sulivan
  type: person
  canonical: "Bartholomew James Sulivan"
  aliases: [Sulivan, "B.J. Sulivan"]
  confidence: stated
  source: beagle-diary, darwin-correspondence
```

**Entity types:** `person`, `place`, `organisation`, `concept`, `project`, `activity`, `goal`.

Entities compile to MindMap nodes in the corresponding subgraph type.

### Personality block

Declared on the subject's entity or as a standalone block. Compiles to personality-facet, attachment-style, and disposition initialization.

```
@personality darwin
  disposition:
    openness: high
    conscientiousness: measured
    agreeableness: high
    neuroticism: moderate
    extraversion: low

  attachment: secure, anxiety=0.2, avoidance=0.3

  facets:
    anxiousness: 55
    intellectual-curiosity: 92
    emotional-lability: 40
    withdrawal: 60
    intimacy-avoidance: 45
```

### Period blocks

Periods provide hierarchical temporal organisation. They nest within each other and contain events. Periods can also appear within entity blocks for entity-scoped annotations (roles, relationships that span a period).

```
@period beagle-voyage (1831-1836)
  description: Five-year circumnavigation on HMS Beagle

  @period beagle-south-america (1832-1835)
    description: Survey of South American coastline

    @event bahia-arrival
      ...

    @event punta-alta-fossils
      ...
```

### Event blocks

Events describe what happened. They are the natural multi-entity organising structure — an event is described once with per-participant perspectives.

```
@event slavery-argument
  when: 1833
  where: bahia
  source: darwin-autobiography
  confidence: stated
  relates: wedgwood-abolitionism, fitzroy-origin-break
  expand: slavery-argument.supplement.md

  description:
    Darwin challenged FitzRoy's defence of slavery at dinner.
    FitzRoy banished him from the captain's table.
    Other officers rallied around Darwin.
    FitzRoy apologised within hours.

  @participant darwin
    role: challenger
    psych
      felt: outraged, morally-certain, shaken
      mechanism: moral-conviction → rare-confrontation
                 confrontation-cost → lifelong-controversy-aversion
      pattern: conflict-avoidance-override
      contrast: every-other-disagreement(suppressed)
      trigger: witnessing-human-cruelty

  @participant fitzroy
    role: defender
    psych
      felt: challenged, explosive, contrite
      mechanism: authority-questioned → volcanic-anger → rapid-contrition
      pattern: volatile-authority

  grounds: darwin(conflict-avoidant), fitzroy(volatile)
```

**Event fields:**
- `when:` — date or date range
- `where:` — location (references a place entity)
- `source:` — provenance
- `confidence:` — STATED, INFERRED, SPECULATED
- `relates:` — cross-cutting links to other events (compiled to edges)
- `expand:` — link to prose supplement file
- `description:` — brief factual description, enough for LLM appraisal
- `grounds:` — entity-level patterns this event is evidence for

**Participant blocks** nest within events. Each participant gets its own psych annotations — the same event is experienced differently by different people.

Events compile to experience memories (one per participant) in the connectome.

### Relationship syntax

Inline relationships use `>` within entity or participant blocks:

```
> friend-of darwin
> colleague-of darwin
> captain-of darwin { evolution: deteriorating }
```

The optional `{ }` carries relationship metadata. Relationships compile to MindMap edges.

### Supersession and anchoring

Blocks carry optional supersession fields for layered anchored consolidation (D11):

- `superseded-by: <block-id>` — on the original block, marks it as replaced by the named canonical block
- `replaces: [<block-id>, ...]` — on the canonical block, lists the blocks it replaced

**Block-id format:** `type:name` (e.g., `event:slavery-argument`). Within-type uniqueness is enforced at parse time.

Compilation skips superseded blocks — only canonical blocks (those without a `superseded-by:` field) compile to connectome nodes. This maps to `MindMapStore.supersede()` semantics.

```
@event slavery-argument-v1
  superseded-by: event:slavery-argument
  when: 1833
  ...

@event slavery-argument
  replaces: [event:slavery-argument-v1, event:slavery-argument-v2]
  when: 1833
  ...
```

The Seed Restructure phase (D13) is the exclusive writer of supersession anchors for layer 0 content. Later cycles use annotation enrichment (adding sub-blocks) rather than content supersession.

### Psychological annotations (psych blocks)

Psych blocks appear on entities (standing patterns), participants (event-specific responses), and periods (phase-of-life patterns). They use the layered vocabulary:

**Human-readable layer** (generated by LLM):

| Field | Maps to | Purpose |
|---|---|---|
| `felt:` | Mood/emotion subsystem | Emotional response |
| `pattern:` | CAPS personality patterns | Recurring behavioral pattern |
| `mechanism:` | CARMA appraisal chains | Causal psychological process |
| `behavioral:` | Behavioral synthesis | Observable behavior |
| `contrast:` | Relationship differentiation | How this differs from other relationships |
| `trigger:` | Situation classification | What activates this pattern |
| `evolution:` | Temporal state transitions | How this changed over time |

**Computed overlay** (added by compiler, refined by import loop and stream updates):

```
    psych
      felt: respected, relaxed, safe
      mechanism: practical-competence → mutual-respect

      computed
        appraisal: conduciveness=0.7 control=0.6 norm-compat=0.8
        emotion: admiration(0.6) liking(0.7)
        caps-input: low-threat, social-reward
        evidence-weight: declared
```

The human-readable layer stays as documentation. The computed overlay is what the pipeline reads. The computed overlay is primarily produced by **Cycle 3** annotation (D16), which reads prose in context and writes overlays with full psychological vocabulary. When no computed overlay exists AND no Cycle 3 pass has run (e.g., hand-authored or externally imported BioML), the compiler invokes the LLM once to map human-readable annotations to pipeline vocabulary — this is a **legacy fallback**, not the normal path.

### Cognitive entries

Beliefs, goals, fears, intentions, and predictions are top-level blocks linked to their holder:

```
@belief species-mutability
  content: "Species are not immutable"
  holder: charles-darwin
  confidence: stated
  evidence-weight: heavy
  source: beagle-observations, galapagos-finches

  @period beagle-voyage (1831-1836)
    strength: tentative
    psych
      felt: excited, uncertain, intellectually-dangerous
      mechanism: accumulating-evidence → growing-conviction

  @period down-house (1842-1882)
    strength: certain
```

Cognitive entries compile to nodes in the COGNITIVE subgraph with `cognitiveKind` property and `holds-X` edges to the holder.

### Theme blocks

`@theme` is a first-class top-level block type. Themes are cross-cutting narrative patterns discovered in cycles 1-2 (D15) — they are NOT generated in the seed. The seed generates episodes; gestation discovers what connects them.

**Fields:**
- `type:` — `wound`, `drive`, `tension`, `muse`
- `description:` — prose description of the cross-cutting pattern
- `manifests-in:` — list of event block-ids where this theme appears
- `relates:` — links to other themes or events
- `evidence-weight:` — declared / partially-computed / fully-computed

`@wound`, `@tension`, `@drive`, `@muse` are convenience aliases for `@theme type: <type>`.

Theme blocks can receive `psych` sub-blocks in Cycle 3 annotation. Theme-level psych annotations describe the psychological mechanism of the cross-cutting pattern (e.g., how conflict-avoidance operates as a coping strategy), rather than a specific event response.

```
@theme conflict-avoidance
  type: wound
  description:
    Darwin's systematic avoidance of interpersonal conflict,
    rooted in the slavery argument with FitzRoy and reinforced
    by every subsequent controversy.
  manifests-in: [event:slavery-argument, event:publication-delay, event:wallace-crisis]
  relates: [theme:intellectual-courage]
  evidence-weight: partially-computed

  psych
    pattern: confrontation-trigger → withdrawal → proxy-communication
    mechanism: early-trauma-reinforcement → generalised-avoidance

    computed
      caps-input: [high-threat, social-conflict]
      emotion: {anxiety: 0.7, guilt: 0.3}
```

Theme blocks compile to recurring-thought scoring patterns in the cognitive subgraph.

### Prose supplements

Linked from events or periods via `expand:`. Standard prose files — factual accounts consumed as text by LLM appraisal when depth is needed. Not parsed structurally.

Stored alongside the BioML file:

```
biographies/darwin/
  darwin.bioml              # core structured document
  supplements/
    slavery-argument.md     # prose expansion for the event
    bahia-arrival.md
    punta-alta-fossils.md
```

Supplements correspond to the raw experience memory level in Psyche's consolidation hierarchy:

| Psyche level | BioML equivalent |
|---|---|
| Behavioral attractor | Entity-level `psych` pattern |
| Community summary | Period-level description |
| Graduated cognitive node | Event `description` |
| Raw experience memory | Linked prose supplement |
| Source material | `source:` references |

## Compilation

The BioML compiler is a Java class that reads a BioML document and produces connectome entries:

| BioML block | Compiles to |
|---|---|
| `@entity` | MindMap node in typed subgraph |
| `@personality` | personality-facet, attachment-style nodes; CAPS disposition initialization |
| `@period` | Temporal metadata on nodes |
| `@event` + `@participant` | Experience memory per participant |
| `>` relationships | MindMap edges |
| `psych computed` | PAD values, cognitive nodes, CAPS input state |
| `@belief`, `@goal`, `@fear` | Cognitive subgraph nodes with `holds-X` edges |
| `@theme` | Recurring-thought scoring patterns in cognitive subgraph |
| `confidence` + `evidence-weight` | Confidence origin and value on nodes |
| `@pipeline-status` | Not compiled — metadata only |
| `superseded-by:` blocks | Skipped — only canonical blocks compile |

Compilation is deterministic from the computed overlay. The computed overlay is produced by Cycle 3 annotation; the compiler reads it without LLM invocation. For BioML without a Cycle 3 pass (hand-authored or externally imported), the compiler invokes the LLM once as a legacy fallback to map human-readable annotations to pipeline vocabulary.

## Generation Strategy

### Seed generation (D10, D13, D14)

The seed produces the initial BioML (layer 0) from the upstream inventory:

1. **Scope identification** — LLM identifies overlapping thematic scopes from inventory (D13). Bounded: max 12 scopes, overlap budget ≤ 3× timeline span, at least half must be period-bounded.
2. **Per-scope generation** — LLM writes exhaustive labelled prose (D14) per scope: `@event`, `@period`, `@entity` blocks with prose bodies, no `felt:`, `mechanism:`, or `computed` fields at seed time. Each scope is an independent LLM call with the full inventory as context.
3. **Schema validation (D17)** — mechanical strip of unknown fields, deviations cataloged for schema evolution. Known deviations handled by fix scripts.
4. **Seed Restructure phase (D13)** — mechanical duplicate pre-filter (timeline + entity overlap) → LLM merge review for genuine candidates → clean layer 0 with supersession anchors.
5. **Prose supplement generation (D9)** — one prose supplement per canonical event, post-merge. Generated from the same inventory sources as BioML events, anchored to canonical event IDs.

Cross-validation between BioML and prose supplements detects hallucination (BioML claims without prose grounding), coverage gaps (prose events without BioML entries), and contradictions.

### Cycle pipeline (D12, D15, D16)

After the seed, iterative cycles add layers at increasing abstraction:

1. **Compile** — BioML → initial connectome (deterministic)
2. **Cycles 1-2 (discovery loop)** — theme discovery from the compiled connectome graph (D15), not from raw BioML text. Produces `@theme`, `@wound`, `@tension`, `@drive`, `@muse` blocks. Converges when zero new theme-class blocks are added in the most recent iteration, or max 4 iterations reached.
3. **Cycle 3 (annotation)** — two ordered passes: event-level then theme-level. Adds `computed` overlays to existing blocks (annotation enrichment per D11 — no supersession). Produces a single BioML layer. The `@pipeline-status` header updates to `cycle-3: complete`.
4. **Cycle 4 (computation)** — CAPS settling on the compiled connectome. No BioML writes during the import loop. Produces connectome runtime state only (CAPS weights, PAD baseline, trust graph).

Targeted fixes: Cycle 3 may flag content gaps (interpretive gaps → targeted cycle 1-2 addition) or dangling references (validate against inventory → generate or flag hallucination). Each flag produces at most one LLM call and one new block.

The inventory remains a separate upstream input — it is the entity completeness checklist. BioML is what the LLM knows about those entities. The import loop fills in what the initial generation missed.

## Spike Status

The BioML spike (December 2026) validated the format with Darwin's Beagle SA period. See `DarwinBiomlSpikeTest` for the end-to-end proof of concept. The spike used the full structured DSL; the production format uses lightweight prose seed (D14) with annotation in later cycles.

## References

- casehubio/neocortex#1391 — BioML issue with original format proposal
- casehubio/neocortex#1388 — entity-first generation experiments (inventory, coverage, hallucination findings)
- casehubio/neocortex#1389 — multi-pass inventory pipeline
- `generation-pipeline/src/main/java/io/casehub/neocortex/generation/GenerationPipeline.java` — current extraction pipeline
- `generation-pipeline/src/main/java/io/casehub/neocortex/generation/EntityFirstGenerator.java` — inventory generation prompt
- `biographies/darwin/inventory-entity-focused.json` — 330-entity inventory
- `biographies/darwin/beagle-sa-guided.md` — prose baseline for comparison
- `docs/guides/contributor-guide.md` §Cognition Pipeline Internals — CAPS, appraisal, consolidation
- `docs/guides/contributor-guide.md` §Knowledge Model Internals — MindMap node hierarchy
- `docs/guides/consumer-guide.md` §What a host must call — cognitive pipeline inputs
- `cognition/src/main/resources/cognitive-pipeline-defaults.properties` — pipeline configuration
- Decisions: `specs/issue-1388-entity-first-generation/decisions.md` (D1–D17)
- casehubio/neocortex#1392 — BioML unified model (design evolution, outstanding work)
