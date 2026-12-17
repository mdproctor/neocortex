---
layout: post
title: "Strip What You Don't Know"
date: 2026-12-17
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [bioml, schema-evolution, generation-pipeline, validation]
series: issue-1388-entity-first-generation
---

# Strip What You Don't Know

Continued from [Wiring the Plumbing](2026-12-17-mdp02-wiring-the-plumbing.md).

Decision D17 from the adversarial review established a pattern for schema enforcement: let the LLM generate freely, strip what the schema doesn't recognise, catalog the deviations, and let the schema learn from accumulated patterns. The first two entries in this series covered the design review and the data model foundation. This entry covers the validator itself — the component that actually sits between the LLM's output and the parser.

## The state machine

The validator processes raw BioML text line by line, before the parser tokenises it. It needs to distinguish three things: block headers (`@entity darwin`), metadata lines (`type: person`), and content that isn't metadata — relationships (`> friend-of darwin`), sub-block markers (`psych`, `computed`), and prose. Only metadata lines are candidates for stripping.

The tricky part is knowing which block you're in. BioML uses indentation-based nesting — an `@event` inside a `@period` inside an `@entity` is three levels deep. The validator maintains a block stack, pushing when it sees a block marker and popping when indentation drops. At any point, the top of the stack tells it which block type governs the current line.

Each block type carries a closed set of known keys, derived from the parser's existing switch statements. An entity knows about `type`, `canonical`, `aliases`, `confidence`, `source`, `layer`, `superseded-by`, `replaces`. An event knows about `when`, `where`, `source`, `confidence`, `relates`, `expand`, `grounds`, `description`. A `key: value` line whose key isn't in the set gets stripped from the output and recorded as a deviation.

Personality blocks needed special handling. Their keys aren't a fixed set — they're prefixed: `disposition-openness`, `attachment-style`, `facet-assertiveness`. The validator checks three prefix patterns (`disposition-`, `attachment-`, `facet-`) plus the standard `layer`/`superseded-by`/`replaces` that every block carries.

## Fix scripts — transform before you strip

The validator doesn't just strip. Known deviation patterns — things the LLM consistently gets wrong in predictable ways — get fix scripts. A fix script runs before the state machine, transforming the line before the validator ever sees it.

Two factory methods cover the common cases: `FixScript.rename("catalyst_for", "relates")` maps a synonym to the canonical key. `FixScript.drop("significance")` removes a field that has no schema mapping. Fix scripts are registered in a `FixScriptRegistry` and checked first-match-wins.

The distinction matters. A renamed field passes through validation — it's now a known key. A dropped field never reaches the deviation catalog — the fix script handled it, so there's nothing novel to record. Only genuinely unknown fields accumulate in the catalog as candidates for schema evolution.

## The catalog as a learning mechanism

The `DeviationCatalog` accumulates stripped deviations across subjects. Each entry records the block type, field name, stripped value, line number, and which biography produced it. The catalog has query methods — by field name, by block type, by subject.

The point isn't just cleanup. When the same unknown field appears across three or more subjects, that's a signal. `emotional_weight` showing up on events in Darwin, Napoleon, and Franklin means the LLM thinks this is a real field. Maybe it should be. Maybe it maps to something that already exists. Maybe the schema needs to grow.

The pattern is: generate freely → strip mechanically → catalog what was stripped → review the catalog periodically → write fix scripts for known patterns, propose schema changes for novel ones. The validator is the mechanical part. The catalog makes the learning possible.
