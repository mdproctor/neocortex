---
layout: post
title: "Hierarchy knows its place"
date: 2026-11-29
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [situational-personality, relational-schema, power-asymmetry, cognition]
---

# Hierarchy knows its place

The situational personality system has three social frames: collaborative, competitive, and hierarchical. Each frame detects when a social mode is active and shifts the agent's personality profile accordingly. Collaborative and competitive had a secret weapon that hierarchical didn't: they could use the agent's established relationship with the other person as a persistent signal.

The detection formula is `E = X * (1 + betaN * N) * (1 + betaR * R)`, where X is exogenous evidence (what just happened), N is endogenous (mood), and R is the relational gain. For collaborative mode, R is positive trust — an agent who already trusts someone gets a boost toward detecting collaboration. For competitive mode, R is negative trust. For hierarchical mode, R was zero. Always.

This meant a teacher talking to their student had no persistent hierarchical context. Every interaction started from scratch, relying entirely on the CAPS classifier to detect power dynamics in real time. The teacher-student relationship was invisible to the detection pipeline.

![Relational gain symmetry — before and after](images/relational-gain-symmetry.svg)

## The fix: one field, four changes

`RelationalSchema` gained a seventh field: `powerAsymmetry`, a double in [-1, 1]. Positive means the observer perceives the other person as superior; negative means subordinate; zero means peer. The sign convention follows the observer's perspective — different agents can perceive the same relationship differently through their perspectival overlays.

Four things changed to make it work:

**`SituationalEvidence`** gained `relationalPowerAsymmetry` alongside the existing `relationalTrust`. The builder got a two-arg `interlocutor(trust, power)` overload.

**`computeRelational()`** in `SituationalDetector` was hardcoded to read trust regardless of what the YAML config said. The `field` property on `RelationalConfig` was already there — it was just never dispatched on. A three-case switch fixed it.

**`situational-personality.yaml`** changed one line: `relational: none` became `relational: {field: powerAsymmetry, transform: positive_part}`. The `positive_part` transform means the relational gain activates when the other person is perceived as superior — which is the primary trigger for hierarchical deference.

**`RelationalSchemaEvolutionPhase`** got an inference mechanism. During consolidation, it reads the average dominance of relationship memories with the target. Consistently low dominance (the agent feels dominated) produces positive `powerAsymmetry` (the other is perceived as superior). The signal is negated and EMA-smoothed with the same alpha as trust formation.

## A bug the review caught

The initial `readPowerAsymmetry` method in `SituationalPersonalityParticipant` compared `targetAgentId` (a string like "bob") against `OverlayRef.sharedNodeId()` (an internal MindMap UUID). Different identifier spaces. Would have silently returned 0.0 in production — the entire feature dead on arrival, invisible to the detector-level tests because those build evidence manually via the builder.

The correct pattern was already in `AppraisalTickParticipant.resolveRelationalSchema()`: resolve the target's shared node first by matching the `agentId` property, get the node ID, then compare node IDs. Code review caught it; the fix followed the established pattern.

## What this opens

The hierarchical frame is the least explored of the three social modes. With persistent relational context, it can now differentiate between an agent meeting authority for the first time (pure CAPS detection) and an agent interacting with someone they already know has power over them (relational gain amplifies the signal). That distinction matters for agents whose personality profiles include Submissiveness shifts under hierarchy — the attractor profiles from #977 now have a persistent relational channel to ride on.

The inference mechanism uses PAD dominance rather than raw CAPS input activations, because CAPS inputs aren't stored as memory attributes. Dominance is a broader signal — an agent might feel low dominance in a confusing conversation that has nothing to do with power — but it's always available, and authored values provide the accurate baseline that inference refines over time.
