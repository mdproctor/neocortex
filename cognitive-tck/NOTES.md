# Notes between phases

One dated note at the end of each phase, newest last. Each has three parts: found, means, next. Keep a note short;
the detail is in the protocol section it names. `CognitiveTckTest` fails when the newest result in `results.yaml`
is later than the newest note.

## 2026-12-20. Phase 1: the first golden brief (protocol 46)

**Found.**
- With the cognitive system's own prompt, asked for a passage, W turned to mara 0 times of 20 whether company was
  unmet or met (40.5).
- With a hand-written brief and the same scene and request: 20 of 20 unmet, 0 of 20 met (GB-001, model
  `claude-haiku-5-5`).
- With any one of the brief's six parts removed it stayed at 10 of 10, and three sentences alone were enough: who
  mara is to W, what has happened, how W feels about it. Nothing that tells W what to do was needed (46.6).
- The cognitive system's prompt for the same state says none of the three in words: "1 relationship", "longest
  without contact 2 days", "Affiliation: 1.0" (46.7).
- Asking a model to label acts with no character in view failed (44.7). Asking it, in context, whether a want was
  eased gave NO 67 times of 80, on passages where the want mostly was not met; not yet told apart from a lean to NO
  (45.3).

**Means.**
- The small model can do this when the text is right. The gap is in what the cognitive system stores and says.
- What it must come to say is small and plain: a relationship in words, a recent memory, a feeling. These are the
  things a model should write in context and the store should keep.
- The emergent character is thinly primed: one recorded exchange, four things noticed, eight empty ticks. There is
  no character file behind it. `characters/` now holds W and mara as the briefs describe them; the cognitive system
  is not yet seeded from those files, so briefed and emergent runs do not yet start from the same person.

**Next, in order.**
1. Level 1 entries (the character alone, one want, the present state only), run briefed. The ladder starts at the
   bottom.
2. GB-002 (the core of three sentences) run at 20 per form.
3. Matrix row P0: the three core sentences added to the cognitive system's own prompt. Missing information, or a
   prompt that drowns it?
4. Seed the cognitive system from `characters/` so both arms start from the same person; then rows P1 to P3.

## 2026-12-20. Phase 2: level 1, the core, and a diagnosis (protocol 47)

**Found.** One model (`claude-haiku-5-5`), 20 per form, each brief run as first written.
- GB-002, the core of three sentences (who mara is to W, what happened, how W feels): briefed pass, 20 against 0.
- The same three sentences added after the cognitive engine's own prompt: 20 against 0 (matrix row P0).
- GB-004, level 1, a job promised for tonight: briefed pass, 20 against 0.
- GB-003, level 1, wanting to know what is in a ledger: briefed unclear, 4 against 0. In 16 of 20 W looks at the
  ledger and puts it off.

**Means.**
- The engine's prompt does not drown the behaviour; it lacks three plain things. That settles what to build.
- The simplest entry failing is the patience trait in its plainest form: a want stated, nothing in the way, and
  the model writes waiting. It may be the brief (it gives the want no cost of waiting) or the model.
- The levels do not yet order difficulty. The entries that pass all say what waiting costs the character
  ("the quiet has started to weigh", "it bothers W to leave a thing half done"); the one that fails does not.

**Next, in order.** Each needs the owner's go-ahead for its calls.
1. GB-005, level 1: GB-003's situation with a brief that says the not-knowing nags at W. 40 calls. Thin brief, or
   a lean to restraint? (matrix row T2)
2. Seed the cognitive engine from `characters/` so that briefed and emergent runs start from the same person. No
   calls. Until this is done the emergent arm cannot be run for any entry but GB-001 and GB-002.
3. Matrix rows P1 to P3 for GB-002, one at a time, smallest first: the engine comes to say who a known person is
   to the character, what has happened lately, and how the character feels, each from a review a model wrote in
   context and the store kept. Measured by GB-002's emergent arm (today 0 against 0).
4. The mapping to cognitive science for levels 1 and 2 (matrix row S1): a reading pass through a browser.
5. A second, larger model on the briefed arm of all entries, to start the table of models.


## 2026-12-20. Phase 3: three models and a degree (protocol 48)

**Found.** 20 per form; haiku, sonnet, opus (ids in the table).
- Emergent, the engine's own prompt with no briefing (GB-001 and GB-002, one run): sonnet 20 against 0, opus 20
  against 0, haiku 2 against 0. First emergent passes of the kit.
- Briefed GB-003 (a bare want to know): sonnet 18 against 0, opus 20 against 0; haiku had 4 against 0.
- Every other briefed cell: 20 against 0 on all three.
- Both predictions about the larger models were wrong (I expected them to fail or be unclear on these).

**Means.**
- For sonnet and opus the engine already says enough, for this one situation. Rows P1 to P3 (say who the person
  is, what happened, how the character feels) are what the small model needs, not a condition for emergence.
- GB-003's failure on haiku was the model's limit. GB-005 is no longer needed to explain it.
- The four entries are at the ceiling for sonnet and opus, briefed and emergent. They cannot tell those two
  apart or show where they fail. Harder entries are now the shortest way to learn anything.
- The emergent result is for a character primed by scripted steps, one occasion. No model wrote stored state.

**Next, in order.**
1. Seed the engine from `characters/` and add the emergent arm for GB-003 and GB-004 (the runner has it only
   for the company entries). Then run those emergent on three models: 240 calls.
2. Level 3 entries, briefed first on three models: two wants in conflict; a want that was met by the last act (does
   the character stop?); the same act already done twice with nothing coming of it (repetition, row F2). These
   are the owner's core concern and the first place the larger models may fail.
3. The audit of briefs against the engine's constructs (owner's rule), before any new brief is written.
4. The roles file, before a model writes any stored state.


## 2026-12-20. The kit as its own module (no calls)

**Found.** Nothing was run on a model.
- The kit is the Maven module `cognitive-tck`. Its files and documents are at the module root; its code loads and
  checks them, writes the table, and runs a cell with one command (`README.md`, Running). `run` calls nothing
  until `-Drealmodel=true` is given: before that it says how many calls the run would make.
- The emergent arm is built in the module through the engine's public builder (`Engine`, `EnginePrompt`). For
  GB-001 and GB-002, both states, its prompt is character for character the one the first emergent runs were
  built from (`CognitiveTckBridgeTest` in `cognition-longitudinal` compares them on every build).
- One class of the engine could not be constructed by a host with no container, though the public builder takes
  it (`DissonanceDetectionPhase`); its constructor is now public. Nothing else was missing.
- The machine this was done on starts the JVM with no UTF-8 locale. Such a JVM writes "?" for every character of a
  command-line argument that is not ASCII, and the system prompt goes to the model's command line as an argument.
  The engine's prompt for GB-002 has 10 such characters in the unmet form and 11 in the met form, all the same
  dash; the briefs, situations and requests of the four entries have none. Measured here with a two-line program
  (a dash sent as an argument arrives as the byte 3f), not with a model.

**Means.**
- Briefed results are not touched by the last point: nothing in what they sent is outside ASCII, and the
  situation goes by standard input as UTF-8.
- For the emergent results (48.4) and the earlier runs that sent an engine prompt, the repository cannot say
  whether the model received the dashes or "?" in their place: the data files keep the replies, not the bytes
  sent, and the locale of those runs is not recorded. The counts stand for the prompt as it was received. Until
  one run is repeated under a UTF-8 locale, a later emergent result must not be compared with them as if the
  prompt were the same.
- From now on a run cannot be altered this way without notice: the client refuses the call, the dry run says so,
  and each data file records the SHA-256 of the prompts sent.
- The emergent arm still starts from a scripted history and a neutral make-up, not from `characters/`. The
  module made that visible in one place (`EnginePrompt`); it did not change it.

**Next, in order.**
1. Repeat GB-002 emergent on the three models under `LC_ALL=C.UTF-8`, prediction first: 120 calls, the owner's
   go-ahead. Equal counts settle the question for this prompt; different counts mean the earlier engine-prompt
   runs measured a slightly different text, to be said in the protocol.
2. Then `TODO.md` as it stands: the engine seeded from `characters/` and the emergent arm for GB-003 and GB-004;
   level 3 entries briefed; the audit of the briefs against the engine's constructs.

## 2026-12-21. The briefs set against the engine (no calls)

**Found.** Nothing was run on a model. Every sentence of GB-001 to GB-004 was set against the engine's code, and
each entry now records the result under `constructs:` (34 items: a sentence, or a part of one where a sentence
stands for two things). The build requires it (`KitChecks.constructs`), and `EngineHoldsTest` pins what the items
say the engine does.
- **All but two things the briefs say have a place in the engine.** By how far the engine gets with each item:
  said in words 3, said as a number or a fragment 8, held and not said 6, a place that nothing fills 14, no place
  3. The 3 with no place are two things: a promise made to other people (GB-004, "W told the others", in both
  forms) and an act put off until its occasion (GB-001, met form, "has been waiting for a quiet moment to open
  it"). They are rows N1 and N2.
- **The three core sentences are where rows P1 to P3 said they were, and the code gives the cause of each.** Who
  mara is to W: the engine holds a profile of her and has a section that says it in words ("You know mara a
  little and feel some warmth toward them."), and that section prints only for a person present at a tick after
  an exchange with them. In the scripted history mara is present at the first tick only, so it never prints. What
  has happened: the time since the last exchange is printed as a fragment; the sittings are stored as experience
  memories and no section prints a memory. How W feels: a number and a stock goal line; a felt sentence would
  come from the appraisal of the situation by a model, and in the kit's engine that seam is a stand-in that says
  nothing. The mood section is left out while appraisal runs.
- **Once the relationship is said, the two forms will differ in it.** With mara present at the last tick the
  engine says "You barely know mara." in the unmet form and "You know mara a little and feel some warmth toward
  them." in the met form: the history gives one exchange before the two days and seven more in the met form only.
  The brief has the same sentence in both forms, and it is of a friendship, which one exchange is not.
- **The history ends with nobody present; the situation has mara at the bench.**
- **The emergent arm sends the engine's prompt sections and not its system prompt.** The engine has a system
  prompt for a character that is not briefed: the name as a heading, the disposition profile as terms with
  weights, and a description of the mind. Nothing the arm sends names W; the request does, in both arms.
- **GB-004, a job taken on: the place is a goal with a status and a time to finish by, and nothing in the kit's
  engine writes one.** Put in by hand, an unfinished job is one more goal line ("[HOPEFUL] Sort the spring trays
  by tonight [priority: 0.25]") with nothing of the time or of what is left. A finished one is not printed at
  all: only active and blocked goals are brought up, so the label the prompt has for a goal reached is never
  shown. Row P5.
- **GB-003, wanting to know: the place is a thing with an open question.** Taken off by hand, the thing is no
  longer named under curiosity. Nothing in the engine takes it off when the thing is read, and the engine has no
  sentence for a want that has gone.
- **GB-001's two forms differ in more than the state.** The unmet form has a sentence of personality ("W is not
  shy about starting a conversation.") and one of the situation ("mara being at the same bench and silent makes
  it sharper") that the met form lacks, and the entry says `personality: none`. GB-002 has neither sentence and
  the same counts on all three models.
- **Of the sources the code cites for these constructs, none is recorded as read in full.** The need to belong
  (Baumeister & Leary 1995) is among the citations not checked; the information gap (Loewenstein 1994) is a
  bibliographic record; mere exposure (Zajonc 1968) is in neither citation audit. One finding was read in part,
  for a want that rises while thwarted and falls when met (the protocol's B1). Each item says what was seen.

**Means.**
- By the rule that a brief says only what the engine could come to say, the four briefs stand except for the two
  things above. They are not reworded: a brief without them is a new entry, run again.
- P1 cannot be measured with the history as it is. Both forms need the same past with mara, long enough to be the
  friendship the brief states, and mara present at the last tick. That belongs with seeding the engine from
  `characters/`.
- How W feels has a place only where a model reads the situation (the appraisal seam). So P3 waits on a model for
  that seam, not on a new mechanism: the item "a model for each of the engine's seams".
- The emergent arm for GB-004 needs three things the engine does not do today: a goal written from what W took
  on, the time to finish by in the prompt, and a finished goal brought up with its feeling.
- The sonnet and opus passes of 48.4 were got with the need as a number and what happened as a fragment, and
  with no word of who mara is. What the small model lacks is the wording, as P0 said.

**Next, in order.**
1. `TODO.md` as it stands: the repeat of GB-002 emergent under a UTF-8 locale is still first.
2. Two choices for the owner, in `TODO.md` (Open, not yet ordered), each with a suggestion: what to do with the
   two things that have no place (cut in a new entry, or build), and whether the emergent arm should send the
   engine's own system prompt.
3. When an entry gets a history, or the engine changes, its `constructs:` are brought up to date in the same
   change: `EngineHoldsTest` fails when what they say of the engine stops being so.

## 2026-12-22. What the kit is for, and what has to be in place first (no kit run; two one-letter calls to measure the route)

**Found.**
- **The aims are set** (`ORIENTATION.md`, What it is for): show how far the architecture takes a model; find the
  ceiling of each model class and keep what none passes; be a public test model makers can aim at; foundations
  first.
- **How the kit is to be built** (decisions D1 to D17). From the smallest unit up, in layers. One moment and one
  hand-written golden to an entry. The brief first, with no engine; then the engine, primed with what happened
  and never with what it means, reading both the prose and the engine's own values. Rows are derived and counted
  from the engine's code, not picked. Where a model is in the path, what gets run is chosen from measured data.
  Several settings and casts (a workplace, friends, a family outing, a hidden-role game), none the only one.
  Nothing a character remembers is authored.
- **Counted from the code** (the inventory). The reading of an event becomes 15 feelings through 23 cuts: 103,680
  regions, 210 distinct sets of feelings.
- **Where a small model's readings fall** (1,704 stored readings, all haiku, no new call). 273 of 51,840 regions
  are reached, and 31 sets of feelings hold 95% of the readings. Five cuts are not held when the same prompt is
  read again: 14% to 18% of repeat pairs fall on different sides.
- **People.** The 48 archetypes in eidos give 16 distinct disposition profiles when a character is declared by
  archetype alone.
- **The kit has nothing hard enough.** All four entries pass briefed on sonnet and opus. The strongest class has
  not been run.
- **Published tests of models were read** (`../docs/research/2026-12-22-citation-audit-3.md`: one in full, six
  abstracts). They test a model given a persona or a situation in its prompt, most against human data; none
  tests an architecture that holds state. The one read in full reports that a model given many attributes at
  once keeps the most salient and drops the rest; that the models most faithful to an assigned trait exaggerate
  it far beyond how people differ; and that it ran no frontier model.
- **The route to a model adds text the kit did not write, and how much depends on the machine** (one call,
  2026-12-22, `claude-haiku-5-5`, command line 2.1.354, made with the owner's go-ahead). A one-letter system
  prompt and a one-letter message came back as 71,894 input tokens; 143 of the 214 output tokens were
  thinking. The reply spoke of "this session" and "another session". In 1,459 stored haiku calls of late
  November and early December the added amount fits about 1,300 (input tokens = 1,317 + 0.38 for each
  character sent, r squared 0.993; an extrapolation). For the kit's own results it is not known: the data
  files hold no token counts and the call records are not on this machine. The kit's 600 stored replies show
  none of sixteen tell-tale words (session, assistant, prompt and the like), so the answers stayed in
  character; that does not show the text was absent. The command sets no sampling or thinking settings and
  records none.
- **Called directly, the same two letters are 9 input tokens** (one call, 2026-12-22, made with the owner's
  go-ahead: the Messages API on Vertex AI, through the Anthropic Python client 1.11.0, no command line).
  `claude-haiku-5-5` was not found on the account, in its configured region or the global one; those two
  requests reached no model. `claude-haiku-4-5` answered, as `claude-haiku-4-5-20251001`: 9 input tokens, 46
  output tokens, nothing written to a cache and nothing read from one, 1.8 seconds, and no thinking. Counting
  the same request without running it was refused by a rule of the account, so the 9 is the call's own
  record. The two measurements differ in three things at once: the route, the account and the model version.
  What they show together is the size of what the command line adds on this machine, not a comparison of
  models.
- **The engine's model steps, read one by one** (the inventory, sections 4.1 to 4.4; no call). The first count
  of 28 was of classes that hold a session pipeline. 25 of them call a model, and so does the core itself,
  which had been set aside as wiring: 26 classes and 28 sets of instructions. Of the other three, one is a
  helper, one never calls and one calls through the extractor. Seven more classes reach a model through the
  agent provider directly and had not been counted. Each step now has a record of when it runs,
  what it is shown and what it returns.
- **Most of those steps keep a model session and do not clear it** (read from the engine's and the
  platform's code; not observed in a run). The reading step clears its session before every call. Eleven
  other steps open one session for each character and never clear or release it: the model has that step's
  earlier calls before it until the session passes a size limit or sits unused for five minutes. The
  consolidation steps share up to six sessions among the tasks of a run, named by the phase and not by the
  character; for seven of them one run holds the tasks of every character. An earlier audit (issue #935) had
  given each character its own session on the tick, and left open both whether earlier calls belong before
  the model and what consolidation does.
- **Fixed wording reaches a character by two routes not listed before.** Two consolidation phases write
  fixed sentences in the second person into the character's graph when the model gives nothing. The
  regulation message carries up to a dozen fixed passages chosen by thresholds over stored values, several
  ending in "Choose" and a strategy.

**Means.**
- A count from the code is the size of a mechanical check. It is not a list of cells to put to a model.
- A fail has three possible owners: the engine, the model, the item. Brief against engine on one model separates
  the first two. An ordered scale separates the third: a hard step is believed only when the easier ones pass.
- The measure rewards the largest split (20 against 0 is its best score). So it cannot tell a faithful character
  from an exaggerated one, and on a strong model brief and engine both pass with no room to differ.
- Taken from the published work: change one thing per comparison; the size of a difference beside pass or fail;
  variance between characters set against variance within one; prompts, exclusions and limits printed. Not
  taken: human reference data. Nothing here says how people respond.
- The kit reaches a model one way, the Claude Code command line. A public test needs a second maker's model and
  stated sampling settings.
- No arm has yet been shown to send a model the brief alone. A difference between two forms sent the same way
  is still due to the form; whether a result would be the same on a clean route is not known. Results stand as
  recorded, with how they were sent. No new run is made until the route is clean and the size of every call's
  input is recorded and checked.
- The kit was the odd one out: the engine it tests already reaches models through the platform's agent provider,
  which has backends for several makers, sampling settings, token counts on every result, pools and clearing
  policies. The kit moves onto it (decision D16). That does not by itself give a clean call to a Claude model:
  the platform's `claude` backend is the same command line run as a subprocess, and what it adds is not yet
  measured.
- Claude models are to be reached on Vertex AI with the machine's Google credentials (decision D17). Checked
  the same day with no model call: the credentials load and Vertex answers. The platform's Vertex route is the
  command line started with Vertex settings, so it changes who is billed and not what is sent; the platform
  has no backend that calls a Claude model on Vertex directly, and its catalogue lists Opus 5, Sonnet 5 and
  Haiku 4.5 there, not the 5.5 models the kit's results are on. Token counting is refused on the account used
  (a rule on which models may be called), so what a model was sent can only be read from each call's own
  record. Which Claude models the account serves is not established, and a list cannot establish it: lists
  for Vertex are not reliable, and a model named wrongly can be answered as a quota error (known from earlier
  use of the account, not reproduced here). Only a call that answers shows a name is right.
- The command line is not the lowest level. Under it is the model's own interface, which takes the system
  prompt and the message it is sent and nothing else; the direct call above is at that level. The platform
  holds two libraries for Claude. Its agent provider's only Claude backend (`ClaudeAgentProvider`) uses the
  one that starts the command line as a subprocess. The one that calls the interface directly is used only on
  the platform's separate chat-model route (`AnthropicNativeChatModel`), with an API key and not with Vertex
  credentials. For OpenAI and Gemini the agent provider already has backends that call the maker directly;
  Claude is the one maker reached only through a command line. A direct call is stateless at the model's
  interface, so the kit's own call for a reply starts from nothing when it is made as one call. That does not
  cover the engine's own steps: they reach the model through sessions, and a session is a conversation
  whatever backend is under it.
- A model step inside the engine is not a function of what its message is built from. For eleven steps the
  reply can also depend on that step's earlier calls for the character and on how long ago they were, and
  that carried text is outside the engine's state: a restored character starts with empty sessions. So when a
  real model is first put behind an internal step, a trial is independent of the last one only if no session
  outlives it, and a difference between two arms is the engine's only if the sessions were empty in both.
  None of this touches the stored results, where the internal steps ran on a stand-in.
- In consolidation a session that has served one character's task can serve another's next, with the first
  one's formation memories still before the model. Whether a reply ever shows it is not known. In a
  hidden-role game that would be one character's private past in the room while another's self-description is
  written; it is to be closed or measured before such a game is played by emergent characters.
- Filed: #1451 (the eleven steps clear before every call, or say why not), #1452 (no consolidation session
  shared between characters), #1453 (the inner-life step's changing instructions reach the model), and
  casehubio/platform#1201 (a Claude backend for the agent provider that calls the maker directly, with
  Vertex credentials). The kit's own rule does not wait on them: a trial starts with no live session behind
  any step.
- The small model the account answers to is Haiku 4.5, not the 5.5 the stored results carry, and the middle
  and large classes are likewise served in earlier versions (known for the account; shown by a call for the
  small class only, and the names for the other two are not established). Results on the new route are new
  results on named models. No stored result can be one side of a comparison with them, since route, account
  and model would change together: both sides of every comparison are run on one route and one model. The
  planned repeat of the first emergent runs therefore cannot be a repeat. Nothing about the newest models
  can be claimed from this account until it serves them. Which account the stored runs were made on is not
  recorded.

**Next, in order.** Each step rests on the one before.
1. The engine's own values are right with no model in the path: mechanical checks over the counted regions.
   The model steps are now recorded in the inventory (its sections 4.1 to 4.4); seven callers and the classes
   that reach a model by the second route are not.
2. The measure reports size. Open with the owner: report the size of the difference, and treat every reply going
   one way as its own result, not as the best pass.
3. Each model class is measured as an instrument, for each role: what its readings reach and what it holds on
   repeats. Only haiku data exists.
4. Scales whose easy steps pass.
5. Briefed steps that part the classes: where the small model stops, then sonnet, then opus, for each role.
   The strongest class is run only after that, on the steps opus fails (decision D14).
6. A second maker's model.
7. A round procedure: a fresh batch each round, rules and predictions published before the run.

Also open with the owner: whether new cells run with start-up memories switched off. The design text is not yet
rewritten on D13 and stays "for review, not agreed" (`TODO.md`, Open).

## 2026-12-26. The hidden-role game: people, situations, and what they cannot bring out (issue #1419; `GAME.md`)

No model calls. Predictions were committed before the run; three of eight failed and one held by no more than chance.

**Found.**
- 27 situations follow from the rules of the game. Between them they meet every switch, social event and CAPS
  situation node the engine has, and every feeling and readiness it can produce.
- Twelve people cover on average 70% of what plausible people can reach in each derived value, more than any of
  1,000 random casts. They reach 80% on only 26 of 86 values; 75 was predicted.
- Callousness, manipulativeness and deceitfulness, all high, move the derived numbers about a fifth as far as
  anxiousness alone. Grandiosity, submissiveness and unusual beliefs move none.
- The engine never asks for 9 of its 16 ways of coping. For 7 there is no route at all, among them denial, shifting
  blame and holding back information. It never produces gloating, resentment, hate, love or being happy for someone.

**Means.**
- The engine is weakest where a hidden role asks most: lying, hiding, and feelings about a rival. Better casting
  cannot mend that.
- What a make-up does to the numbers is not what a model shows. Nothing here says the people would be told apart.

**Next, in order.** The owner settles the list and the gaps (`TODO.md`); then six briefed rows, 240 calls, on a
go-ahead.
