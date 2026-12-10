# Cognitive-Affective Architectures for LLM Agents: A Field Survey

**Date:** 2026-12-10
**Purpose:** Related work survey for CARMA (Cognitive-Affective Runtime for Minded Agents). Every claim is sourced and verified.
**Scope:** Cognitive architectures that combine large language models with emotional processing, personality dynamics, persistent memory, and/or motivational drives. Classical architectures are included where LLM integration has been attempted.

---

## 1. Introduction

The emergence of large language models as general-purpose reasoning engines has renewed interest in cognitive architectures — not to replicate intelligence (LLMs already provide that) but to provide the affective, motivational, and identity substrates that intelligence alone cannot generate. An LLM can reason but cannot care; can plan but cannot want; can speak but has no voice that is its own.

This survey examines what exists as of December 2026 across four domains: classical cognitive architectures with LLM integration, commercial AI character platforms, academic LLM-based cognitive-affective systems, and computational personality models. For each system, we distinguish implemented and evaluated capabilities from proposed or theoretical ones. We focus on integration depth — systems that combine multiple cognitive subsystems into a closed processing loop — rather than individual components in isolation.

### Methodology

Systems were identified through web search, citation following, and venue scanning (ACL, EMNLP, NeurIPS, AAMAS, LREC, Frontiers, Nature Scientific Reports, arXiv preprints 2024–2026). Commercial platforms were assessed from public documentation, blog posts, and GDC presentations. Claims were verified against primary sources; marketing materials were cross-checked against technical documentation where available.

---

## 2. Classical Cognitive Architectures

### 2.1 ACT-R

ACT-R (Anderson, 2007) models cognition through declarative memory (chunks with activation-based retrieval) and procedural memory (production rules). LLM integration is active across three approaches: LLM-ACTR injects ACT-R decision knowledge as latent representations into LLM adapter layers (Wu et al., 2024; arXiv:2408.09176); Honda et al. (HAI 2025) implement ACT-R's activation-based memory with temporal decay and usage frequency for human-like remembering and forgetting; and Frontiers (2026) replaces hand-coded association values with LLM embeddings in ACT-R's lexical decision model.

**Emotional processing:** None. ACT-R has no appraisal, personality, or affect module.

### 2.2 Soar

Soar (Laird, 2012) provides procedural, semantic, and episodic memory with reinforcement learning and mental imagery. It is the only classical architecture with an implemented emotional component: Marinier, Laird & Lewis (2008, 2009) added an appraisal-based model mapping appraisal dimensions to modal emotions, adapted from Scherer (2001), computed incrementally from PEACTIDM operations and used as intrinsic reward for reinforcement learning.

LLM integration is active: NL2GenSym (2025; arXiv:2510.09355) uses LLMs to generate symbolic rules autonomously; Wray, Kirk & Laird (AGI 2025) map Soar's observe-decide-act cycle onto LLM ReAct patterns; Ganeriwala et al. (Nov 2026; arXiv:2611.40487) demonstrate LLM-facilitated cross-architecture model translation between ACT-R and Soar.

**Limitations:** The emotion module dates from 2008 with no evidence of subsequent update. It lacks PAD mood space, SEC dimensions, OCC emotion categories, Frijda action tendencies, habituation, personality dynamics, or integration with the LLM work. The Common Model of Cognition emotion extension (Rosenbloom, Laird et al., ICCM 2024; arXiv:2412.16231) remains a proposal, not an implementation.

### 2.3 LIDA

LIDA (Franklin et al., 2016) implements Global Workspace Theory with a cognitive cycle of perception → attention → action selection. LLM integration is limited: a neuro-symbolic variant (AGI 2025 / Springer 2026) pairs MobileCLIP with LIDA for visual scene understanding. No emotional processing or personality subsystem exists. The IntelMe platform claims to be "built on LIDA" but provides no technical depth.

### 2.4 CLARION

CLARION (Sun, 2016) models explicit/implicit dual processing across action-centred, non-action-centred, motivational, and metacognitive subsystems. Ron Sun's recent work (2025; arXiv:2509.10972) positions LLMs as CLARION's implicit (bottom) level, with explicit rules extracted upward. pyClarion (Mekik & Sun, ICAART 2026) provides an open-source Python implementation.

**Emotional processing:** CLARION's motivational subsystem theoretically ties emotion to drive activations with appraisal and metacognition as secondary factors. This subsystem is not computationally implemented at the depth described. The 2025–2026 papers focus on LLM integration for implicit processing, not emotional processing. No SEC, OCC, or PAD implementation exists.

### 2.5 BDI Frameworks

A systematic survey of 98 papers on ML + BDI integration (Oct 2025; arXiv:2510.20641) finds planning and belief representation well-explored but desire generation and intention filtering "largely neglected" — researchers are hesitant to delegate the motivational core to probabilistic models. AIWolf agents (ACL Workshop 2025) combine hierarchical BDI with MBTI/Enneagram personality for social deduction games. A Personality-Role-Belief model (March 2026; doi:10.3390/mca31020037) generates belief profiles from FFM/OCEAN traits for BDI agents. None implement computed emotional appraisal; personality is static trait assignment.

### 2.6 Summary

No classical cognitive architecture has integrated LLMs with emotional processing, dynamic personality, motivational drives, habituation, or theory of mind. Soar's 2008 appraisal module is the closest, but it predates both modern LLM capabilities and the contemporary affective computing literature, and has not been updated.

---

## 3. Commercial AI Character Platforms

### 3.1 Inworld AI

Inworld provides multi-model orchestration for game and entertainment characters. The emotion system uses 18 labelled states (joy, fear, sadness, anger, etc.) generated from conversation history and personality configuration, with an "Emotional Fluidity" slider (0–1) controlling volatility (Inworld Emotion Documentation, 2026). Personality uses Big Five sliders — static configuration that does not evolve through experience (Inworld Personality Documentation, 2026). Goals are developer-authored natural-language motivations that replace baseline motivations when active, not computed drives. Memory is persistent across sessions but has no consolidation, sleep phases, or decay. No theory of mind or habituation exists.

**Assessment:** Configuration-driven character authoring with label-based affect. No computed appraisal, no personality dynamics, no motivational computation.

### 3.2 Convai

Convai's "State of Mind" provides a Plutchik-style emotion wheel (joy, anger, trust, fear, surprise, sadness, disgust, anticipation) updated turn-by-turn from conversation context. Personality uses Big Five sliders on a 0–4 scale with predefined presets (Convai Documentation, 2026). Long-term memory exists but without consolidation. No drives, no theory of mind.

**Assessment:** Thinner than Inworld. Rule-driven emotion labels, static personality.

### 3.3 Character.ai

Character.ai uses prompt-defined personality with no structured personality model and no persistent affective state. Emotional posture at conversation 1,000 is identical to conversation 1 (qu3ry.net analysis, 2026). Sessions are largely isolated; character memory resets between interactions.

**Assessment:** No cognitive architecture. Prompt engineering with conversational context.

### 3.4 Replika

Replika uses a proprietary fine-tuned transformer with adaptive behaviour that develops over approximately two months of interaction — vocabulary mirroring leading to proactive engagement patterns. Relationship type (friend, partner, mentor) modulates behaviour via prompting and memory state. Memory includes short-term context (clears on inactivity), long-term facts (manually editable), and AI-generated diary entries — but no consolidation or decay (DataStudios, 2025).

**Assessment:** More adaptive than static-slider platforms but no formal personality model, emotion model, or computed drives.

### 3.5 Soul Machines

Soul Machines claimed biologically-inspired cognitive modelling with "virtual neurotransmitters" and sensory/motor/attention/autonomic layers. No technical papers exposing actual computational depth were found. The company entered voluntary receivership in February 2026 (KPMG sale). Human OS 5.0 with long-term memory was planned but unreleased.

**Assessment:** Marketing claims unsupported by published technical detail. No longer operational.

### 3.6 Hume AI

Hume detects 50+ emotion dimensions from voice prosody, facial expressions, and language. EVI 3 outperformed GPT-4o on emotion detection benchmarks (Hume Research, 2026). However, Hume is an emotion perception layer, not a cognitive architecture — it detects what the human feels, not what an AI agent feels. No internal affective state, personality model, or drives exist for the agent itself.

**Assessment:** Impressive perception. Not a cognitive architecture for agents.

### 3.7 Summary

No commercial platform implements computed emotional appraisal from stimulus dimensions, dynamic personality that evolves through experience, motivational drives as computed intensities, or theory of mind as maintained mental models. The industry standard is static configuration (personality sliders, emotion labels, authored goals) with persistent but unconsolidated memory.

---

## 4. LLM-Based Cognitive-Affective Systems (Academic, 2024–2026)

### 4.1 Emotion Models

**Sentipolis** (Fu et al., ACL Findings 2026; arXiv:2601.18027): Continuous PAD (Pleasure-Arousal-Dominance) emotional state with exponential decay (120-minute half-life), dual-speed emotion dynamics, and emotion–memory coupling for social simulation. Addresses "emotional amnesia" in LLM agents. PAD is set directly from emotion labels, not derived through appraisal — there is no SEC→OCC→PAD computation pipeline.

**GARP** (Nov 2026; arXiv:2611.11064): LLM-driven emotional appraisal (replacing hand-crafted rules) with OCC emotion categories, PAD mood space, inter-agent emotion contagion, and mood-congruent memory recall. The closest academic system to CARMA's appraisal pathway. Lacks CAPS personality dynamics, habituation, drives, trust formation, knowledge graphs, or behavioral attractors.

**Chain-of-Emotion** (2024, PLoS ONE): Appraisal-based emotion simulation for game agents with a separate LLM call per message for emotion appraisal. References appraisal theory broadly but does not compute full SEC dimensions or OCC categories.

**Drift** (Deeley, 2026; Authorea preprint): Scherer-lite appraisal (5 checks) with per-memory Q-learning mood adjustment. No personality, no drives, no habituation, no theory of mind. Partial integration of memory and mood only.

**PersMem** (2026; arXiv:2609.34372): Trait-conditioned affective appraisal with dual-pathway memory. Fixed trait vector; no dynamic personality evolution.

### 4.2 Dual-Process Architectures

**Buscaroli & Tamburini** (LREC/CAS 2026; ACL Anthology): "Feeling First, Speaking Second" — a dual-process cognitive-affective architecture with Appraisal → Plan → Formulation pipeline, long-term memory, dynamic emotional states, personality, and goals. Evaluated in simulated narrative scenarios with LLM-as-judge. The authors' own finding is significant: strategic planning overrides emotional authenticity — the LLM prioritises task completion over emotional coherence. This confirms the fundamental challenge of LLM-based cognitive architectures: the model satisfices rather than integrating computed affective state.

**Limitations:** No CAPS topology, no habituation, no drives as computed intensities, no trust formation, no knowledge graph, no behavioral attractors, no consolidation, no computed appraisal dimensions (SEC/OCC). The architecture is a planning pipeline with emotional preprocessing, not an integrated cognitive-affective system.

### 4.3 Drive and Motivation Systems

**Sophia** (Sun et al., Dec 2025; arXiv): "System 3" with Curiosity, Mastery, Relatedness drives modelled as Persistent-POMDP. 36-hour deployment prototype with narrative memory and self-modelling. Closest to CARMA's drive subsystem, but drives function as task-generation labels rather than computed intensities derived from information-gap theory (cf. Loewenstein, 1994).

**MindForm** (Mavlonov, Zenodo, Aug 2026): Multi-node architecture covering Trait, Character, Cognitive Patterns, Motivation, Self-Concept, Social Expression, Memory, and Behaviour. SDT-based autonomy/competence/relatedness as tensions with asymmetric satisfaction/frustration dynamics. The most architecturally ambitious design found. **However:** this is a paper series only — no released implementation was found. No CAPS, no appraisal (SEC/OCC), no habituation, no trust formation, no knowledge graph with affect.

**Desire-driven Autonomy** (Dec 2024; arXiv): Theory of Needs-inspired task generation where agents generate activities from internal motivations. Limited implementation.

### 4.4 Theory of Mind

**ToM-agent** (Jan 2025): Tracks beliefs, desires, and intentions with confidence scores and counterfactual reflection for open-domain conversation. Closest to computational ToM for LLM agents.

**ToMA / ToMAgent** (ACL Findings 2026): Theory of mind paired with dialogue lookahead for goal-oriented reasoning. Evaluated on the Sotopia benchmark.

**SELAgents** (Nature Scientific Reports, April 2026): PAD emotional state with Bayesian belief networks and game-theoretic strategy for social reasoning. Demonstrated 49% improvement in emotional intelligence scores. **However:** RL agents (10 agents, 200 timesteps), not LLM agents, in a toy environment. No personality dynamics or memory consolidation.

These systems implement ToM as prompting strategies or belief tracking, not as persistent mental models updated through interaction and stored across sessions.

### 4.5 Memory Architectures

**Microsoft Research** (May 2026): "Human-Inspired Memory Architecture for LLM Agents" — six cognitive mechanisms: sleep-phase consolidation, interference-based forgetting, engram maturation, reconsolidation, entity knowledge graphs, and hybrid retrieval. Evaluated on 13,127 VSCode issues. The most sophisticated memory architecture found. **Memory only** — no emotion, personality, or drives.

**SCM** (April 2026): Sleep-Consolidated Memory with NREM/REM phases, importance tagging, intentional forgetting, and computational self-model. **Memory only.**

**ExpGraph** (May 2026, UIUC/NTU/Meta): Graph-structured experience memory, model-agnostic. Evaluated on 10 benchmarks. Task performance, not cognitive identity.

### 4.6 Action Tendencies

**Emotional BDI Framework** (Electronics/MDPI, April 2026): Uses Frijda's action tendencies as intermediary between affective core and BDI executor with role-modulated realisation. Closest to CARMA's action tendency integration but lacks CAPS topology and experience-driven learning.

**AGIMUD** (Berga, Sep 2026; arXiv): Six basic emotions mapped to Frijda action tendencies (fear→flight, anger→attack) for MUD NPCs. Simple keyword mapping, not derived from computed appraisal dimensions.

Neither system derives action tendencies from a SEC→OCC→Frijda pipeline.

### 4.7 Dynamic Personality

**"Do AI Personas Grow?"** (Aug 2026; arXiv): Measures Big Five trait shifts after 11 life events. An evaluation benchmark, not an architecture.

**"Dynamic Personality in LLM Agents"** (Zeng et al., ACL Findings 2025): Environmental feedback drives personality evolution in Prisoner's Dilemma. Limited to game payoff → trait shift.

**Structured Personality Control** (Jan 2026): MBTI evolution through interaction via weighted type differentiation. Prompt-level modulation.

**Dynamic Personality via State Machines** (Feb 2026): Auxiliary classifiers estimate personality scores and update the system prompt.

All use Big Five or MBTI sliders. None implement network-based personality dynamics with connection weight learning, disposition modulation, or behavioral attractor settling that changes personality through computed experience processing.

### 4.8 Habituation and Sensitisation

**No implementation found within AI agents.** "Algorithmic Habituation" (Brain Sciences, May 2026) studies humans habituating to AI, not agents habituating to stimuli.

### 4.9 Persona Coherence

**Qi et al.** (ACL 2026 Long Papers; ACL Anthology 2026.acl-long.1336): "Beyond Static Persona Consistency: Dynamic Persona Coherence in LLM Role-Playing." Introduces L/M/S Psychological State Model, Persona Consistency Critic, and Persona Drift Suppressor. Reports 16–84% coherence gains. Addresses the persona maintenance problem but through prompt-level monitoring and correction, not through a persistent cognitive substrate.

---

## 5. Computational Personality Models

### 5.1 CAPS: Mischel & Shoda (1995, 1998, 2002)

Mischel & Shoda (1995) proposed the Cognitive-Affective Processing System (later Cognitive-Affective Personality System) as a theory of personality where individual differences arise not from trait levels but from stable patterns of if-then situation–behaviour contingencies. The theory posits a network of cognitive-affective units (encodings, expectancies, goals, affects, competencies, self-regulatory strategies) whose activation patterns produce distinctive behavioural signatures.

**Computational implementation:** Shoda, LeeTiernan & Mischel (2002; *Personality and Social Psychology Review* 6(4), 316–325) built a 20-unit constraint-satisfaction network (5 situation inputs, 10 cognitive-affective processing units, 5 behaviour outputs) demonstrating that stable if-then profiles and cross-situational variability can emerge from network dynamics. This is a computational CAPS implementation — but it is a toy demonstration: 20 units, no learning from experience, no real-world integration, no personality evolution through interaction.

**No subsequent computational implementation was found.** The 20-unit demonstration has not been extended, scaled, or integrated with any agent architecture in the intervening 24 years.

**CAPS-inspired work (2026):** Two recent papers invoke CAPS conceptually without implementing the network:
- **SPIN** (Deng et al., NeurIPS 2026; arXiv:2610.08328): Three zero-shot LLM calls compile a personality core, elicit cognitive-affective states, then read out decisions. CAPS-*inspired* prompting, not a network implementation.
- **Persona-CAPS** (Liu et al., EMNLP 2026; ACL Anthology 2026.emnlp-main.1495): Retrieval-based persona framework where personality is a corpus of if-then contingencies mined from ESM data. CAPS-*inspired* retrieval, not a network implementation.

### 5.2 Read & Miller: Virtual Personalities (2002–2018)

Read & Miller (2002; *Personality and Social Psychology Review* 6(4), 357–369) built a neural network personality model using the Leabra architecture (O'Reilly, 1998) — a biologically realistic learning algorithm combining Hebbian and error-correcting learning. The model has four layers: situational features (29 units), resources, approach/avoidance goals (BAS/BIS), and behaviours. Personality differences arise from variation in motivational system sensitivities, baseline activation of motives, and inhibitory strength. The model produces Big Five-like personality patterns from network parameter variation.

Extended in Read et al. (2010; *Psychological Review*) and Read et al. (2018; *Personality Neuroscience*; PMC6223645) with neurobiological underpinnings.

**This is the closest prior art to CARMA's personality dynamics.** However: no integration with LLMs, no emotional appraisal (SEC/OCC/PAD), no persistent memory, no drives as motivational forces, no theory of mind, no real-time operation. It is a research simulation demonstrating that personality-like patterns emerge from network dynamics, not a runtime architecture for agents.

### 5.3 MicroPsi / PSI (Bach)

Joscha Bach's MicroPsi implements Dietrich Dörner's PSI theory with a modulator space (6 modulators × 4 parameters), physiological, social, and cognitive drives, and node-based memory. The architecture is conceptually deep. **Status:** Inactive since approximately 2017. No LLM integration. The GitHub repository (joschabach/micropsi2) shows no recent activity.

### 5.4 Revelle: Computational Trait Analysis

Revelle & Condon (2015; *Journal of Research in Personality*) provide trait dynamics as an R package (`psych`). Narrow — trait mathematics only, no agent architecture, no emotion, no memory.

---

## 6. Integration Gap Analysis

The following table compares cognitive-affective subsystem coverage across the systems surveyed. "Implemented" means computationally realised and evaluated; "Proposed" means described but not implemented; "—" means absent.

### 6.1 Subsystem Coverage Matrix

| System | Appraisal | Mood | Personality | Drives | Habituation | ToM | Memory Consol. | Knowledge Graph | Attractors | Integration |
|--------|-----------|------|-------------|--------|-------------|-----|----------------|-----------------|------------|-------------|
| **Soar** (2008 module) | Implemented (basic) | — | — | — | — | — | — | — | — | Isolated |
| **CLARION** | Proposed | — | Proposed | Proposed | — | — | — | — | — | Theoretical |
| **Inworld AI** | Labels only | — | Static sliders | Authored | — | — | — | — | — | Configuration |
| **Convai** | Labels only | — | Static sliders | — | — | — | — | — | — | Configuration |
| **Sentipolis** | — | PAD (direct) | — | — | — | — | — | — | — | Partial |
| **GARP** | LLM-derived | PAD | — | — | — | — | — | — | — | Partial |
| **Buscaroli** | Dual-process | Dynamic | Static | Goals | — | — | Long-term | — | — | Pipeline |
| **Microsoft Memory** | — | — | — | — | — | — | Implemented (deep) | Entity graphs | — | Memory only |
| **Sophia** | — | — | — | Label-based | — | — | Narrative | — | — | Partial |
| **MindForm** | — | — | SDT traits | SDT drives | — | — | Proposed | — | — | Proposed only |
| **SELAgents** | — | PAD | — | — | — | Bayesian | — | — | — | RL only |
| **Read & Miller** | — | — | Leabra network | BAS/BIS | — | — | — | — | Emergent | Simulation |
| **Shoda (2002)** | — | — | 20-unit net | — | — | — | — | — | Demonstrated | Toy |
| **CARMA** | SEC→OCC→PAD→Frijda | PAD (derived) | CAPS 112-node | 4-axis + channels | Yes + sensitisation | Persistent models | Full pipeline | MindMap + affect | Weight learning | Closed loop |

### 6.2 Key Gaps

**No system outside CARMA implements:**

1. **SEC→OCC→PAD→Frijda appraisal pipeline.** Scherer's Component Process Model (2009) described it as "an ideal blueprint for agent models." No one has built it. Existing systems either use emotion labels (Inworld, Convai), set PAD directly (Sentipolis), or use LLM-inferred emotions without dimensional decomposition (GARP).

2. **CAPS as a running system.** Shoda's 2002 demonstration is a 20-unit toy. Read & Miller's Leabra network is a research simulation. SPIN and Persona-CAPS invoke CAPS conceptually. No production-scale CAPS implementation exists with experience-driven weight learning, disposition modulation, competition groups, and behavioral attractor crystallisation.

3. **Habituation and sensitisation.** No implementation found in any AI agent system. CARMA's noisy-OR habituation with 30-minute recovery half-life and irritation-based sensitisation with spill-over and recovery appears to be unique.

4. **The integration loop.** Individual subsystems exist in isolation: appraisal (GARP, Buscaroli), memory with consolidation (Microsoft), personality models (Read & Miller), knowledge graphs (ExpGraph), drives (Sophia), ToM (ToM-agent). No system connects them into a closed loop where appraisal feeds mood, mood modulates drives, drives generate goals, goals shape attention, attention biases memory retrieval, retrieval feeds theory of mind, personality evolves through CAPS weight learning from experience, and habituation modulates emotional responsiveness over time.

---

## 7. Positioning

CARMA is the first integrated cognitive-affective architecture for LLM agents. The claim rests on three contributions:

1. **The first production-scale implementation of Mischel & Shoda's CAPS theory** — 112-node topology with delta-rule weight learning, disposition modulation via 5 resolution types, competition groups with lateral inhibition, and behavioral attractor crystallisation through experience processing. Prior CAPS implementations are limited to Shoda's 20-unit toy demonstration (2002).

2. **The first SEC→OCC→PAD→Frijda appraisal pipeline for LLM agents** — a single LLM call per turn produces 8 SEC dimensions (plus optional agency checks), which are mapped to OCC emotion categories via AlmaPadTable projection, generate Frijda action tendencies, and feed PAD mood through intensity-weighted averaging. Prior systems either use emotion labels, set mood directly, or use LLM-inferred emotions without dimensional decomposition.

3. **The first closed cognitive-affective loop** — where appraisal, mood, drives, goals, attention, memory retrieval, theory of mind, personality evolution, habituation, and sensitisation are computationally connected and mutually modulating in real time. Prior systems implement at most 2–3 subsystems in partial integration.

The closest prior art in personality dynamics is Read & Miller (2002–2018), whose Leabra-based personality network demonstrates emergent Big Five patterns from network dynamics. CARMA extends this tradition by integrating network-based personality into a full cognitive-affective runtime with LLM integration, persistent memory, and experience-driven learning.

---

## References

### Classical Architectures
- Anderson, J. R. (2007). *How Can the Human Mind Occur in the Physical Universe?* Oxford University Press.
- Laird, J. E. (2012). *The Soar Cognitive Architecture*. MIT Press.
- Franklin, S. et al. (2016). "LIDA: A Systems-level Architecture for Cognition, Emotion, and Learning." *IEEE Trans. Autonomous Mental Development* 8(1), 19–30.
- Sun, R. (2016). *Anatomy of the Mind*. Oxford University Press.
- Marinier, R. P., Laird, J. E. & Lewis, R. L. (2009). "A Computational Unification of Cognitive Behavior and Emotion." *Cognitive Systems Research* 10(1), 48–69.

### Classical + LLM Integration
- Wu, R. et al. (2024/2025). "LLM-ACTR: ACT-R Decision Knowledge into LLM Agents." arXiv:2408.09176.
- Honda, K. et al. (2025). "ACT-R Memory in LLM Agents." *Proc. HAI 2025*. ACM.
- Ganeriwala, A. et al. (2026). "LLM-Facilitated Cross-Architecture Translation." arXiv:2611.40487.
- Wray, R. E., Kirk, J. R. & Laird, J. E. (2025). "Cognitive Design Patterns for LLM Agents." *Proc. AGI 2025*.
- Wray, R. E., Kirk, J. R. & Laird, J. E. (2025). "LLM-Modulo Cognitive Systems." *Cognitive Systems Research*.
- Sun, R. (2025). "LLMs as CLARION's Bottom Level." arXiv:2509.10972.
- Mekik, C. & Sun, R. (2026). "pyClarion." *Proc. ICAART 2026*. SciTePress.
- Rosenbloom, P. S. et al. (2024). "Common Model of Cognition Emotion Extension." *ICCM 2024*. arXiv:2412.16231.

### BDI + LLM
- (2025). "Survey: ML + BDI Integration." arXiv:2510.20641. 98 papers analysed.
- (2025). "AIWolf Agents: Hierarchical BDI + MBTI/Enneagram." *ACL Workshop*. ACL Anthology 2025.aiwolfdial-1.3.
- (2026). "Personality-Role-Belief Model for BDI Agents." doi:10.3390/mca31020037.

### Commercial Platforms
- Inworld AI. (2026). Emotion Documentation. docs.inworld.ai/docs/runtime-character-attributes/emotion/
- Inworld AI. (2026). Personality Documentation. docs.inworld.ai/docs/tutorial-basics/personality-emotion/
- Inworld AI. (2026). Goals Documentation. docs.inworld.ai/docs/tutorial-basics/goals/
- Convai. (2026). "State of Mind." convai.com/blog/convai-state-of-mind-how-emotions-drive-character-behavior
- Convai. (2026). Personality Traits. docs.convai.com/api-docs/convai-playground/character-customization/personality-traits
- qu3ry.net. (2026). "Character.ai's Personality Problem Is Deeper Than Prompting."
- DataStudios. (2025). "Replika Models Overview."
- Hume AI. (2026). Research. hume.ai/research

### LLM Cognitive-Affective Systems
- Fu, Y. et al. (2026). "Sentipolis." *ACL Findings 2026*. arXiv:2601.18027.
- (2026). "GARP." arXiv:2611.11064.
- Buscaroli, N. & Tamburini, F. (2026). "Feeling First, Speaking Second." *Proc. CAS @ LREC 2026*, 74–92. ACL Anthology 2026.cas-1.7.
- (2024). "Chain-of-Emotion Architecture." *PLoS ONE*.
- Deeley (2026). "Drift." Authorea preprint. doi:10.22541/au.177204201.13273275/v1.
- (2026). "PersMem." arXiv:2609.34372.
- (2026). "REMT." *Frontiers in AI*. doi:10.3389/frai.2026.1749517.
- Sun, Y. et al. (2025). "Sophia: System 3." arXiv.
- Mavlonov (2026). "MindForm." Zenodo.
- (2024). "Desire-driven Autonomy." arXiv.

### Memory
- Microsoft Research. (2026). "Human-Inspired Memory Architecture for LLM Agents."
- (2026). "SCM: Sleep-Consolidated Memory."
- (2026). "ExpGraph." UIUC/NTU/Meta.

### Theory of Mind
- (2025). "ToM-agent."
- (2026). "ToMA / ToMAgent." *ACL Findings 2026*.
- Oguntola, I. (2025). "Interpretable Theory of Mind." PhD dissertation, CMU.
- (2026). "SELAgents." *Nature Scientific Reports*.

### Action Tendencies
- (2026). "Emotional BDI Framework." *Electronics/MDPI*.
- Berga (2026). "AGIMUD." arXiv.

### Dynamic Personality
- (2026). "Do AI Personas Grow?" arXiv.
- Zeng, R. et al. (2025). "Dynamic Personality in LLM Agents." *ACL Findings 2025*.
- (2026). "Structured Personality Control."
- (2026). "Dynamic Personality via State Machines."

### Persona Coherence
- Qi, Y. et al. (2026). "Beyond Static Persona Consistency: Dynamic Persona Coherence in LLM Role-Playing." *ACL 2026 (Long Papers)*, 28942–28956. ACL Anthology 2026.acl-long.1336.

### Computational Personality
- Mischel, W. & Shoda, Y. (1995). "A Cognitive-Affective System Theory of Personality." *Psychological Review* 102(2), 246–268.
- Shoda, Y., LeeTiernan, S. & Mischel, W. (2002). "Personality as a Dynamical System." *Personality and Social Psychology Review* 6(4), 316–325.
- Read, S. J. & Miller, L. C. (2002). "Virtual Personalities." *Personality and Social Psychology Review* 6(4), 357–369.
- Read, S. J. et al. (2010). "Connectionist Models of Social Reasoning and Social Behavior." *Psychological Review*.
- Read, S. J. et al. (2018). "Neurobiological Underpinnings." *Personality Neuroscience*. PMC6223645.
- Bach, J. MicroPsi. github.com/joschabach/micropsi2
- Revelle, W. & Condon, D. M. (2015). "A Model for Personality at Three Levels." *Journal of Research in Personality*.
- Deng, Y. et al. (2026). "SPIN." *NeurIPS 2026*. arXiv:2610.08328.
- Liu, Z. et al. (2026). "Persona-CAPS." *EMNLP 2026*. ACL Anthology 2026.emnlp-main.1495.
- (2025). "Cognitive Core." ResearchGate publication 392774960.

### Surveys
- Kotseruba, I. & Tsotsos, J. K. (2020, updated 2025). "84 Cognitive Architectures." *IEEE*.
- Zylos Research. (2026). "Classical → Modern LLM Agent Architectures."

### Foundational Theory
- Scherer, K. R. (2001). "Appraisal Considered as a Process of Multilevel Sequential Checking." In K. R. Scherer, A. Schorr & T. Johnstone (Eds.), *Appraisal Processes in Emotion*, 92–120. Oxford University Press.
- Scherer, K. R. (2009). "The Dynamic Architecture of Emotion." *Cognition and Emotion* 23(7), 1307–1351.
- Ortony, A., Clore, G. L. & Collins, A. (1988). *The Cognitive Structure of Emotions*. Cambridge University Press.
- Mehrabian, A. (1996). "Pleasure-Arousal-Dominance: A General Framework for Describing and Measuring Individual Differences in Temperament." *Current Psychology* 14, 261–292.
- Frijda, N. H. (1986). *The Emotions*. Cambridge University Press.
- Loewenstein, G. (1994). "The Psychology of Curiosity: A Review and Reinterpretation." *Psychological Bulletin* 116(1), 75–98.
- O'Reilly, R. C. (1998). "Six Principles for Biologically Based Computational Models of Cortical Cognition." *Trends in Cognitive Sciences* 2(11), 455–462.
