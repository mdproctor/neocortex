# CAPS/BDI Downstream Utility — Coverage Matrix

**Issue:** #1414 — Goal 8 analysis
**Date:** 2026-12-22

What the cognitive pipeline's prompt sections read from the graph, and whether the generation pipeline produces it.

## Coverage Matrix

| Consumer | Source | Node type / trait / property | Edge type | Pipeline produces? | Gap? |
|----------|--------|------------------------------|-----------|-------------------|------|
| BehavioralPromptSection | MindMap BEHAVIORAL | trait `CapsGenerated`; props `agent-id`, `dominant-input`, `caps-node-id`, `strength`, `source-count`, `source-names`, `context-outcome-ema`, `convergence-type`, `prompt-eligible`, `prompt-rank`, `situation-fingerprint`, `category` | — | Yes (BehavioralSynthesisPhase creates from graduated COGNITIVE nodes) | No |
| BehavioralPromptSection | MindMap COGNITIVE (intentions) | props `cognitiveKind=intention`, `agent-id` | — | Yes (MindMapExtractor enrichment → BiomlCompiler cognitive entries) | No |
| EmergentGoalPromptSection | GoalProposalOrchestrator + CognitiveGoalOrchestrator | GOAL nodes: props `priority`, `surfaced-count`, `source-drive` | — | Yes (BiomlCompiler compiles @goal blocks; GoalPrioritizationPhase computes priority) | No |
| CharacterDrivePromptSection | MindMap COGNITIVE | props `cognitiveKind=drive-intensity`, `agent-id`, `drive-type`, `intensity`, `description` | — | Partially — host must seed drive-intensity nodes; BiomlCompiler does not create them | **Yes** |
| NeedsPyramidPromptSection | MindMap COGNITIVE | props `cognitiveKind=drive-intensity`, `cognitiveKind=need-satisfaction`, `agent-id`, `drive-type`, `tier`, `satisfaction` | — | Partially — same host-seeded dependency as CharacterDrive | **Yes** |
| MoodPromptSection | MoodOrchestrator (in-memory) | PAD values (pleasure, arousal, dominance) | — | Yes (mood state from MoodOrchestrator, not directly from graph) | No |
| CuriosityPromptSection | CuriosityDrive + MindMap COGNITIVE | trait `CuriosityDescriptionGenerated`; prop `description`, `agent-id`; InformationGapScore from gap detector | — | Yes (CuriosityRefreshPhase computes signals) | No |
| EntityKnowledgePromptSection | EntityKnowledge (aggregated) | Node name, subgraphType; edge types (all); memories by domain; affect trajectory | All edge types | Yes (MindMapExtractor creates entities + edges; memories from passages) | No |
| ReflectionPromptSection | ReflectionEntry (memory store) | domain=reflection memories | — | Partially — BiomlCompiler creates experience memories; reflections need explicit @reflection blocks or enrichment | **Partial** |
| MentalModelPromptSection | MentalModelOrchestrator (runtime) | Bayesian posterior (beliefs, desires, intentions about interlocutor) | — | No — runtime-only, built from live conversation | N/A (runtime) |
| NarrativePromptSection | NarrativeOrchestrator (runtime) | Narrative state (affordances, observation sections) | — | No — runtime-only, built from live conversation | N/A (runtime) |
| DomainActivationPromptSection | DomainActivationSnapshot (runtime) | Pairwise correlations, trajectories, mood correlations, experience impacts across subgraphs | — | No — runtime-only, computed from accumulated domain signals | N/A (runtime) |

## What BehavioralSynthesisPhase Reads and Writes

**Reads from COGNITIVE subgraph:**
- Graduated experience nodes (created by ExperienceConsolidationPhase)
- Each node's text, name, and confidence (used as outcomeIntensity)
- Agent-scoped nodes via `agent-id` property

**Writes to BEHAVIORAL subgraph:**
- `CapsGenerated` nodes with: `caps-node-id`, `strength`, `dominant-input`, `source-count`, `source-names`, `context-outcome-ema`, `convergence-type`, `prompt-eligible`, `prompt-rank`, `situation-fingerprint`, `category`, `agent-id`

**Pipeline dependency chain:**
Passages → MindMapExtractor (entities + edges) → experience memories → ExperienceConsolidationPhase (graduation → COGNITIVE nodes) → BehavioralSynthesisPhase (CAPS settling → BEHAVIORAL nodes)

## Identified Gaps

### Gap 1: Drive-intensity nodes are host-seeded (documented)

`CharacterDrivePromptSection` and `NeedsPyramidPromptSection` read `drive-intensity` and `need-satisfaction` nodes from the COGNITIVE subgraph. These are host-seeded — the generation pipeline does not create them. CLAUDE.md documents this: "Character drives are host-seeded; facets are copied."

**Impact:** Without drive-intensity nodes, the character has no motivational drives in the prompt. The host (e.g., engine) must seed these from the agent's cognitive profile.
**Status:** By design — documented in consumer-guide §What a host must call.

### Gap 2: Reflection memories depend on BioML @reflection blocks

`ReflectionPromptSection` renders `ReflectionEntry` objects from the memory store (domain=reflection). The generation pipeline stores passage text as experience memories (domain=experience). Reflection memories require either:
- BioML `@reflection` blocks (which BiomlCompiler compiles as experience memories, not reflection domain)
- Runtime reflection generation by the cognitive pipeline

**Impact:** Low — the Darwin BioML has 5 @reflection blocks. But BiomlCompiler stores them as experience domain, not reflection domain. The reflection prompt section may not find them.
**Action needed:** Verify BiomlCompiler's handling of @reflection blocks — does it store with domain=reflection or domain=experience?

### Gap 3: No gap in entity/relationship/cognitive coverage

The generation pipeline produces all entity types, edge types, PAD values, cognitive-kind nodes (belief, intention, fear, desire, judgment, prediction), and memories that the downstream consumers need. The behavioral pipeline (CAPS settling) processes graduated cognitive nodes correctly. Goal nodes from BioML @goal blocks feed EmergentGoalPromptSection via GoalPrioritizationPhase.

## Summary

The generation pipeline covers the downstream consumers well for entity, relationship, cognitive, and behavioral content. The two gaps (drive-intensity, reflection domain) are either by design (drive-intensity is host-seeded) or a potential compiler mapping issue (reflection domain routing).
