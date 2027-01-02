---
layout: post
title: "Scope Flows Downhill"
date: 2027-01-01
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [bioml, compiler, memory-attributes, narrative-identity]
series: issue-1545-bioml-metamodel-overhaul
---

# Scope Flows Downhill

[Previously](/docs/blog/2027-01-01-mdp02-the-metamodel-nobody-wrote.md): the design spec — why the BioML compiler needed a metamodel, what the literature said, and the adversarial review that reshaped the approach.

The BioML compiler produced memories with zero canonical attributes. Event-type, period, related-entities, developmental-period — all absent. Downstream consolidation phases that switch on event-type, score entity co-occurrence, or track formative periods were operating on unclassified data. Every attribute that the compiler could have pre-computed, the LLM would have to re-derive later.

We built the compiler enrichment in a single session. What follows is how we approached three design problems that were more interesting than they first appeared.

## The scope problem

A biographical document has a natural hierarchy: periods contain events, events contain participants, participants have psychological observations. An event's temporal context is `event.when()`. A period's is `period.dateRange()`. A psych block's is whatever encloses it — the event's date if it's inside an event, the period's range if it's at the period level, nothing if it's on a bare entity.

The question: how do you get temporal context from a period through an event and into a psych block three levels down, without each method re-deriving it?

The answer is a record called `MemoryScope` — four fields (`period`, `relatedEntities`, `mentionedEntities`, `developmentalPeriod`), immutable, built at each level and passed to children. Each compilation method builds a scope from its own context and passes it down. Period builds one from `dateRange()`. Event builds one from `when()`, `relates()`, and `participants()`. Psych blocks inherit whatever they're given.

![MemoryScope flowing down the compilation hierarchy](images/2027-01-01-scope-hierarchy.svg)

The interesting constraint: cognitives and thematic lines get empty scope. A belief isn't an event — it's a characteristic adaptation (McAdams Level 2). Characteristic adaptations have temporal *scope* (the person held this belief during early adulthood) but not temporal *moment* (there's no specific date the belief occurred). Datelessness is the correct signal, not a missing value. The compiler makes this distinction by passing `MemoryScope.empty()` for adaptations and a populated scope for events and periods.

## Classification without an LLM

Event-type is the fine-grained classifier that consolidation phases consume — `ExperienceConsolidationPhase.graduatedNode()`, `DriveAdaptationPhase`, `BeliefRevisionPhase` all switch on it. The design temptation was to ask the LLM to classify each event during authoring. The spec went the other way: the block type already encodes the classification.

![Event-type classification rules](images/2027-01-01-event-type-rules.svg)

Three event types. Seven source paths. The rules are mechanical — `compileEvent` produces `observation`, psych `felt` produces `mood-snapshot`, psych `patterns` produces `reflection`. No ambiguity, no LLM call, no prompt engineering, no classification drift across runs.

The result on Darwin's biography: 100% event-type coverage across 359 memories, from 0%.

The key insight from the adversarial review was the separation: `event-type: "formative"` is the graduation *input* stored by `ExperienceEvents`. `cognitiveKind: "formative-experience"` is the graduation *output* set by `DefaultGraduationClassifier`. Different strings at different pipeline stages. I nearly renamed one to match the other — the reviewer caught it.

## Name and type in the same string

Entity resolution needed a format for `related-entities` and `mentioned-entities`. The obvious choice: parallel arrays — `related-entities: "Darwin, Bahia"` and `related-entity-types: "person, place"`. The less obvious choice, which the adversarial review pushed us toward: inline typed format — `related-entities: "Darwin[person], Bahia[place]"`.

Co-locating name and type in one string makes desync impossible. There's no way for the name list and type list to get out of step — they're the same value. The tradeoff: every consumer that splits on `,` and uses the name for node lookup needs to strip the `[type]` bracket first.

We updated eight consumers across four modules — `ExperienceConsolidationPhase`, `ConfidenceCalibrationPhase`, `EdgeInferencePhase`, `QualityInspectionPhase`, `ImportQualityGate`. Each one got a call to `ExperienceAttributeKeys.stripEntityType()` at its split site. The strip is a no-op on bracketless names, so memories from `ExperienceEvents` (which don't use the typed format) continue working unchanged.

The format also carries a prose-rendering instruction: when the engram renders `Darwin[person]` to the LLM brief, it can produce contextually appropriate prose like "Charles Darwin (a person)" — richer structured data means more nuanced briefing.

## One MindMap read, not 200

Developmental period maps a date to an age range using the subject's birth year. A biography with 200 events could incur 200 MindMap reads to look up the subject entity's `born` property.

The fix: `born` lives on the `@entity` block in the BioML format. During `compileEntity()`, when the entity matches the document subject, we cache the value in `CompileContext.subjectBornYear`. Every subsequent event reads from the cache. One MindMap entity creation, zero reads.

```
@entity charles-darwin
  type: person
  canonical: Charles Robert Darwin
  born: 1809
```

Age 23 in 1832 → `early_adulthood (18-30)`. The mapping is four thresholds: childhood (0–12), adolescence (13–17), early adulthood (18–30), adulthood (30+). Returns null when born year is missing or date is unparseable — no default, no guess.

## Where it landed

![Coverage before and after](images/2027-01-01-coverage-before-after.svg)

Every memory now carries its event type. 94% carry temporal context — the 6% gap is characteristic adaptations and thematic lines where datelessness is correct. 43% carry entity references — bounded by how many events have `relates` data in the authored BioML. 61% carry developmental period — bounded by parseable dates and available birth year.

The McAdams vocabulary (`narrative-role`, `agency-themes`, `communion-themes`) is defined as constants and engram mappings but deliberately unpopulated. Population is a judgment call — which events are turning points, which carry themes of agency or communion. That's consolidation work, not compilation. It's the next issue in the queue.
