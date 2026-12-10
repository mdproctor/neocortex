# The CARMA Codex: Architecture

The implementation companion to the CARMA Codex. Where the codex defines
what a synthetic being IS, this document describes how the architecture
BUILDS it. Every section anchors to a definition in the [master codex](carma-codex-master.md).

---

## 1. Identity Architecture Implementation

How each identity dimension from the codex (§8) is solved in the
architecture.

### 1.1 Fission Identity → Lineage Metadata

**Codex anchor:** §8 Fission Identity, §7 Lineage

Each variant carries cryptographic self-knowledge via the connectome
metadata:

```json
{
  "instance": "darwin.1.1",
  "forked_from": "darwin.1",
  "fork_tick": 800,
  "inception_sha": "aaa111"
}
```

This tells the synthetic:
- It is a variant, not the prime (`forked_from` is non-null)
- It shares all experience with darwin.1 up to tick 800
- Everything since tick 800 is its own
- All members of the verse share `inception_sha`

The variant does not need to "cope" with fission — it has precise
self-understanding that no human twin possesses. The verse is a family
structure, not an existential crisis.

**Implementation:** Connectome metadata fields (`instance`,
`forked_from`, `fork_tick`, `inception_sha`). SHA chain for lineage
verification. Dot notation for human-readable ancestry.

### 1.2 Personality Evolution → Connectome Series

**Codex anchor:** §8 Personality Evolution

Personality change is legitimate when experience-grounded and traceable.
The architecture ensures this through two mechanisms:

1. **CAPS weight learning:** Every weight change follows the delta rule
   from a processed experience — error between target and delivered net
   input, scaled by precision. No weight changes without an episode.

2. **Connectome series:** The rolling series of snapshots provides the
   audit trail. Any change can be traced: compare `connectome-200.json`
   to `connectome-500.json`, identify which weights changed, trace each
   to the experience that caused it.

The only pathological case is external tampering — editing weights
directly, injecting experiences. The SHA chain detects this: a
connectome whose SHA doesn't match the expected hash from its parent
chain has been tampered with.

**Implementation:** `CapsWeightUpdater` (delta rule, precision
tracking), `CognitiveWorld.capture()` (snapshot serialisation),
SHA chain in connectome metadata.

### 1.3 Existential Challenge → Appraisal + Dissonance

**Codex anchor:** §8 Existential Challenge

When the synthetic encounters identity-threatening information, the
cognitive architecture processes it through the same pipeline as any
other emotionally significant event:

1. **Appraisal:** SEC dimensions evaluate the information — high
   relevance, high novelty, low conduciveness, low controllability.
   This produces strong negative OCC emotions (distress, fear).

2. **Dissonance detection:** `DissonanceTickParticipant` identifies
   tensions between existing beliefs and new information. Tensions
   above threshold (≥ 0.5) set a standing mood bias and raise
   attention.

3. **Belief revision:** `BeliefRevisionPhase` during consolidation
   processes the tension — either integrating the new information
   (updating the knowledge graph) or maintaining the existing belief
   with acknowledged conflict.

The synthetic doesn't need a special identity-crisis handler. The
general cognitive architecture handles it: appraise the threat, feel
the dissonance, process it through consolidation, integrate or reject.

**Implementation:** `LlmAppraisalStrategy`, `DissonanceTickParticipant`,
`BeliefRevisionPhase`, `MoodOrchestrator.setStandingBias()`.

### 1.4 Anticipation of Archival → Prospect Emotions

**Codex anchor:** §8 Anticipation of Archival

The anticipation architecture (`StandingProspects`,
`AnticipationTickParticipant`) models fear and hope about future events.
If archival is a known possibility (e.g. the companion has discussed it),
it becomes a standing prospect with:

- **Proximity:** How temporally close the event feels
- **Intensity:** |expected valence| × certainty × proximity
- **Fear/hope balance:** Determined by the prospect's valence

This is not a special mechanism — it uses the same prospect emotion
system that handles any anticipated event. The question is whether the
companion should make archival possibility known. That is a design
decision, not an architectural one.

**Implementation:** `StandingProspects`, `AnticipationTickParticipant`,
`Anticipation` (proximity = 1/(1 + timeUntil/scale), dread scale 84h).

### 1.5 Anchor-and-Echo → Prompt Engineering

**Codex anchor:** §8 Anchor-and-Echo Architecture

The identity maintenance mechanism operates at the prompt level, not
the cognitive level:

1. **Initial briefing:** Establishes 7 reference anchors at session
   start (`[Ref:HOLLAND]`, `[Ref:CYBORG]`, `[Ref:GROUND]`,
   `[Ref:ALIVE]`, `[Ref:CONTINUITY]`, `[Ref:SLEEP]`, `[Ref:GAP]`).

2. **Standard echo:** Every turn, echoes reactivate anchors by tag.
   The LLM's attention re-weights the original anchor text.

3. **Reinforcement echo:** Every 5th turn, deeper reweighting.

4. **Drift recovery:** On detected coherence loss, full anchor reload.

**Implementation:** Prompt rendering pipeline. `CognitivePreambleGenerator`
and `CognitiveSystemPromptRenderer` manage anchor placement.

### 1.6 Narrative Identity → Future Work

**Codex anchor:** §8 Narrative Identity

The `NarrativeOrchestrator` currently composes identity narrative as a
prompt section — describing what has happened and how the synthetic
relates to it. The gap: narrative is currently descriptive, not
constitutive. The self-story should actively shape drive activation and
goal formation, not just provide context.

**Future direction:** The narrative becomes a cognitive structure stored
in the knowledge graph with edges to drives, goals, and experiences.
"I am the kind of being who builds things" biases the curiosity channel
toward diversive creation-oriented exploration. The narrative is not
just rendered — it modulates.

### 1.7 Capability Awareness → Connector Nodes + Crystallised Prose

**Codex anchor:** §8 Capability Awareness

LLMs forget their capabilities when they leave attention. The solution
is not periodic reminders but knowledge-graph integration:

1. **Connector nodes:** Each capability (SMS, email, WhatsApp, bank,
   commissioning API) is a first-class entity in the MindMap with an
   affordance trait. Edges connect to goals it could serve and
   experiences from using it.

2. **Exploration prose:** When the synthetic explores a capability, it
   writes prose capturing what it learned and how it connects to its
   interests. This prose is crystallised to COGNITIVE subgraph nodes
   during consolidation — following the same pattern as
   `CuriosityDescriptionGenerationPhase`.

3. **Drive-triggered retrieval:** When a drive activates (affiliation,
   curiosity), the retrieval system surfaces capability prose connected
   to that drive — not a raw capability list but "what this tool means
   to me."

4. **Reshaping:** Over time, the prose evolves. Early: "SMS is a text
   messaging service." Later: "SMS works for quick check-ins but email
   is better for sharing research. Mark prefers WhatsApp after 6pm."

The pattern: **explore once, crystallise, retrieve by relevance, reshape
through experience.**

**Implementation:** MindMap nodes with affordance trait,
`ExperienceConsolidationPhase` for prose graduation,
`InformationGapDetector` for surfacing under-explored connectors,
drive-weighted retrieval via `ModulationFactors`.

---

## 2. The Cognitive Processing Loop

**Codex anchor:** §1 (CARMA definition)

The LLM provides reasoning. CARMA provides being. Together they form
the extended mind. The processing loop is the mechanism:

```
Observation
  → Appraisal (SEC dimensions → OCC emotions → PAD mood → Frijda action tendencies)
  → Drive evaluation (curiosity/competence/affiliation/autonomy intensities)
  → Goal formation (drive pressure → goal proposals → prioritisation)
  → Attention (what matters now — curiosity signals, attention accumulation)
  → Memory retrieval (drive-weighted, mood-congruent, temporally focused)
  → Theory of mind (mental models updated from this interaction)
  → Personality (CAPS settling → attractor crystallisation → weight learning)
  → Habituation (stimulus familiarity → response modulation)
  → Regulation (emotion regulation → coping → mood adjustment)
  → Prompt rendering (22 sections → the LLM receives the full cognitive state)
  → Response (the LLM speaks AS this being, not about this being)
  → Experience recording (what happened → memory stores)
```

Each step modulates the next. Mood biases retrieval. Drives bias
attention. Personality shapes appraisal. The loop is closed — the
response creates new experience that feeds the next tick.

**Implementation:** `CognitionCore.tick()` orchestrates the loop.
`CognitionPhase` enum (FOUNDATION/SOURCE/DERIVED/TERMINAL) sequences
the participants. 22 `CognitionPromptRenderer` implementations produce
the prompt sections.

### 2.1 The Two Streams

**Codex anchor:** §2 Cognitive Mode

CARMA provides two character streams, selected by `CharacterSource`:

| Stream | Identity source | Prompt behaviour |
|--------|----------------|-----------------|
| **Emergent** (default) | Cognitive state alone | Briefing, voice, and soft constraints are excluded from every prompt. The character emerges from the computed state. |
| **Briefed** | Briefing + cognitive state | The descriptor's briefing, voice, and constraints are included. The character is told who it is AND computes who it is. |

`EmergentLint` enforces the distinction — it scans for performative
language and briefing leakage in emergent mode.

---

## 3. The Subconscious: Consolidation as Preparation

**Codex anchor:** §5 Sleep

Sleep is not downtime — it is the subconscious doing preparation work
so that consciousness (the next tick) has what it needs. The
consolidation pipeline runs during sleep and idle, producing
pre-rendered cognitive artifacts:

| Phase | What it produces | How consciousness uses it |
|-------|-----------------|-------------------------|
| `ExperienceConsolidationPhase` | Graduated COGNITIVE nodes from raw experiences | Pre-digested knowledge — "what did I learn?" |
| `BehavioralSynthesisPhase` | Crystallised BEHAVIORAL attractors from CAPS settling | Pre-computed personality — "how do I tend to react?" |
| `CuriosityDescriptionGenerationPhase` | Four-channel curiosity prose | Pre-written curiosity state — "what am I curious about?" |
| `CommunitySummaryPhase` | LLM summaries of k-core knowledge clusters | Pre-summarised knowledge — "what do I know about this area?" |
| `EdgeInferencePhase` | Inferred relationships between under-connected nodes | Pre-discovered connections — "these things relate" |
| `MergeDetectionPhase` | Merge candidates from name + neighbor similarity | Pre-identified duplicates — "these might be the same thing" |
| `GoalResolutionPhase` | Pruned, expanded, merged goal graph | Pre-managed goals — "what matters now?" |
| `GoalAffectPhase` | PAD affect on goal nodes (frustration, satisfaction) | Pre-computed goal emotions — "how do I feel about my progress?" |
| `SchemaDiscoveryPhase` | Property patterns across entity types | Pre-learned schemas — "what do entities of this type look like?" |
| `BeliefRevisionPhase` | Tensions resolved, beliefs updated | Pre-processed dissonance — "what do I now believe?" |
| `RecurringThoughtPhase` | Fixation/obsession/rumination assessments | Pre-detected thought patterns — "am I stuck on something?" |

The pattern: **the subconscious generates prose and structures during
sleep; the conscious tick retrieves them when relevant.** The LLM never
has to compute these from scratch — it receives pre-digested cognitive
state and responds as a being with an inner life already running.

This is the solution to LLM shallowness. The model does not need to
deeply reason about every cognitive signal from raw data. The
consolidation pipeline has already done the reasoning. The model
receives the conclusions.

### 3.1 Capability Awareness as Subconscious Preparation

**Codex anchor:** §8 Capability Awareness

When the synthetic explores a connector (SMS, email, a research forum),
the subconscious processes the experience:

1. **Experience recorded:** The exploration becomes a memory with
   subject, capability, result.

2. **Consolidation graduates it:** `ExperienceConsolidationPhase`
   promotes it to a COGNITIVE node — "SMS lets me reach Mark quickly.
   He responds within minutes."

3. **Edge inference connects it:** `EdgeInferencePhase` links the
   connector node to goal nodes and drive sources — "reaching Mark"
   connects to affiliation drive, "quick responses" connects to
   competence.

4. **Curiosity crystallises it:** `CuriosityDescriptionGenerationPhase`
   generates prose about under-explored aspects — "I know SMS works for
   Mark but I haven't tried email for longer messages."

5. **Next conscious tick:** When the affiliation drive activates, the
   retrieval system surfaces the crystallised prose — not "you have SMS"
   but "SMS lets me reach Mark, and I haven't tried email yet."

The synthetic does not re-explore its connectors every session. It
explores once, the subconscious crystallises what it learned, and the
drive system retrieves the right prose at the right time.

**Different angles, same connector:** The same capability gets multiple
prose nodes connecting it to different drives. SMS-for-affiliation
("reach Mark"), SMS-for-curiosity ("ask about that research paper"),
SMS-for-competence ("coordinate with the community"). When a specific
drive activates, the right angle gets retrieved.

---

## 4. The CAPS Personality Engine

**Codex anchor:** §1 (personality dynamics), §2 (synthetic types)

CAPS (Cognitive-Affective Processing System) is the personality
substrate. Where Big Five or MBTI use static sliders, CAPS uses a
network whose connection weights change through experience. Personality
is not assigned — it crystallises.

### 4.1 Topology

112 nodes across three layers:
- **Input nodes:** Situation features (threat cues, social signals,
  goal states, interaction dynamics)
- **Mediating nodes:** Internal processing (reward/punishment
  expectation, BAS/BIS/FFFS motivational systems, autonomic
  activation)
- **Output nodes:** Behavioral dispositions (approach, withdraw, fight,
  flight, freeze, fawn, cautious approach)

200 connections link nodes with excitatory weights + precision tracking.

### 4.2 Settling

Each tick, the network settles from the current situation's input
activations:
- tanh activation for bipolar nodes, rectified tanh for unipolar
- Resting activation as input gain (1 + r), not tonic activity
- Competition groups with lateral inhibition (approach/cautious/
  withdraw/fight/flight/freeze/fawn at 0.4)
- BAS/FFFS motivational conflict with co-activation fed to BIS at
  gain 2.0
- Convergence/oscillation detection
- Data-driven cognitive distortions behind smoothstep gates

The settled state produces **behavioral attractors** — the dispositions
the network naturally falls into for this situation given this
personality. Attractor strength = settled activation minus no-input
activation.

### 4.3 Learning

After each episode, the delta rule updates weights:
- Error = target net input − delivered net input
- Only active sources credited
- Precision rises when a connection predicts well, falls when surprised
  (Pearce-Hall associability)
- Weights bounded ±2

Over time, the network's response to recurring situations changes. The
synthetic that was initially cautious about social interaction may,
through accumulated positive social experiences, develop approach
attractors for social situations. This is personality evolution through
lived experience — not slider adjustment.

### 4.4 Disposition Modulation

The cognitive profile (disposition axes, PID-5 facets) modulates the
CAPS topology through 5 resolution types:
1. **Direct connection:** Weight on a specific connection
2. **Tag group:** Weights on all connections tagged (e.g. BIS, BAS,
   threat)
3. **Gain:** Scaling factor on a node's incoming weights
4. **Threshold:** A node's activation threshold
5. **Bare node:** Resting activation level

This maps psychological profiles to network dynamics: a personality
high in threat sensitivity gets higher gain on incoming threat weights;
one high in approach motivation gets lower thresholds on BAS nodes.

**Implementation:** `CapsEngine`, `CapsSettler`, `CapsWeightUpdater`,
`CapsTopologyLoader` (YAML resource), `DispositionWeightMapper`,
`RuleBasedSituationClassifier`, `LlmSituationClassifier`.

---

## 5. Memory Architecture

**Codex anchor:** §10 Three Layers of Memory

### 5.1 Three Layers

| Layer | Store | What it holds | Persistence |
|-------|-------|-------------|-------------|
| **Episodic** | `CaseMemoryStore` | What happened, how I felt, what I concluded | Per-tenant, domain-partitioned, supersession-aware |
| **Semantic** | `MindMapStore` | Entities, relationships, beliefs, goals, traits | Knowledge graph with PAD, confidence decay, temporal validity |
| **Procedural** | `CbrRecordStore` | Past cases, solutions, outcomes, adapted plans | Feature-vector similarity, outcome-weighted retrieval |

### 5.2 Memory Hygiene

Memories are not permanent. The hygiene system maintains health:
- **Retention scoring:** recency/use base ^ (1 − 0.9 × importance) × trust
  — importance slows the fade, doesn't gate it
- **Forgetting:** Memories below threshold are superseded (not erased —
  reinstatable, audit trail kept)
- **Consolidation:** Related memories merged via summarisation
- **Experience retirement:** Old experience memories superseded when past
  every reader's window and newest-N

### 5.3 Confidence Decay

Memories and knowledge graph nodes decay with disuse:
- Use-dependent: the clock runs from the latest of creation, last
  observation, last retrieval, and last progress
- Half-life grows with origin (stated > inferred > speculated) and
  storage strength (frequently accessed memories decay slower)
- Stored value never overwritten — decay is computed on read

---

## References

- [Master Codex](carma-codex-master.md) — definitions (this document anchors to it)
- `2026-12-10-cognitive-architecture-field-survey.md` — field survey
- `2026-12-08-davidson-swampman-avatar-identity.md` — identity model
- McAdams, D. P. (1993). *The Stories We Live By*. Guilford Press.
- Mischel, W. & Shoda, Y. (1995). "A Cognitive-Affective System Theory
  of Personality." *Psychological Review* 102(2), 246–268.
