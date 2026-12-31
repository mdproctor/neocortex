---
layout: post
title: "The Pipeline Knows Itself"
date: 2026-12-31
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [pipeline, configuration, reproducibility, engram]
---

# The Pipeline Knows Itself

The biographical pipeline has had a reproducibility problem since it was built. Run it twice and you get the same results — but you can't prove why, because the config that produced those results was never recorded. Worse: the pipeline had two config paths that silently disagreed about what the defaults should be.

## The Two-Path Problem

The generation pipeline constructs its phases through `InceptionConsolidationFactory`, hardcoding values like `threshold=0.3` and `maxPerPass=50` for experience consolidation. The CDI runtime path uses SmallRye `@ConfigMapping` interfaces with `@WithDefault` annotations — but those defaults say `threshold=0.5` and `maxPerPass=20`. Same phase, different values, depending on which door you walked through.

![Before and after: two paths with divergent defaults become a single source of truth](images/config-divergence-before-after.svg)

This wasn't a theoretical concern. Schema discovery had `threshold=0.7` in the factory and `0.8` in CDI. Edge inference was `enabled=true` in the factory (it always constructed the phase) but `enabled=false` in CDI (gated by `@IfBuildProperty`). Eight parameters across six phases were silently different between the two paths.

The fix was straightforward: pick a winner. The factory values are authoritative — they're what every biographical pipeline run has actually used. The CDI `@WithDefault` values were updated to match. A single config record is now the source of truth for both paths.

## Records with a SmallRye Bridge

The design needed to serve two masters: the generation pipeline (plain Java, no CDI) and the runtime scheduler (full Quarkus CDI with property-file overrides). We went with plain Java records as the config model, with a bridge to SmallRye.

Each existing `@ConfigMapping` interface was renamed with a `Cdi` suffix — `BehavioralSynthesisConfig` became `BehavioralSynthesisCdiConfig` — freeing the name for a record. The CDI interface gained a `default toRecord()` method that constructs the record from its property values. The generation pipeline constructs records directly via `defaults()`. CDI consumers call `cdiConfig.toRecord()`.

This gives the pipeline path portable, testable config records with no CDI dependency. And CDI consumers keep their property-file overrides — `application.properties` still works, it just goes through the bridge.

## The Config Tree

`PipelineConfig` is a composite record holding five stage configs. `GestationConfig` wraps 17 phase config records — the full consolidation pipeline. Every config has `enabled`, `defaults()`, and `toMap()`.

![PipelineConfig hierarchy: 5 stage configs, with GestationConfig wrapping 17 phase configs](images/pipeline-config-hierarchy.svg)

`GenerationConfig` was restructured to wrap `SubjectIdentity` (the who) and `PipelineConfig` (the how), with backward-compatible delegate accessors so existing code kept compiling. The 7-arg constructor that mixed identity fields with pipeline settings still works — it constructs the full tree internally.

## The Engram Records Its Birth Certificate

The practical payoff: the engram now records the config that produced it. A `pipeline_config` section in the JSON captures the full tree — every stage, every phase, every parameter value. Compare two runs by diffing their `pipeline_config` sections.

![Engram recording: PipelineEngramBuilder enriches EngramSerializer output with the config tree](images/engram-config-recording.svg)

`EngramSerializer` lives in `memory-seeding`, which can't depend on `generation-pipeline`. Rather than adding a cross-module dependency, `PipelineEngramBuilder` enriches the serialized engram JSON with the config section. The existing serializer is unchanged.

## What This Opens Up

The immediate value is reproducibility — when a run produces unexpected results, you can inspect exactly what config produced them. The deeper value is comparability: run the same input with different configs and diff the outputs against the configs. The config tree is just data — constructable, serializable, diffable. No experiment framework needed yet; the recording itself is the foundation.

The factory has no hardcoded values left. Every parameter flows from a config record. When a phase needs tuning, you change the defaults in one place and both paths pick it up.
