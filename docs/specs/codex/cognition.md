# The CARMA Codex: Cognition

How a synthetic feels, learns, and decides. This is a book in the
CARMA Codex collection. See the [master codex](master.md).

---

## 1. The Cognitive Processing Loop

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
  → Prompt rendering (cognitive state → the LLM receives who it is)
  → Response (the LLM speaks AS this being, not about this being)
  → Experience recording (what happened → memory stores)
```

Each step modulates the next. Mood biases retrieval. Drives bias
attention. Personality shapes appraisal. The loop is closed — the
response creates new experience that feeds the next tick.

### Adaptive Cognitive Depth

A full cognitive tick on every turn is the idealised model — it's also
expensive and slow. A real deployment needs adaptive depth. The
cognitive mode isn't just what subsystems are active, it's how often
they fire.

The principle: **recompute only what changed.** If nothing emotionally
significant happened, the LLM carries continuity from the last tick's
prompt state. No new appraisal, no CAPS settling. The synthetic
responds in-character from cached cognitive state — still rich, still
emotionally coherent, just not recomputed.

This is how humans work. You don't re-evaluate your entire emotional
state between every sentence. You coast on the current mood until
something shifts it. The shift is the trigger, not the clock.

| Interaction pattern | Cognitive depth | Why |
|---|---|---|
| Routine conversation, nothing charged | LLM carries continuity from last tick | Nothing changed — recomputing gives the same result |
| Something emotionally significant | Full appraisal tick — SEC, OCC, PAD, mood, drives | The situation changed — the synthetic needs to feel it |
| Long idle → re-engagement | Full tick + temporal focus + consolidation catch-up | Time passed — reorientation needed |
| Goal-relevant event | Drive re-evaluation + goal prioritisation | Motivation landscape changed |
| Novel entity or topic | Knowledge graph query + curiosity evaluation | Something new — gap detection matters |

**Game vs companion:** A game NPC (social deduction, every turn matters)
needs every tick because every turn IS emotionally significant —
alliances form, betrayals happen, lies are told. A companion scenario
(Franklin chatting about what he read today) might go 10 turns between
full ticks, with the LLM carrying character from cached prompt state.

---

## 2. Appraisal

*To be written.* SEC→OCC→PAD→Frijda pipeline. Single LLM call per
turn. 8 SEC dimensions plus optional agency checks. OCC emotion
mapping via pattern matching. PAD mood through intensity-weighted
averaging. Frijda action tendencies.

---

## 3. The CAPS Personality Engine

*To be written.* 112-node topology. Three layers (input, mediating,
output). Settling with tanh activation and competition groups.
Delta-rule weight learning with Pearce-Hall precision. Disposition
modulation via 5 resolution types. Behavioural attractor
crystallisation through experience.

---

## 4. Drives

*To be written.* Four axes: curiosity, competence, affiliation,
autonomy. Four-channel curiosity (Berlyne specific/diversive, Litman
I-type/D-type, Silvia comprehension, Loewenstein gap proximity).
Information-gap-based intensity. Drive-to-goal formation.

---

## 5. Habituation and Sensitisation

*To be written.* Noisy-OR habituation with 30-minute recovery
half-life. Sensitisation through irritation with spill-over and
recovery. Interaction dynamics: patience, tangents, boredom.

---

## 6. Emotion Regulation

*To be written.* Regulation cascade through CAPS. Safety gate for
high intensity. Coping loop for moderate emotions. Situational
personality integration.

---

## 7. Theory of Mind

*To be written.* BDI mental models per subject. Trust formation with
asymmetric loss/gain. Relationship stages. User model with familiarity
and acquaintance distinction.

---

## 8. The Two Streams

CARMA provides two character streams:

| Stream | Identity source | Prompt behaviour |
|--------|----------------|-----------------|
| **Emergent** (default) | Cognitive state alone | Briefing, voice, and soft constraints excluded. Character emerges from computed state. |
| **Briefed** | Briefing + cognitive state | Descriptor's briefing included. Character is told AND computes who it is. |

The emergent stream is the target for synthetic beings. The briefed
stream is the starting point — simpler, more controllable, used while
the cognitive architecture matures.

---

## References

- [Master Codex](master.md)
- [Identity Book](identity.md) — principles that constrain cognition
- [Memory Book](memory.md) — the stores that cognition reads and writes
