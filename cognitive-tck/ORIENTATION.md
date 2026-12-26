# Orientation

Read this first. It is one page and says what this project is, where everything is, and what to do in a session.

## What the project is

One question: **can a character's needs and goals, held by the cognitive engine, decide what a language model has
the character do, with no briefing?** The cognitive TCK is how the question is answered, one small situation at a
time. Each situation (an entry, `GB-nnn.yaml`) has a golden brief: a hand-written prompt, with no engine, that
proves a model can handle the situation when told what it needs to know. The engine then has to reach the same
mark by itself. Where a model fails even when briefed, that is a limit of the model, and worth recording as such.

Tracked in issues #1255, #1411 and #1418. Everything a session learns goes into this folder, so the next session
starts from it and not from memory.

## What it is for

Aims, set 2026-12-22. They are aims, not results; the reasoning is in `NOTES.md`, the note of that date.

1. **Show how far the architecture takes a model.** On one model and one moment: the brief is what the model can
   do when told plainly; the engine's own prompt against the brief is where the architecture falls short; the
   engine's prompt against the same past given as plain text is what the architecture adds.
2. **Find the ceiling of each model class.** A situation that no current model handles, even briefed, stays in
   the kit and is reported as such. The kit does not set out to fix what models cannot yet do.
3. **Be a public test that model makers can aim at.** Open, run the same way on any maker's model, and hard to
   learn by rote.
4. **Foundations first.** Nothing is claimed about a strong model until the steps below that claim hold.

**Where it leads.** When the kit shows the engine is good enough on the behaviours a game needs, a whole
hidden-role game is played by emergent characters: several people, secret roles, votes and losses over days
(`../docs/HANDOVER.md` section 8; issues #1419 and #1420). The game is a demonstration, for fun and to
draw attention; the kit is the evidence. It is one setting among several and never the only proof. "Good
enough" is the game's requirements, which the kit proves first (decision D15; written out in issue #1419):
a named list of the behaviours the game needs, derived from its rules; each holding through the engine near
the mark its brief sets; a cast no larger than the model class keeps apart; and the game's host passing on
scripted stand-ins. Any application can state what it needs the same way, as a list of the kit's rows.

## Read, in this order

| # | File | What it gives you |
|---|------|-------------------|
| 1 | `ORIENTATION.md` | This page |
| 2 | `TODO.md` | What to do next, in order, and what is waiting on what |
| 3 | `NOTES.md` (last note) | What the last phase found and what it means |
| 4 | `COGNITIVE-TCK.md` | Which entries pass, briefed and emergent, on which model (generated) |
| 5 | `FINDINGS.md` | What has been shown and can be built on |
| 6 | `DEAD-ENDS.md` | What was tried and did not work, and what to do instead |
| 7 | `README.md` | The rules: what an entry is, levels, how to add one, how to run, what a paper needs |

Reference, when needed: `GB-*.yaml` (entries; each ends with `constructs:`, its brief set against the engine
sentence by sentence: what the engine holds of it and what its prompt says today), `characters/` (who the people are: personality and memories),
`GAME.md` and `game/` (the hidden-role game of issue #1419: its people, its situations, what they cover and what they
cannot; no model has been run on it), `results.yaml` (every run), `data/` (raw replies), `roles.yaml` (which model runs which operation).

## What the module does for you

This folder is the Maven module `cognitive-tck`. Its code (under `src/`) loads and checks the files above, writes
the table, builds the engine's own prompt for an entry, and runs one cell (an entry, an arm, a model) with one
command that writes the data file, the result row and the table. Do not write a runner, a loader or a model client
again: use these, and change them here when they fall short. The commands are in `README.md`, Running. None calls a
model unless it is started with `-Drealmodel=true`.

## Still outside this folder

The project is being drawn into this folder. These are still elsewhere and are pointed to, not copied:

| What | Where |
|------|-------|
| Every small claim, with status and numbers | `../docs/research/proof-matrix.yaml`, view `../docs/research/PROOF-MATRIX.md` |
| The protocol: predictions written before each run, and results (sections 1 to 48) | `../docs/research/2026-12-13-motive-system-protocol.md` |
| Status of the wider needs-and-goals work | `../docs/research/STATUS.md` |
| What was actually seen of each cited source | `../docs/research/2026-11-29-citation-audit.md`, `../docs/research/2026-12-12-citation-audit-2.md` |
| Published tests of emotion and persona in models, and what was seen of each (one in full, six abstracts) | `../docs/research/2026-12-22-citation-audit-3.md` |
| The design for the kit as a grid: for review, not agreed, not yet rewritten on decision D13 | `../docs/specs/issue-1411-constructs-audit/2026-12-22-cognitive-tck-grid-design.md` |
| The decisions behind that design, D1 to D17, each with what was given up | `../specs/issue-1411-constructs-audit/decisions.md` |
| What the engine holds, counted from the code, and where a model's stored readings fall | `../docs/specs/issue-1411-constructs-audit/2026-12-22-engine-inventory.md` |
| The settings, moments and people the design draws on | `../docs/specs/issue-1411-constructs-audit/2026-12-22-worlds-moments-people.md` |
| An independent check of the open questions, from the code: a recommendation and the evidence for each, the fifteen review issues checked one by one, and corrections to the inventory | `../docs/specs/issue-1411-constructs-audit/2026-12-22-independent-recommendations.md` |
| Provenance labels and the rule for them | `../docs/research/provenance-register.yaml`, `CLAUDE.md` at the repository root |
| The checks of the matrix and of the status file | `cognition-longitudinal/src/test/java/io/casehub/neocortex/cognition/longitudinal/` (`ProofMatrixTest`, `ResearchStatusTest`) |
| The tie between the first entries and the probes they came from: the briefs are those run there, and the kit's emergent prompt is the one that harness builds | the same module, `realmodel/CognitiveTckBridgeTest` |

## A session, start to finish

1. Read the files above. Take the first open item in `TODO.md`.
2. If it needs model calls: write the prediction in the protocol, commit and push it, then ask the owner once,
   stating the number of calls (the command `run`, started without `-Drealmodel=true`, gives the number). No calls
   without that go-ahead.
3. Do that one item. Small: one entry, 20 per form.
4. Record: the command `run` writes the result to `results.yaml` and the table; by hand, the result in the protocol
   and the matrix, a failed row in `DEAD-ENDS.md`, something that held in `FINDINGS.md`, and tick or reorder
   `TODO.md`. At the end of a phase add a note to `NOTES.md`.
5. Run the checks (`README.md`, Running), commit and push.

## Three things that are settled

- **Division of work.** Only a model reviews a situation, with the character's state in front of it. What it
  concludes is stored. Mechanical code retrieves, orders and computes over stored values (probabilities, Bayesian
  networks); it never reads a situation itself. Category keywords do not work.
- **Two kinds of character, never mixed.** Briefed (golden briefs) and emergent (the engine's own prompt). Nothing
  from a brief is copied into an emergent prompt; emergent text describes and never instructs.
- **Evidence.** Predictions before runs, exact n, the model named, nothing called validated. Nothing about minds
  or brains from memory: cite only what was read, and say whether abstract or full text.
