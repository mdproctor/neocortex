---
layout: post
title: "Measuring the Gap"
date: 2026-12-11
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [carma, field-survey, cognitive-architecture, identity, research]
---

# Measuring the Gap

I finally asked the question I'd been avoiding: has anyone already built this?

Not a vague "are there other cognitive architectures" — I know ACT-R and Soar
exist. The specific question: has anyone built an integrated cognitive-affective
architecture for LLM agents, with computed appraisal, dynamic personality,
persistent memory, drives, habituation, and theory of mind wired into a closed
loop?

Claude ran four parallel research sweeps — classical architectures, commercial
platforms, academic papers from 2024–2026, and an exhaustive search for CAPS
implementations specifically. The results surprised me.

## What exists

The classical architectures — ACT-R, Soar, LIDA, CLARION — are all pursuing LLM
integration. Soar has the most complete story: rule generation from LLMs
(NL2GenSym, 2025), cognitive design patterns mapped to ReAct (Wray, Kirk & Laird,
AGI 2025), even cross-architecture translation between ACT-R and Soar (Ganeriwala
et al., Nov 2026). Soar also has the only classical emotion module — Marinier,
Laird and Lewis built an appraisal-based model back in 2008. It maps appraisal
dimensions to modal emotions and uses them as intrinsic RL reward.

That 2008 model hasn't been updated. No PAD mood space, no SEC dimensions, no
OCC emotion categories, no Frijda action tendencies, no habituation. The Common
Model of Cognition emotion extension (Rosenbloom et al., ICCM 2024) is still a
proposal, not an implementation.

The commercial platforms are thinner than their marketing suggests. Inworld AI
has 18 emotion labels and Big Five sliders — static configuration, not computed
appraisal. Convai is thinner still: Plutchik emotion wheel, Big Five on a 0–4
scale. Character.ai has no affective state at all — static prompt personality
where emotional posture at conversation 1,000 is identical to conversation 1.
Soul Machines entered receivership in February 2026, its "virtual neurotransmitter"
claims never backed by published technical depth. Hume AI is genuinely impressive
— detecting 50+ emotion dimensions from voice and facial expressions — but it
detects what the human feels, not what an AI agent feels. Perception, not
cognition.

The academic work is more interesting. Sentipolis (Fu et al., ACL Findings 2026)
has continuous PAD emotional state with exponential decay and emotion–memory
coupling. GARP (Nov 2026) adds LLM-driven appraisal with OCC emotions, PAD mood,
and inter-agent emotion contagion. Buscaroli and Tamburini's "Feeling First,
Speaking Second" (LREC 2026) built a dual-process architecture with appraisal,
planning, and long-term memory. Their own finding is the most telling: strategic
planning overrides emotional authenticity. The LLM prioritises task completion
over emotional coherence. That's the fundamental problem.

Sophia (Sun et al., 2025) has persistent drives — curiosity, mastery,
relatedness — in a 36-hour deployment prototype. MindForm (Mavlonov, 2026)
is the most architecturally ambitious design I found — multi-node architecture
covering traits, character, cognitive patterns, motivation, self-concept,
memory, and behaviour with SDT-based drives. But it's a paper series only.
No released implementation.

![The Integration Gap](images/field-gap-map.svg)

## What doesn't exist

The integration.

Individual pieces exist. Appraisal in GARP. Memory with sleep-phase
consolidation from Microsoft Research. Personality models in Read and Miller's
Leabra network (2002–2018). Knowledge graphs in ExpGraph. Drives in Sophia.
Theory of mind in ToM-agent. Frijda action tendencies in an Emotional BDI
framework (Electronics/MDPI, 2026).

Nobody has connected them. Nobody has built the loop where appraisal feeds mood,
mood modulates drives, drives generate goals, goals shape attention, attention
biases retrieval, retrieval feeds theory of mind, personality evolves through
experience-driven weight learning, and habituation modulates emotional
responsiveness over time.

Three specific gaps stood out.

**No production CAPS implementation.** Mischel and Shoda proposed CAPS in 1995.
Shoda built a 20-unit constraint-satisfaction demonstration in 2002 — five inputs,
ten processing units, five outputs. It proved that if-then personality signatures
emerge from network dynamics. That's the only computational CAPS implementation
in the literature. Twenty units, no learning from experience, never integrated
with anything. SPIN (Deng et al., NeurIPS 2026) and Persona-CAPS (Liu et al.,
EMNLP 2026) invoke CAPS conceptually — prompting strategies and retrieval
frameworks, not network implementations.

**No SEC→OCC→PAD→Frijda pipeline.** Scherer described his Component Process
Model in 2001 and called it "an ideal blueprint for agent models" in 2009.
No one built it. Existing systems either use emotion labels (Inworld), set PAD
directly (Sentipolis), or use LLM-inferred emotions without dimensional
decomposition (GARP).

**No habituation in AI agents.** I searched specifically. The closest result
was "Algorithmic Habituation" — a paper about humans habituating to AI, not
agents habituating to stimuli.

## What this means

I've been building CARMA as a cognitive architecture. It is one. But the field
survey reframed what it might become: the most detailed map anyone has drawn of
the gap between computation and being.

The architecture computes rich cognitive state — 22 prompt sections, four-axis
drives, four-channel curiosity, appraisal with agency checks, CAPS attractors
with weight learning, habituation with sensitisation, theory of mind with trust
formation. The question is whether the LLM can inhabit it. Current models
satisfice — they acknowledge cognitive state rather than integrating it. "I feel
anxious" in the output when the appraisal system hasn't generated anxiety.

If future models can genuinely integrate computed cognitive state, the
architecture is ready. If they can't, every longitudinal test that says "this
property does not yet hold" is a measurement of exactly where the gap lies.
Either outcome is a contribution.

The blogs matter here. They're timestamped, contemporaneous records of building
the instrument. Not retrofitting — documenting. When someone eventually asks
"how did you know to build this?", the answer is in the blog entries, one
decision at a time.

## Prior art I should have known

Read and Miller (2002) built personality networks using the Leabra architecture
— a biologically realistic learning algorithm. Four layers: situational features,
resources, BAS/BIS approach-avoidance goals, and behaviours. Personality
differences arise from network parameter variation. Extended in 2010 and 2018
with neurobiological underpinnings. No LLM integration, no emotional appraisal,
no persistent memory, no real-time operation — but the closest prior art to what
CAPS does in CARMA. I should have cited this earlier.

The honest framing: CARMA's CAPS is the first production-scale implementation
with experience-driven weight learning. Not the first personality network — Read
and Miller earned that. The first one wired into a full cognitive-affective
runtime with LLMs.

Respect for the shoulders you stand on.
