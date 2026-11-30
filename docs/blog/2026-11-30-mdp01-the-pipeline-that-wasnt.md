---
layout: post
title: "The Pipeline That Wasn't"
date: 2026-11-30
entry_type: note
subtype: diary
projects: [casehubio/neocortex]
tags: [cognition, disposition, jpaf, occ, personality-evolution]
---

# The Pipeline That Wasn't

The JPAF disposition evolution pipeline — the machinery that lets a cognitive agent's personality shift over time in response to experience — was correct, verified, and completely inert in production.

I found this during the design review for #1060. The pipeline's only real signal source, `RelationshipPressureSource`, translated `RelationshipEvent` quality signals into disposition term activations. Positive interactions reinforce the dominant Jungian function; negative ones engage the auxiliary. The logic was sound. The problem was upstream: `RelationshipProcessor`, the sole producer of `RelationshipRecorded` events, hardcodes `QualitySignal.NEUTRAL` on every event it creates. The pressure source's `relevant()` method filters out NEUTRAL. So in production, zero events ever reached the disposition pipeline. Every test that proved it worked used synthetic valenced events that the real system never produced.

The fix had two parts: make the existing interaction path actually deliver valenced signals, and add a second signal source from goal outcomes.

## The interaction path was already fixed

`InteractionAppraised` — added in #1060 — already works. `CognitionCore` derives quality from the appraisal's SEC conduciveness dimension after each interaction and fires `InteractionAppraised` directly to `DispositionSignalRecorder`. No CDI event, no intermediate observer. The signal carries real valence because it reads the appraisal, not the relationship event metadata. `InteractionPressureSource` translates it using the same JPAF mapping: positive quality reinforces the dominant term, negative engages the auxiliary.

That left `RelationshipPressureSource` as dead code. It could never receive a non-NEUTRAL event in production, and its function was now served by `InteractionPressureSource` on a better signal. We deleted it and its `@Observes RelationshipRecorded` handler in `DispositionSignalRecorder`. Clean removal — no production code referenced it.

## Goal outcomes as a second signal source

The issue's second scope item: produce disposition signals from goal outcomes. When an agent completes or abandons a goal, that outcome carries emotional weight — and the OCC emotion type tells us something specific about which cognitive function was engaged.

The pipeline already computes this. `GoalAffectPhase` runs during consolidation, appraises each goal node with OCC emotions, and stores the dominant emotion on the MindMap node as `outcome-emotion`. What it didn't do was tell anyone outside the consolidation pipeline.

We added `GoalOutcomeDetected` as a new variant of the `ConsolidationArtifact` sealed hierarchy. `GoalAffectPhase` emits it when a goal reaches a terminal state (completed or abandoned — not dormant, since dormant goals can be reactivated). The artifact flows through the existing consolidation pipeline unchanged: `GoalAffectPhase` → `ConsolidationScheduler` → `ConsolidationCompleted` CDI event → `ConsolidationMediator` → `CognitionCore.drainForAgent()`.

![Disposition signal flow — interaction and goal outcome paths converge at DispositionSignalRecorder](images/disposition-signal-flow.svg)

`CognitionCore` pattern-matches the new artifact type in its drain loop — the same spot where it already handles `RecurringThoughtDetected` — and routes it to `DispositionSignalRecorder.onGoalOutcome()`.

## The OCC-to-disposition mapping

The interesting design question: which disposition term does a goal outcome reinforce? A simple positive/negative split would collapse the OCC emotion data that `GoalAffectPhase` already computed. The OCC type carries richer information.

`GoalOutcomePressureSource` maps four OCC emotions to Jungian disposition terms:

| OCC Emotion | Disposition term | Why |
|---|---|---|
| Satisfaction | Dominant | Goal success affirms the primary orientation |
| Relief | Auxiliary | Success despite difficulty — the backup function was engaged |
| Disappointment | Auxiliary | Unmet expectations — the approach didn't work |
| Distress | Auxiliary | Painful failure — strong secondary activation |

The mapping follows Jungian type dynamics. Satisfaction — straightforward goal completion — reinforces the conscious primary function. But relief, disappointment, and distress all indicate the auxiliary was involved: relief because the outcome required struggle beyond the dominant's reach, disappointment and distress because the dominant couldn't deliver.

For OCC emotions outside these four, the source falls back to a binary split: completed goals reinforce the dominant, abandoned goals engage the auxiliary. The fallback is there for completeness — in practice, `GoalAffectPhase` produces one of the four mapped emotions for virtually every terminal goal.

## What this changes

The disposition evolution pipeline is no longer inert. Two real signal sources now feed it: `InteractionPressureSource` (from appraisal-derived interaction valence, every conversational turn) and `GoalOutcomePressureSource` (from OCC emotion-typed goal outcomes, at consolidation cadence). The `DOMINANT_AUXILIARY_SWAP` evolution type in Eidos — where an agent's auxiliary function overtakes the dominant after sustained engagement under strain — is now reachable through actual agent experience, not just synthetic test events.

The dedup rule from #1060 holds: each event type in the derivation chain has exactly one pressure source. `InteractionAppraised` owns interaction signals. `GoalOutcomeDetected` owns goal signals. No event produces activations through two paths.
