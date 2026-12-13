---
layout: post
title: "Confidence That Earns Its Value"
date: 2026-12-13
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [confidence, calibration, corroboration, consolidation, cognitive-graph]
series: issue-1362-confidence-calibration-phase
---

# Confidence That Earns Its Value

A node in the cognitive graph has a confidence value. Right now it's static — set once during extraction and never touched again. A node mentioned in one passage with zero connections carries the same INFERRED confidence (0.7) as one mentioned in ten passages with fifteen edges. The number says nothing about how well-corroborated the knowledge is.

`ConfidenceCalibrationPhase` fixes this by adjusting confidence based on what the graph actually knows about a node. Three signals: how many memories mention it, how many edges it has, and how many distinct source passages contributed to it. Each signal saturates — the tenth edge matters less than the third — so raw counts get normalised through a linear saturation curve before combining into a weighted score.

The formula is straightforward:

```java
edgeScore    = min(1.0, edgeCount / 10)
mentionScore = min(1.0, mentionCount / 5)
```

Weighted sum, configurable thresholds. Source diversity uses the `source-passages` property when it exists (import-path nodes carry it, generation-pipeline nodes don't). When absent, the other two signals absorb its weight. The phase doesn't require all three signals to be useful — two is enough.

## The origin constraint

The interesting part isn't the formula. It's the provenance-aware rule that governs how the score gets applied.

STATED confidence — extracted directly from a source document — is never lowered. If the source says Darwin was born in 1809 and the confidence is 1.0, corroboration can only raise it (which is effectively a no-op for values already at 1.0). The idea: source-grounded knowledge has a floor. Corroboration can't undermine what a document explicitly said.

INFERRED and SPECULATED confidence — added by LLM enrichment or probabilistic reasoning — gets replaced freely. A speculative node with 0.3 confidence that turns out to have eight edges and four memory mentions deserves a higher score. The LLM's initial guess was just that — a starting point. The graph's evidence supersedes it.

This asymmetry is the whole point. Without it, calibration is just a normalisation pass. With it, the confidence model encodes the difference between "a source told us this" and "we figured this out from the evidence." Downstream consumers — behavioural synthesis, goal prioritisation, contradiction resolution — all weight their decisions by confidence. Getting the distinction right here propagates through everything.

## The number isn't enough

The design surfaced a question I hadn't thought through: a confidence value tells you *how much* to trust a node, but not *why*. 0.3 because it was speculated from one passage with no corroboration is very different from 0.3 because two sources contradicted each other. The number is the same. The appropriate response is not.

There are two levels of context. Structural metadata — the signal values themselves — is cheap and computable. Edge count, mention count, source count, origin. Store them as properties and any consumer can read them without parsing prose. But some reasons require judgment: "confidence reduced because the birth year conflicts with the timeline established by three other sources." That's a prose rationale, produced by phases like contradiction resolution, useful for human review and for agents that need to explain their reasoning.

This is a separate piece of work, but it shapes how I think about the calibration phase. The phase produces a score. Eventually it should also produce the evidence trail that justifies the score.
