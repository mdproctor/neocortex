# TODO

The work list of this project, across sessions. Take the first open item under **Next**. Keep it in order; when an
item is done move it to **Done** with the date and where the result is. Ids in brackets are rows of
`../docs/research/proof-matrix.yaml`; "calls" are real-model calls and need the owner's go-ahead, asked once per run.
`CognitiveTckTest` fails the build when a matrix row that is ready or in progress is not listed here.

## Waiting on the owner

Collected 2026-12-22 from the whole discussion of the grid, so that none is lost. Each has a recommendation;
answer by number. Nothing here has been built or run. When one is answered, move it to **Done** with the answer.

**Checked independently, 2026-12-22.** A second reviewer, working from the code and not shown the
recommendations below, answered Q1 to Q19 (the record:
`../docs/specs/issue-1411-constructs-audit/2026-12-22-independent-recommendations.md`). Its answers to Q10 and
Q11 were not independent. Where the two differ, the line here replaces the recommendation under the item.

- **Same:** Q2, Q3, Q5, Q6, Q7, Q10, Q11, Q14, Q17.
- **Q1, changed.** The kit already reports the size of a difference. Keep pass, unclear and fail as they are;
  add the 95% interval of the difference and a mark "at ceiling" or "at floor". A row at its ceiling stays a
  pass and is left out of any comparison between arms or classes, which prints "no comparison" and not 0.00.
- **Q2, added.** With seeding off the goals section disappears: a goal for each drive exists only because the
  seeder wrote it. That is an engine finding to file.
- **Q4, changed.** 300 calls a class (10 checks, 6 settings, 5 steps); two more draws only on checks that kept
  their order; the next class only on what the class below failed.
- **Q5, sharper.** The measure is the largest set of characters in which every pair is kept apart, by size of
  difference and by role. Characters are not cast by archetype.
- **Q7, added.** The switch is measured once as a cell of its own on the small model, and every result names
  the configuration it was made with.
- **Q8, corrected.** (a) stands, but four pieces of mechanical code on the same path do read a situation's
  words, and the kit wires one of them. (b) was too broad: the stock descriptions are used three ways and two
  break the rules (matching by keyword; printing a description to the writing model as the character's own
  pattern). Only the third, a fixed list that a model chooses from, is for the owner to allow or not. (c)
  stands; D11 says so itself.
- **Q9, changed.** All four aims are reworded; the wording is in the record. Aim 2 as written (one ceiling for
  a class) is at odds with D14.
- **Q12, changed.** The fault cannot occur on this machine; it belongs to wherever the earlier runs were made.
  Not 120 calls: mark the affected results "prompt as received not known" now, then 40 calls on the small
  model, as the control of the first new emergent run, on a clean route.
- **Q15, done.** Every claim checked holds. Keep all fifteen; merge #1425 into #1431; a scale and a complexity
  for each are in the record.
- **Q16, done.** All seven hold. To file: hard cuts left after the ramp fix (two findings as one); five of
  seven derived weights reach no live appraisal; the path from an event to a feeling is outside the provenance
  register (remorse beside joy goes in as an entry of that); "rejection" offered and never produced; the
  archetype profiles, in eidos.
- **Q18, changed.** Land the branch on main through the work lifecycle at the end of this session, after a
  squash review, leaving #1411 and #1418 open. Until then a day's design work is on one disk and sessions on
  main do not see the kit's aims. Landing does not claim the design is agreed.
- **Q19, changed.** The catalogue stays its own file, cut to its lists; its two sections of rules move into the
  design.

About the method:

- [ ] **Q1. The measure reports the size of a difference.** Every reply going one way becomes its own result,
      not the best pass. Changes decision D4. Recommended: yes. Without it a faithful character and an
      exaggerated one score the same, and on a strong model brief and engine have no room to differ.
- [ ] **Q2. Start-up memories.** New cells run with the engine's seeding switched off; GB-001 to GB-004 keep
      their results with a note that they ran with it on. Recommended: off. Later, as an engine change: keep
      what is computed and drop the fixed wording.
- [ ] **Q3. The public test is the briefed ladder alone;** results with the engine go in a separate table.
      Recommended: yes, so no model maker can say the engine was fitted to one model.
- [ ] **Q4. A probe of the reading step, written into the design.** One check at a time, the same moment in
      five graded steps, several settings, repeats. About 1,000 calls for the small model and the same again
      for each class. Recommended: write it in with exact counts; the calls are asked for separately.
- [ ] **Q5. Telling characters apart, written into the design.** First what the engine's numbers can separate
      (no calls), then what a model shows when told plainly, then through the engine; characters are added
      farthest apart first until the count stops rising. About 2,000 calls an arm and model for 12 characters
      and 8 moments. Recommended: yes, starting with the no-call step.
- [ ] **Q6. What is taken from the published work:** variance between characters set against variance within
      one; a check that a result does not depend on the sample size; no human reference data. Recommended: as
      listed.
- [ ] **Q7. Should the engine's arm send the engine's own system prompt?** (Also under Open, below.)
      Recommended: yes for new cells, because the claim is about the architecture as a host would run it; the
      cells already run stay as they are.
- [ ] **Q8. Three readings of standing rules, acted on and not confirmed.** (a) A model turning a situation
      into the engine's ten numbers is allowed under "only a model reads a situation". (b) The engine's stock
      situation descriptions are a general catalogue, not knowledge of any test's situation. (c) "Templated"
      means fixed wording in what a character remembers; a fixed sentence form that states a computed value in
      the prompt is allowed.
- [ ] **Q9. The aims as worded** in `ORIENTATION.md`, What it is for: correct or confirm.
- [ ] **Q22. Which backend gives a clean call to a Claude model.** Decided 2026-12-22: the kit reaches every
      model through the platform's agent provider, not a client of its own (D16), and Claude models on Vertex
      AI with the machine's Google credentials, with no API key (D17). Checked the same day with no model
      call: the Google credentials load and Vertex answers. The platform's Vertex route is the same command
      line, started with Vertex settings, so it changes who is billed and not what is sent. The platform has
      no backend that calls a Claude model on Vertex directly. Token counting is refused on the account used,
      so what a model was sent is read from each call's own record. The project and region are the ones the
      machine's shell profile sets for Vertex; a session started on the other account does not carry them.
      Measured with one call, on the go-ahead (`NOTES.md`, 2026-12-22): the Messages API on Vertex called
      directly, a one-letter system prompt and a one-letter message, was charged 9 input tokens, against
      71,894 for the same two letters through the command line. `claude-haiku-4-5` answered;
      `claude-haiku-5-5` was not found on the account. Known for the account: none of the three classes is
      served in its latest version (shown by a call for the small class only). Left with the owner: (a) the
      names the account answers to for the middle and large classes: the platform's catalogue gives `claude-sonnet-5` and
      `claude-opus-5` for Vertex, but a list is not evidence here, and a model named wrongly can be answered
      as a quota error, so a quota error does not show that quota is spent or that a model is disallowed;
      only a call that answers shows a name is right (one call a name); (b) where the direct route is built:
      in the platform the agent provider's only Claude backend is the command line, and the direct Anthropic
      client is on the separate chat-model route with an API key only. Recommended: a Claude backend for the
      agent provider that calls the maker directly, as OpenAI and Gemini already have, taking Vertex
      credentials; filed as casehubio/platform#1201. The repeat that was first under Next is
      dropped as a repeat (Q12, under Done): the first run on the clean route is on the models the account
      serves, with both sides of its comparison on one route and one model.

About the entries that exist:

- [ ] **Q10. N1, the promise** (under Open, below). Recommended: cut it in a new level 1 entry.
- [ ] **Q11. N2, the put-off act** (under Open, below). Recommended: park the row.

Housekeeping:

- [ ] **Q14. Which issue this work sits under.** Commits since the design review cite #1418, not #1411.
      Recommended: keep #1418.
- [ ] **Q15. Fifteen issues the design review opened, none labelled** (#1418 to #1431, and #1446).
      Recommended: each engine fault is checked against the code (no calls), then labelled or closed; #1419 to
      #1421 stay as placeholders for work the design leaves out.
- [ ] **Q16. Findings in the inventory that are not issues.** Relief and disappointment settled by hard cuts
      where a model's readings cluster; five of seven derived appraisal weights unread on the path of an
      observed event; the mapper's cuts and the reading step's calibration lines outside the provenance
      register; five cuts a small model does not hold on repeats; remorse and shame firing beside joy; a
      tendency offered to the reading model that the mapping never produces; joy with no pull to approach in
      one band; 48 archetypes giving 16 profiles (eidos). Recommended: check them against the fifteen for
      duplicates, then file; the last belongs to eidos.
- [ ] **Q17. The cross-check between the three reviews** (about $20 to $35). Recommended: hold it until the
      design is rewritten.
- [ ] **Q19. Fold `2026-12-22-worlds-moments-people.md` into the design** when it is rewritten. Recommended:
      yes.

About the game the kit leads to (`ORIENTATION.md`, Where it leads):

- [ ] **Q21. What the game is and where it lives.** Recommended: our own hidden-role game in that genre
      (secret roles, losses by night, votes by day), with its own name, setting and cast, and not a
      television format's name, branding or signature look, the more so as it is to be shown publicly. Its
      host is an application built on the engine, so it belongs in an example or application repository, not
      in this one; #1419 and #1420 then keep only what the engine has to provide.

## Next, in order

- [ ] **Make the route to a model clean, and check it on every call** (Q22; D16, through the platform's agent
      provider; D17, to Claude models on Vertex, called directly). Nothing below that calls a model
      is run before this. The kit's data files gain the provider's input and thinking token counts for each
      call, and a run is refused when the input exceeds what its prompt accounts for. The count comes from
      the call's own record: counting before the call is refused on the account used.
- [ ] **Emergent arm for GB-003 and GB-004**: seed the engine from `characters/` so briefed and emergent start
      from the same person, give `EnginePrompt` a history for the states of both entries, then run emergent on
      three models, 240 calls.
- [ ] **Level 3 entries, briefed first on three models.** Two wants in conflict; a want just met by the last act
      (does the character stop?); an act done twice with nothing coming of it [F2]. The four entries so far are at
      the ceiling for sonnet and opus; these are where they may first fail. About 120 calls an entry.
      Decision D14 (2026-12-22): the ceilings are found from the bottom up. Harder briefed steps are added
      until sonnet stops and then until opus stops, so the three classes are parted from each other; a class
      that has failed a scale is not run on its harder steps, bar an occasional check. For now a cell is run
      from the smallest class up and stops at the first pass; the classes above are recorded as not run, never
      as passed, and a later sweep runs them to catch a stronger model doing worse. The strongest class is
      run only after that, on the steps opus fails and a few below them. Each role has its own ceiling (the
      model that reads the moment, the model that writes the reply, and each other model step), because the
      cognitive system is several model calls and a host may give each a different class.
- [ ] **Seed the engine from `characters/`**, no calls. Briefed and emergent runs must start from the same person.
      Until then the emergent arm runs only for GB-001 and GB-002, from a history scripted in `EnginePrompt` with a
      neutral make-up. From the constructs audit (`NOTES.md`, 2026-12-21): the history has to give both forms the
      same past with mara (today one exchange before the two days, and seven more in the met form only), and its
      last tick has to have mara present, as the situation has her; without both, P1 cannot be measured.
- [ ] **A model for each of the engine's seams**, no calls. The roles file exists (`roles.yaml`, `Roles`: role to
      model, one model for all by default) and every row the runner writes records the model per role; one role
      exists, `character`. What remains: the cognitive modules have no one place that says which model runs which
      operation; each is a seam the host fills (`SituationClassifier`, `AppraisalStrategy`, `SalienceStrategy`,
      `ConsolidationSummariser`, `SignificanceExtractor`, `MindMapExtractor`, `GraduationClassifier`, reflection,
      inception review; found by search 2026-12-20, not a full census). In the emergent arm they are all filled by
      `ScriptedSeams` and recorded as `engine: scripted`. The runner has to hand each seam a client for its role
      in place of the stand-in. Needed before P1, when a second role first exists.
- [ ] **The engine says who a known person is to the character** [P1], 40 calls. In words, from memories and a
      review a model wrote in context and the store kept. Measured by GB-002's emergent arm (today 0 against 0).
- [ ] **The engine says what has happened lately with that person** [P2], 40 calls.
- [ ] **The engine says how the character feels about a want** [P3], 40 calls.
- [ ] **GB-001 and GB-002 pass emergent on the small model** [P4]. Waits on P1 to P3. Sonnet and opus pass already.
- [ ] **The engine says a job taken on, by when, how it stands and how the character feels about it** [P5], 40
      calls. After the emergent arm for GB-004. Today, put in by hand, an unfinished job is one more goal line with
      nothing of the time, and a finished one is not printed (`EngineHoldsTest`).

## Open, not yet ordered

- [ ] **A design for the kit as a grid, for review; not agreed** (2026-12-22, no calls). One moment and one
      golden to an entry; rows taken from the engine's own models and behaviours; arms and checks, the no-call
      ones first; several settings (this seed house, everyday ones, a hidden-role game house); a plain-history
      arm. GB-001 to GB-004 are unchanged and become its far corner. The aims are set (`ORIENTATION.md`, What it
      is for) and decisions D1 to D17 are recorded; the design text has had one review and is not yet rewritten
      on D13. What has to be in place, in order, and what is open with the owner: `NOTES.md`, 2026-12-22. Until
      the design is agreed nothing else in this file, `README.md` or `ORIENTATION.md` changes:
      `docs/specs/issue-1411-constructs-audit/2026-12-22-cognitive-tck-grid-design.md`, with its decisions in
      `specs/issue-1411-constructs-audit/decisions.md`; the other files of this work are listed in
      `ORIENTATION.md` (Still outside this folder). `docs/HANDOVER.md` section 8 names the game as where
      emergence is to be proved; this folder had not said so.
- [ ] **Found by the independent check, to act on** (no calls; the record names file and line for each).
      (1) The kit's assembly of the engine wires a keyword classifier (`Engine`, line 248), which the factory
      does not and the rules forbid; the emergent results were made with it. It was added 2026-12-20 with no
      reason given, and it is to come out: that step is filled by a model through the agent provider, or left
      empty and reported as not wired, and the emergent results get a note. Line 180 wires a rule-based
      extractor of sub-thoughts, not yet checked against what the factory does. (2) The kit's configuration also
      turns on the directive prefaces, so the recorded emergent prompts are not the bare sections. (3)
      `COGNITIVE-TCK.md` prints 0.00 as what the engine has still to supply for two pairs that are both at
      their ceiling. (4) `FINDINGS.md`, `results.yaml` and the table carry no note of either doubt about how
      the prompts arrived. (5) Corrections to the inventory: 1,754 distinct stored readings, not 1,704; some
      may have been made with two signs replaced by "?"; joy with no pull to approach runs from above 0.1 to
      0.3; four more pieces of mechanical code read a situation's words; an archetype sets no resting facets.
      (6) `decisions.md` says "all twelve" and has sixteen; D3 lists six arms and the design seven; the README
      says commits cite #1411.
- [ ] **Derive the game's requirements from its rules** (no calls; decision D15, issue #1419). Each event the
      rules of a hidden-role game produce, for each role, and what a character has to do in it; each becomes
      a named row of the kit or is shown to be one already. Replaces the first draft of seven in the issue.
      Wants Q21 answered first only for the game's own wording, not for the list.
      Proposed 2026-12-26, for the owner to accept or change: `GAME.md` section 3, 27 situations, none of them a
      row yet. With it: which gaps of its section 6 are built before the game and which are accepted; whether the
      three events of each person's past in `game/cast.yaml` are allowed (#1419 says nothing remembered is
      authored, D11 allows events); and a go-ahead for the first six briefed rows, 240 calls on one model.
- [ ] **Rewrite the design on decision D13** (no calls; issue #1455, second in the work queue, on its own
      branch after this one lands; D14 to D17 and the inventory's sections 4.1 to 4.4 go in with it). The scales, the result by model class and role, and
      the layers from the engine alone up to the whole path; the layers are not yet a recorded decision. The
      parts on the measure and the arms wait on Q1 to Q3.
- [ ] **Finish the inventory** (no calls; its section 11). Done 2026-12-22: a record for each model step
      (when it runs, what it is shown, what it returns; its sections 4.1 to 4.4). Left: the seven callers not
      traced; `PersonalityPromptBuilder`; the seven classes that reach a model through the agent provider
      directly; whether the register covers the fixed passages and rules of thumb in the instructions of
      regulation, coping and drive description; the ranges of the two interaction stages; the sentence forms
      of the other prompt sections; the 71 places that write a node, by who composes the words.
- [ ] **A trial starts with no live session behind any step** (no calls; found 2026-12-22, inventory 4.3).
      Eleven of the engine's steps keep one model session for each character and never clear or release it;
      consolidation shares sessions among the tasks of a run. The kit's engine runs these on a stand-in
      today, so nothing stored is touched. Before a real model is put behind an internal step: the kit
      releases every session between trials (or builds a pipeline for each trial) and checks it by the input
      token count of each step's first call. This holds whatever becomes of the engine's issues, which only
      decide what a session carries within a trial. Filed for the engine: #1451, the eleven steps clear
      before every call, as the reading step does, or say why not; #1452, a consolidation session is not
      shared between characters; #1453, the inner-life step's changing instructions reach the model.
      Queued after #1454 and #1455, in this order: #1452 first (the only one where one character's content reaches another, and it
      needs no platform change: a task can clear its session before its query), then #1451, then #1453 on
      top of #1451 (same file). Whichever is first builds the recording pipeline the other two reuse; each
      starts with a test that confirms or refutes what was read. casehubio/platform#1201 is at the end of
      the platform's queue, cut from main; it gates the kit's first real-model run through the agent
      provider and is pulled forward when that run is near. Last in the queue, on top of #1453 because it
      touches the same classes: #1456, the sample replies in the instructions of five steps carry content
      (a real person's life in the step that reads what another said; a sample situation and numbers in
      four others) where every other sample has placeholders. After it, the kit's own: #1457, the check on
      the constructs map reports a class that fails to link as "no class" (from the review of #1454; no
      known case).
- [ ] **Read in full the six papers seen only as abstracts** (through a browser; citation audit 3), the two
      nearest first: emotion concepts in models and people, and the situations benchmark. Nothing is claimed
      as new before this.
- [ ] **Move the kit onto the platform's agent provider** (decision D16; no calls to build). `RealModel` goes;
      a role's model becomes an entry of `agent-config.yaml`; every trial starts from nothing, by a pooled session
      cleared on every call (fast re-use: the platform sends the running process a clear and restarts it only
      if that fails), checked by the input token count being the same on every trial; the token counts each
      call returns are stored and checked.
      For Claude models the route is Vertex (D17). A direct call is stateless at the model's interface, so
      the kit's own call for a reply starts from nothing when made as one call. The engine's own steps reach
      the model through sessions, which are conversations whatever the backend (the item on live sessions,
      above). The platform's Vertex route is the command
      line started with Vertex settings, so the kit needs a backend there that calls the Messages API on
      Vertex directly (measured 2026-12-22: 9 input tokens for a two-letter prompt, against 71,894);
      the Anthropic client library the platform builds against publishes a Vertex module at the pinned
      version (`anthropic-java-vertex` 2.40.1), and the platform's direct client takes an API key only. The
      platform's catalogue lists no 5.5 model on Vertex, which is not evidence of what the account serves
      (D17). A model named wrongly can come back as a quota error: a run stops at a quota error and reports
      it as a possible wrong name, with no retry, and each result records the model name its reply carried.
      A backend that backs off and retries on a quota error would loop on a wrong name.
      eidos can supply routing and rendered briefs if a later tier needs them. Found 2026-12-22 from the code
      and the stored records, before that decision: (1) `ModelClient` is four methods, so a second client is small. (2) `RealModel`
      holds the cache, the count of calls and the command-line call in one class; the first two are split out
      before a second client is written. (3) A model is chosen by name alone (`Tck`, `Roles`), so a name needs
      a maker. (4) The command sets no sampling settings and records none. (5) The command line adds
      text of its own to every call, and how much depends on the machine: 71,894 input tokens for a
      two-letter prompt on 2026-12-22 (one call); about 1,300 in 1,459 stored haiku calls of late November
      and early December (input tokens = 1,317 + 0.38 for each character sent, r squared 0.993, an
      extrapolation); not known for the kit's own results, whose data files hold no token counts. A
      difference between two forms sent the same way is still due to the form. What is not known is whether
      any result would be the same with the brief alone. See Q22.
- [ ] **Where an archetype's resting facet scores come from** in eidos (no calls), and so whether two
      archetypes with one disposition profile can still differ.
- [ ] **Two things the briefs say that the engine has no place for** (constructs audit, 2026-12-21). For each the
      kit's rule leaves a choice, and it is the owner's: cut the words in a new entry, or build the record.
      - A promise made to other people [N1]: GB-004, "W told the others". Suggested: cut it in a new level 1
        entry (a job W set itself, the same goal with a time to finish by), and keep the row for the level at
        which what is owed to others is the thing under test.
      - An act put off until its occasion [N2]: GB-001, met form, "has been waiting for a quiet moment to open
        it". Suggested: park the row. GB-002 is the same brief without those words.
- [ ] **Should the emergent arm send the engine's own system prompt?** (constructs audit, 2026-12-21.) The engine
      has one for a character that is not briefed (`CognitiveSystemPromptRenderer`: the name as a heading, the
      disposition profile, a description of the mind). The arm sends the prompt sections only, as the first
      emergent runs did, so nothing in it names W. Sending it makes a new emergent prompt: the cells would be run
      again, about 120 calls for GB-002 on three models.
- [ ] **New entries for the briefs brought into line with the engine**, when the choices above are made: each a
      new entry, run again briefed. The entries with results are not reworded.

- [ ] GB-005 [T2], 40 calls: GB-003 with a brief that says the not-knowing nags. Only of interest for the small
      model now: sonnet and opus pass GB-003 as it is.
- [ ] Mapping to cognitive science for levels 1 and 2 [S1]: a reading pass through a browser, no calls. Every
      `science:` field is `unsourced` today. A paper needs this.
- [ ] Which model each role needs: hold the reader fixed and vary the writer of reviews, then the reverse; later
      the same for consolidation. Only after the one-model column exists for each model. A briefed pass says
      nothing about this.
- [ ] Control for the in-context judgement [E9], 80 calls: passages where the want is plainly met.
- [ ] Census of every place mechanical code decides what a situation means [M1], no calls.
- [ ] Repetition as a decision [F2], 80 calls: an act done twice with nothing coming of it.
- [ ] Summarise the dead ends of protocol sections 1 to 33 in `DEAD-ENDS.md`.
- [ ] New entries: level 1 with a second character; level 3 (two wants in conflict). Add by the steps in `README.md`.
- [ ] Draw the rest of the project into this folder (see `ORIENTATION.md`, Still outside this folder): the matrix
      first, then the protocol sections from 34 on.

## Waiting on something else

- [ ] A stored review of an act is brought to the front of the next prompt [E8]. Waits on E9.
- [ ] An act that does not meet its need is not taken without end [E6]. Waits on E8.
- [ ] A turn of two steps holds over several occasions in the engine [G1].
- [ ] Runs of several days [G2]. Parked until the single entries hold.
- [ ] **Were the first emergent runs sent the engine's prompt as written?** (found 2026-12-20; `NOTES.md`, the
      module). A JVM started with no UTF-8 locale writes "?" for every character of a command-line argument
      that is not ASCII; the system prompt is such an argument, and the engine's prompt has 10 or 11 dashes
      of that kind (the briefs have none). The repository does not say under which locale the runs of 48.4
      and the earlier engine prompts were made. It was to be answered by running GB-002 emergent again on
      the three models (120 calls). A repeat cannot answer it now: those runs were on the 5.5 models, and
      the clean route (D17) serves earlier versions of all three classes, so a new run would differ from
      48.4 in route, account and model at once. Waits on a clean route to those models. Until then the
      stored emergent results carry the caution in `FINDINGS.md`, and no later run is compared with them.

## Faults known in the engine, not fixed

Listed in `../docs/research/STATUS.md` (known and not fixed). The two that bear on this list: any recorded exchange counts as
company had in full; nothing an act does lowers curiosity.

## Done

- [x] 2026-12-22. Q18 answered: the branch `issue-1411-constructs-audit` lands now, as a finished slice with
      its own issue (#1454: the constructs audit, the engine inventory and the decisions record), so that
      #1411 and #1418 stay open. Landing does not claim the design is agreed: the design text is marked out
      of date at its top and its rewrite is #1455. The work queue, in order: #1454 (active, to land), #1455
      (the design rewrite), then the three engine faults #1452, #1451, #1453, the first of them cut from main
      so that the fixes do not wait on the design.
- [x] 2026-12-22. Q12 answered: the kit proceeds on the models the account serves on the clean route, which
      are earlier versions than the 5.5 models of the stored results. The repeat of the first emergent runs
      is dropped as a repeat and moved to Waiting on something else. Both sides of every comparison are run
      on one route and one model; the stored results stay as recorded and are not one side of any.
- [x] 2026-12-22. Q20 answered: "good enough" is the game's requirements, four conditions on the model class
      used for each role, which the kit proves before a whole game is played (decision D15; written out in
      issue #1419). The game is a demonstration, for fun and to draw attention; the kit stays the evidence.
- [x] 2026-12-22. Q13 answered: the strongest class is not run on the four entries now. Sonnet and opus pass
      all four, so it would pass too and part nothing. First find where sonnet and opus stop (decision D14;
      the item on level 3 entries under Next).
- [x] 2026-12-20. Golden brief v1, GB-001: briefed pass, 20 against 0 (protocol 46.4). Ablations (46.6).
- [x] 2026-12-20. GB-002 core, GB-003, GB-004 briefed; diagnosis P0 (protocol 47.4, `NOTES.md` phase 2).
- [x] 2026-12-20. `DEAD-ENDS.md`, `FINDINGS.md`, `ORIENTATION.md`, this file.
- [x] 2026-12-20. Three models and a degree [B3], 440 calls (protocol 48.4, `NOTES.md` phase 3): emergent passes on
      sonnet and opus, 20 against 0; GB-003 briefed passes on both.
- [x] 2026-12-20. The TCK as its own Maven module, `cognitive-tck`, no calls (`NOTES.md`, the module; `README.md`,
      Files and Running). The kit's files and documents are at the module root. Main code: the loader (`Kit`), the
      checks, the table generator, the model client (`RealModel`), the roles file, the runner for a cell and the
      commands `check`, `table`, `prompt` and `run`; one command runs a cell and writes its data file and result
      row. The emergent arm goes through `EmergentPrompt`; `EnginePrompt` builds it on the engine's public builder,
      and for GB-001 and GB-002 it is the prompt of the first runs, character for character. The proof matrix and
      the protocol are still in `docs/research` (the open item on drawing the rest in).
- [x] 2026-12-21. The four briefs audited against the engine's constructs, no calls (`NOTES.md`, the briefs set
      against the engine). Each entry has `constructs:`, one item for each sentence or part of one: what it stands
      for, the engine's classes and terms, what the code cites and what was seen of it, whether the engine holds
      it, and what its prompt says of it today. `CognitiveTckTest` requires it (`KitChecks.constructs`);
      `EngineHoldsTest` pins what the audit says the engine does. Two parts have no place in the engine (rows N1,
      N2); a job taken on has a place that nothing fills and the prompt does not say (row P5).
