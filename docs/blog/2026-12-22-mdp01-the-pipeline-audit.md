---
title: "The Pipeline Audit"
date: 2026-12-22
author: mdp
entry_type: note
subtype: diary
series: issue-1414-pipeline-design-audit
projects:
  - casehubio/neocortex
tags:
  - pipeline
  - cognitive-model
  - design-audit
  - architecture
---

# The Pipeline Audit

The generation + gestation pipeline has been through substantial changes since the last Darwin run on December 13th — BioML schema work, idempotency verification, fitness audit, confidence calibration, quality inspection. Before running Darwin again as the definitive validation, I wanted to challenge the pipeline design itself. Not the code — the assumptions.

## The core tension

The pipeline is caught between two forces that pull in opposite directions: completeness and psychological fidelity. Structure helps completeness — you can check whether an entity is present, whether a relationship exists, whether a gap needs filling. But structure strips the prose an LLM works best with. A JSON triple `{source: "Darwin", target: "Emma", type: "married-to"}` is structurally correct and psychologically dead. The paragraph in `biography-v1.md` about Emma's letter on salvation — "Darwin kept the letter for the rest of his life and wrote on it: 'When I am dead, know that many times, I have kissed and cried over this'" — is structurally unrepresentable and psychologically alive.

The entity inventory + minimal BioML structure + multi-pass was the compromise. Claude ran an adversarial audit across three dimensions — generation pipeline, gestation pipeline, and cross-cutting concerns — and produced 15 findings.

## What the audit actually found

The findings clustered around five themes.

**Information bottlenecks.** The synthesis prompt told the LLM "only include relationships supported by the passage text provided" — but `parseSynthesis()` sends no passage text. The LLM was receiving contradictory instructions. That one was a bug, now fixed. The two-pass extraction (structure then enrichment) splits what might be a unified psychological insight across two calls that never see each other's output.

**Graduation bias.** The experience consolidation phase graduates memories into cognitive nodes using corroboration — repeated mention across passages. For biographical data where everything comes from the same extraction pipeline processing the same texts, corroboration is a frequency filter, not a quality filter. Darwin's mother dying when he was eight gets one mention. His voyage on the Beagle gets dozens. The graduation scorer promotes the well-documented over the formative.

**Contamination vectors.** Knowledge enrichment fills information gaps by asking the LLM to generate facts from parametric memory — then stamps the result with the same INFERRED confidence as text-grounded inferences. It was importing hallucination at face value. Changed to SPECULATED, which at least gives the downstream scorer a signal.

**Psychological fidelity gaps.** PAD affect is a single triple per node. Ambivalence — "torn between scientific ambition and love for Emma" — is structurally unrepresentable. Quality inspection checked 8 categories, all structural (orphaned nodes, weak edges, contradictions). None measured whether the graph had enough inner life for a believable character. Added four: `THIN_INNER_LIFE`, `MISSING_AFFECT`, `PERIOD_SKEW`, `COGNITIVE_TYPE_GAP`.

**The extraction bet.** No controlled comparison exists showing graph-mediated behaviour beats prose retrieval. The golden brief finding from the needs-and-goals work is uncomfortable: three plain sentences pass cognitive TCK entries where the pipeline's own prompt fails. That doesn't mean the graph is worthless — it handles completeness, gap detection, deduplication, CAPS input. But whether it produces better *behavioural selection* than simply retrieving relevant prose and letting the LLM reason over it directly is an open question.

## The architectural direction

The most useful thing that emerged from the conversation wasn't a finding — it was an architecture.

![Orchestrator architecture](images/orchestrator-architecture.svg)

The pipeline's current generation path collapses orchestration and prose generation into one LLM call. The BioML generator receives a condensed entity inventory and must do everything at once: understand the structure, decide what to generate, and produce rich psychological content. An LLM in structural/analytical mode produces psychologically thin prose. Not because the format matters (JSON vs prose makes no difference to a modern LLM) but because the *context* matters. If the LLM just spent its context window doing analytical work, it's anchored to that frame.

The fix: separate them. An orchestrator — which can be code, not a second LLM — reads the graph, selects situations that need content, assembles targeted briefs with participant disambiguation. A fresh LLM (pooled `AgentProvider`, cleared context) receives only the brief and writes rich content without structural contamination. "Fresh" means fresh context, not fresh process.

The orchestrator's job maps directly to the golden brief finding. Three sentences are enough: who the person is to the subject, what happened, how they feel. The orchestrator writes those three sentences for each situation. Systematically, from the graph.

The entity-relationship graph stores the structure. The brief renders it as natural-language participant introductions — "Charles Darwin, his wife and cousin Emma" — so the prose LLM resolves informal references without seeing edge types or confidence values. The graph's value shifts from being the LLM's input to being the orchestrator's planning surface.

## What was built

Three code changes landed on the branch. The synthesis prompt bug (contradictory reference to absent passage text). The enrichment confidence change (INFERRED to SPECULATED). And four psychological richness quality categories that measure what the existing eight structural categories miss.

A CAPS/BDI coverage matrix traces what every prompt section in the cognitive pipeline reads from the graph and confirms the generation pipeline produces it — no gaps found. And an observation list of five psychologically formative but rarely-mentioned Darwin events, ready to test whether graduation bias is real when the re-run happens.

## What comes next

Thirteen issues filed under epic #1432, ordered by context reuse: gestation hardening first (same codebase area), then extraction improvements, then graph model work, then the orchestrator refactor, then empirical validation. The Darwin re-run (#1415) is next — it uses the pipeline as it stands with the three fixes, and the observation criteria tell us which of those thirteen issues actually matter versus which are theoretical.

The orchestrator architecture is the biggest bet. Before committing to the refactor, a spike (#1441) compares output quality: same situation generated by the current single-call path versus a code-assembled brief fed to a fresh LLM. If the brief produces richer content, proceed. If not, the mode separation hypothesis is wrong and the architecture needs rethinking.

The pipeline has been through several iterations since the original Python version. This one feels different because the direction didn't come from finding more problems — it came from understanding what the pipeline is actually for. The graph is for orchestration and quality control. The prose is for the LLM. Mixing them in one context is the design flaw the earlier iterations were circling around without naming. 
