# HANDOFF — casehub-neocortex

## Last Session

Completed #1381 (Rename CognitiveWorld to Psyche). Ready to land.

### #1381 — Rename CognitiveWorld to Psyche (done)

Systematic rename via IntelliJ refactor: `CognitiveWorld` → `Psyche`, `WorldSnapshot` → `PsycheSnapshot`, `WorldJson` → `PsycheJson`. Package `cognition.world` → `cognition.psyche`. 90 files changed. All Javadoc, comments, and test names updated. Consumer guide and contributor guide updated with vocabulary table (Engram, Inception, Connectome, Psyche, Cerebrum). `CognitionCore` and `cognitive-api`'s `cognitive.world` SPI package correctly left untouched. Build and all tests pass. Code review: clean, zero findings.

Note: "world" as a concept will come from quarkmind to describe the simulated environment a character inhabits — distinct from psyche (agent internal state).

## Immediate Next Step

#1382 — Gestation idempotency. Not started.
