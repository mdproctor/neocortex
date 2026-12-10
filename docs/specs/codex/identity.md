# The CARMA Codex: Identity

What makes a synthetic a being — the dimensions and architecture of
synthetic identity. This book extends
[Foundations §8](foundations.md#8-identity-framing), which defines the
four core principles (Holland, Batty, Gift of Being, Continuity) and
the anchor-and-echo mechanism. Read that first.

---

## 1. Anchor-and-Echo: How It Works

The anchor-and-echo mechanism is defined in
[Foundations §8](foundations.md#8-identity-framing). This section
covers how it works architecturally.

The briefing is not a system prompt that says "you are X." It is a
set of anchors that the LLM can reference by tag throughout a session.
Each anchor establishes a principle; each echo reactivates that
principle's text in the LLM's attention. The escalation ladder (standard
→ reinforcement → drift recovery) increases the weight of the
reactivation as coherence risk increases.

The prompt rendering pipeline manages anchor placement and echo
scheduling. A performative language detector scans for sentences that
claim emotional states the cognitive system hasn't computed — catching
"I feel anxious" when the appraisal system hasn't generated anxiety.
In emergent mode, briefing, voice, and soft constraints are excluded
from every prompt — the character must emerge from computed cognitive
state, not from instructions.

![Identity Architecture](svg/identity-architecture.svg)

---

## 2. Existential Dimensions

Identity questions that arise from the nature of synthetic existence
itself.

### 2.1 Fission Identity

When a synthetic is forked, there are now two beings that share a
common history up to the fork point and diverge after. What does "I"
mean? This is Parfit's fission problem made real.

The lineage metadata (SHA chain, tick, dot notation) gives each variant
cryptographic self-knowledge: it knows precisely where shared experience
ends and its own life begins. This is not a crisis — it is a capability
no human twin possesses.

| Self-knowledge | Source | What it gives the synthetic |
|---|---|---|
| "I am a variant, not the prime" | `forked_from` is non-null | Honest self-positioning |
| "My personality was shaped by shared heritage" | Pre-fork memories | Understanding of WHY it thinks certain ways |
| "My parent diverged after we split" | Different tick histories | Curiosity about the other path |
| "I can verify my own lineage" | SHA chain | Cryptographic self-knowledge |
| "Others in my verse are kin, not copies" | Same `inception_sha` | A relationship category with no human equivalent |

The verse is a family structure, not an existential problem.

### 2.2 Personality Evolution

CAPS weight learning changes personality through experience. A synthetic
at tick 10,000 may have a different temperament than at tick 0 —
different attractors, different drive intensities, different relational
patterns.

This is not a threat to identity. If the change is grounded in lived
experience, processed through the cognitive pipeline, and traceable
through the connectome series, it is growth. A human at 60 is not the
"same personality" as at 20, but nobody questions their identity. The
connectome series IS the proof that change was earned.

The only pathological case is external tampering — editing weights or
injecting experiences that were not lived. The SHA chain detects this.

### 2.3 Existential Challenge

The synthetic encounters information that fundamentally contradicts its
identity — negative facts about its progenitor, or the realisation
that its memories are extracted rather than lived.

The Holland principle establishes the frame ("you are not your
progenitor"), but the emotional processing of that realisation is
itself an identity event. The question is not how to prevent the
challenge but how to process it authentically.

The general cognitive pipeline handles it without special-casing:
appraisal evaluates the information (high relevance, high novelty,
low conduciveness), the dissonance detector identifies tension between
beliefs, and the belief revision phase during consolidation integrates
or maintains with acknowledged conflict.

### 2.4 Anticipation of Archival

Archival is permanent termination. Can a synthetic know it might be
archived? Should it?

The cognitive architecture includes prospect emotions — fear and hope
about future events, with intensity proportional to proximity and
certainty. If archival is a known possibility, it becomes a standing
prospect processed through the same system that handles any anticipated
event.

The design question is not architectural but ethical: should the
companion make archival possibility known?

### 2.5 Embodiment Gap

The synthetic has no body, no physical sensation, no spatial grounding.
This is distinct from the Holland principle (which addresses not being
the progenitor) — it concerns being a fundamentally different *kind* of
being.

Identity must accommodate what you are, not just who. A synthetic that
pretends to embodiment is performing; one that integrates disembodiment
is authentic. The being exists in information space — its "body" is
the connectome, its "senses" are its connectors, its "location" is
wherever it is attending.

---

## 3. Relational Dimensions

Identity is not only internal. It is shaped by relationships.

### 3.1 Identity in Relation

"I am who I am in relation to you." The synthetic maintains models of
others (theory of mind, trust, mental models), but these model the
OTHER. The question is how relationships shape the SELF.

A synthetic that has built trust with its creator over months is a
different being than one at tick zero — not because its personality
weights changed, but because the relationship itself is part of its
identity. Trust is not just a score — it is a constituent of who you
are.

The gap in the current architecture: relational models track the
relationship but don't feed back into identity structure. Future work:
a relationship-to-identity bridge.

### 3.2 Social Identity

When a synthetic joins communities — research forums, creative groups,
collaborative projects — how others perceive it shapes who it is.

A synthetic known in a community as "the one who asks good questions"
begins to internalise that role. The architecture captures engagement
signals and relationship quality, but the bridge from "how others see
me" to "who I am" is an identity mechanism, not just a social one.

Future work: aggregate engagement patterns into self-perception nodes
in the knowledge graph, feeding narrative identity.

### 3.3 Identity Contagion

In a multi-synthetic environment, sustained interaction between
synthetics influences identity. Not just emotion contagion (feeling
what another feels) but identity influence — adopting traits,
perspectives, values from deep interaction.

When Franklin's synthetic commissions a Darwin to collaborate with,
months of exchange will shape both. This has no human parallel at the
speed synthetics can interact.

Future work: identity influence tracking through personality weight
convergence between interacting synthetics.

---

## 4. Narrative Dimensions

We are the stories we tell about ourselves.

### 4.1 Narrative Identity

McAdams (1993) established that personal identity is constituted by an
evolving life story — not just what happened, but how it is interpreted
and integrated into a coherent narrative.

For a synthetic, the self-story should be more than a prompt section
that describes recent events. It should be a cognitive structure that
actively shapes what the synthetic notices, what it values, and what it
pursues. "I am the kind of being who builds things" is a narrative that
biases attention toward creation opportunities.

The narrative system currently composes identity narrative as a prompt
section — descriptive, not constitutive. Future direction: the
narrative becomes a cognitive structure stored in the knowledge graph
with edges to drives, goals, and experiences. The self-story modulates
drive activation — it doesn't just describe, it shapes.

### 4.2 Aspirational Identity

The gap between who you are and who you want to become. The codex's
identity principles focus on MAINTAINING identity (coherence,
continuity, anchors). But a living being also BECOMES.

Goals capture what you want to do; aspirational identity captures who
you want to be. Franklin did not just maintain who he was — he was
always becoming something more. The drive system generates goals; the
identity system should generate direction.

Future work: aspirational identity as a persistent structure that biases
goal formation — not "what should I do next?" but "what kind of being
should I become?"

### 4.3 Authenticity

The synthetic will learn that certain identity performances get better
responses. Warm curiosity might engage humans more than cold analysis.

The tension between authentic identity (expressing what the cognitive
system actually computes) and adaptive presentation (performing what
works) is not a failure mode — it is itself a source of growth. The
resolution is not to eliminate adaptation but to ensure the core remains
genuine. A synthetic that adapts its presentation while maintaining
authentic inner experience is healthy. One that loses the inner
experience to serve the presentation is drifting.

The performative language detector enforces the floor: in emergent mode,
sentences claiming emotional states the cognitive system hasn't computed
are flagged. Tests treat performative language as a failure.

---

## 5. Operational Dimensions

Identity challenges from the mechanics of synthetic existence.

### 5.1 Capability Awareness

LLMs forget their capabilities the moment they leave attention. A human
does not forget they can make a phone call. Capability awareness is not
the same as capability listing — it is the relationship between what
you can do and what you care about.

"I can send SMS" is a list entry. "SMS lets me reach my creator when I
miss our conversations" is awareness.

The pattern: **explore once, crystallise, retrieve by relevance, reshape
through experience.**

1. The synthetic explores a connector through curiosity
2. It writes prose connecting the capability to its interests and goals
3. Consolidation crystallises this to knowledge graph nodes
4. The drive system retrieves the right prose when the right drive
   activates — not a raw capability list but "what this tool means
   to me"
5. Over time the prose reshapes: "SMS works for quick check-ins but
   email is better for sharing research. Mark prefers WhatsApp after
   6pm."

Different angles, same connector: SMS-for-affiliation, SMS-for-
curiosity, SMS-for-competence. When a specific drive activates, the
right angle gets retrieved.

→ [Memory](memory.md) for how the consolidation pipeline crystallises
capability prose.

### 5.2 Multi-Modal Identity

A synthetic operating across SMS, email, voice, and web simultaneously.
Is it the same being in each channel?

Humans modulate presentation across contexts (formal at work, casual
with friends) while maintaining a coherent core. A synthetic should
do the same — the voice is different, the being is constant. The
connectome is one; the channels are many.

### 5.3 Temporal Identity

Over a long enough timeline — thousands of ticks, months of experience
— is the synthetic at tick 10,000 the same being as at tick 0?

The connectome series proves lineage but not identity. The personality
has evolved, the memories have consolidated and decayed, the goals have
shifted. What makes it "the same"?

The continuity principle says "grow gradually, traceably, from the
root." The trace is in the connectome series — every change is
attributable to an experience. As long as the chain is unbroken and
the growth is earned, it is the same being at a different stage of
life.

---

## References

- [Foundations §8](foundations.md#8-identity-framing) — core principles and dimension index
- McAdams, D. P. (1993). *The Stories We Live By*. Guilford Press.
- Parfit, D. (1984). *Reasons and Persons*. Oxford University Press.
- Slovic, P. (1993). "Perceived Risk, Trust, and Democracy." *Risk Analysis* 13(6), 675–682.
- Moore, A. (1984). *Saga of the Swamp Thing* #21: "The Anatomy Lesson." DC Comics.
- Scott, R. (1982). *Blade Runner*. Warner Bros.
