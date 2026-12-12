# Handover: cognitive pipeline work (issue #1255)

Written at the end of a long session, for a new session that continues the work. Read this first, then the
documents it points to. Section 9 ("State at handover") is filled in last and says exactly what was and
was not verified.

## 1. What the work is for

The owner is building emergent characters for a hidden-role game in the format of "The Traitors" (a few
Traitors among many Faithful; accusations and banishment votes by day, murders by night). It needs
incremental runs, save state and what-ifs. The goal for the `cognition` pipeline is real emergent cognitive
behaviour: character that comes from memories, emotions and personality facets, with no briefing or
scripting.

One concern drives much of the work, in the owner's words: "A key LLM characteristic, we need to work
against, is it's ok to repeat, has endless patience." Characters must not have endless patience, and must
stay distinguishable by personality over time.

## 2. Rules the owner has set (these are standing instructions)

- **Evidence, literature and first principles.** "Every issue must be based on empirical evidence and
  literature, with first principles." Do not ask the owner to choose between designs by taste; settle it by
  confirmed literature plus a controlled experiment, then report. Never tune a number until a test passes.
- **No hallucinated citations.** A citation audit found fabricated and misattributed sources in this
  codebase. Cite only a source you confirm by search in the session, or one that
  `docs/research/2026-11-29-citation-audit.md` records as confirmed. Say whether you saw an abstract or the
  full text. Publisher sites, Crossref and PubMed are blocked in this environment; only web search works.
- **Label every rule and constant** in Javadoc and in the rationale documents as "published model",
  "published finding (direction only)" or "design choice". Most numbers are design choices; say so.
- **Two kinds of character, never mixed.** *Emergent*: no briefing; character from memories, emotions and
  facets. *Briefed*: a brief plus echo supplies the character, the cognitive models still drive goals,
  motivation and learning, and emergent emotion is left out for its cost. Module `cognition` is the emergent
  stream; `cognitive-runtime` is the briefed stream.
- **Prompt text in the emergent stream describes; it never instructs.** Guards: `PromptFramingTest`,
  `PromptCitationTest` (no citations in prompt text), `EmergentCharacterGuardTest`, and `EmergentLint`
  (run at FAIL in this repository's tests). Task prompts to sub-models may instruct the sub-model about its
  task but may not brief or script the character.
- **Each trait acts once per process.** Before adding a personality term, check the process × facet matrix
  in `docs/research/2026-11-28-temporal-dynamics-rationale.md` §9a. New personality terms are derived in
  `CognitiveDerivationEngine` in the form `1 + Σ coefficient × (facet − 0.5)`, clamped to [0.5, 1.5], with a
  neutral profile exactly 1.0 and bit-identical to before.
- **Nothing is "validated".** Scripted models are scripts; real-model runs so far are one small model,
  short arcs, few trials. Give exact n. Write predictions to a file before a real-model run.
- **Avatar and speech are out of scope.** Do not develop features in agency's speech or avatar modules.
  A compile fix there is acceptable if a build reports one.
- **Git discussion costs the owner tokens.** Keep it minimal; give commands for them to run.
- The owner codes mainly in Java. Use they/them for anyone whose pronouns are not stated.

## 3. Repositories, branches and how work reaches upstream

- Work happens on branch `claude/magical-sagan-5e2uum` of `mdproctor/neocortex` (the fork). Upstream is
  `casehubio/neocortex`. This environment cannot push to upstream; the owner syncs by hand:
  ```
  git fetch https://github.com/mdproctor/neocortex claude/magical-sagan-5e2uum
  git push https://github.com/casehubio/neocortex FETCH_HEAD:main
  ```
  Give them a commit hash instead of the branch name when the branch tip holds unverified checkpoints.
- `casehubio/agency` and `casehubio/examples` are attached with push, same branch name. `casehubio/eidos`,
  `parent`, `platform` are attached and unchanged.
- Commits end with `Refs #1255` (in other repositories `Refs casehubio/neocortex#1255`) and the session's
  attribution trailers. No model names in commits. No pull request unless asked.
- **Commit regularly.** The owner's instruction: "should commit regular, can always squash. to avoid losing
  work." Use `wip:` checkpoint commits while agents edit, then squash into a verified commit
  (`git reset --soft <last verified>`, commit, `git push --force-with-lease`). A stop hook also asks for
  uncommitted work to be pushed.
- Linear history. Never push to `main` from here.

## 4. Building and testing here

- Java 21 only (no Java 22, so agency's `speech-ws` / `avatar-yaml` and connectors `voice-sherpa` cannot be
  compiled here). Maven, offline by default.
- One module at a time; modules resolve each other from `~/.m2`, so install an upstream module before
  testing its dependents:
  ```
  cd /home/user/neocortex
  mvn -o -q --batch-mode install -pl <module> -Dsurefire.rerunFailingTestsCount=0
  mvn -o -q --batch-mode test    -pl <module> -Dsurefire.rerunFailingTestsCount=0
  ```
  Never `-am` / `-amd` while another agent is building. Never two Maven runs on one module.
- Going online: Maven does not use the session proxy by itself. `~/.m2/settings.xml` holds a proxy entry;
  its port must match `$HTTPS_PROXY` (it changes between sessions — fix it with
  `P=$(echo "$HTTPS_PROXY" | sed -E 's/.*:([0-9]+).*/\1/'); sed -i -E "s#<port>[0-9]+</port>#<port>$P</port>#" ~/.m2/settings.xml`).
  Then `mvn --batch-mode -q -nsu ... -Denforcer.skip=true`. A fresh container will have an empty `~/.m2`:
  the other casehub repositories (platform, engine, qhorus, work, ledger, connectors, eidos, agency) were
  built from source with tests skipped and installed; expect to repeat that.
- The parent POM kills a test JVM after 300 seconds. Real-model tests are split into short methods and rely
  on a disk cache.
- Verification pattern used all session: an agent implements and reports; the main session then installs
  the changed modules and re-runs them plus dependents and agency's `agency` module itself before squashing.
  Typical dependents to re-run after a `cognition` change: `cognition-longitudinal`, `cognitive-runtime`,
  `caps-llm-classifier`, `memory-seeding`, and `/home/user/agency` module `agency`.
- Subagents: disjoint modules per agent, no git writes by agents, "tests only, no install" for any agent
  running beside one that installs.

## 5. A real model is callable

`claude -p "<prompt>" --model haiku` works from the container (uses the owner's usage; about $0.0005 per
appraisal call). The harness is in
`cognition-longitudinal/src/test/java/.../longitudinal/realmodel/` (`RealModel`, `Hybrid`, `PromptFilter`,
`RealModelSupport`); tests are skipped without `-Drealmodel=true`. Recorded replies, predictions and
results of every run are kept under `cognition-longitudinal/realmodel-runs/<date>/`, so earlier runs can
be re-read without new calls. Keep budgets explicit (runs so far: 140–590 calls each).

## 6. Where things are documented

Read in this order:

| Document | What it holds |
|---|---|
| `docs/research/2026-11-28-cognitive-model-rationale.md` | Every rule of the pipeline with its basis and label. §1 character kinds and prompt framing; §2 appraisal (2.8 reaction size, 2.9–2.12 real-model fixes); §3 mood; §4 personality network; §5 regulation; §9 memory and storage; §10.4–10.5 trust, acquaintance, familiarity |
| `docs/research/2026-11-28-temporal-dynamics-rationale.md` | Interaction dynamics: habituation, sensitisation, irritation, patience. §9a is the process × facet matrix |
| `docs/research/2026-11-28-longitudinal-audit.md` | The long-run audit and one "Since this audit" section per fix, with before/after numbers and the list of disabled findings |
| `docs/research/2026-11-29-real-model-first-run.md` | First run against a real model, the fixes that followed, prediction against outcome |
| `docs/research/2026-11-29-where-personality-and-relationship-act.md` | Evidence on where personality and relationship history should act, with the wording follow-up |
| `docs/research/2026-11-29-citation-audit.md` | What was checked, removed, corrected; what is still unchecked (about 545 author–year strings) |
| `docs/research/2026-11-29-design-personality-dynamics.md` | Unimplemented design: personality in recovery speed, action tendencies, anticipation |
| `docs/research/2026-11-28-hidden-role-inference-rationale.md`, `2026-12-01-social-inference-evidence.md` | Hidden-role inference: inventory of likelihoods with labels, evidence, fitting plan, unrepresented game events |
| `docs/guides/simulation-harness-foundations.md` | Orientation for whoever designs the multi-agent test harness |
| `docs/guides/consumer-guide.md` | Host-facing: time, saving/restoring/forking a world, two kinds of character and the lint |
| `/home/user/examples/wacky-manor/docs/EMERGENT-PROFILE-PLAN.md` | Plan for a genuinely emergent wacky-manor profile; seven decisions for the owner |

## 7. What the session built (all in upstream or on the branch)

- **One clock, save points, exact replay.** `CognitionCore.snapshot/restore` per agent; `CognitiveWorld`
  captures every agent plus the in-memory stores into a `WorldSnapshot`; with a `SimulatedClock` and
  `IdSource.sequence` two runs are byte-identical, stop/resume equals an uninterrupted run, forks are
  independent. Durable backends (SQLite, JPA, Qdrant) are not captured and do not take the simulated clock.
- **Storage bounded by kind.** State records supersede per identity; graduated knowledge strengthens one
  node per proposition; evidence is retired past its readers' windows; memories can be superseded and
  reinstated (`CaseMemoryStore` supersession; not Mem0 or Graphiti).
- **Trust, acquaintance, familiarity** as three values; relationship stage reads min(familiarity, trust).
- **Reaction size by personality** (`ReactivityGain`), ramps across emotion-mapper thresholds, fear only
  for what is still to come, the mood bridge pooling split emotions, reproducible sub-model prompts.
- **Interaction dynamics** (flag `interactionDynamics`): standing irritation is felt as anger; each state
  acts once so personality reaches what is felt under sustained provocation.
- **Emergent / briefed separation** with `CharacterSource` and `EmergentLint`.
- **Hidden-role inference** (`social-inference`): exact joint, likelihoods bounded by lie-detection
  accuracy, resolved role claims as hard evidence, a hook for fitted likelihoods.
- **Audits:** a long-run audit module (`cognition-longitudinal`, scenarios S01–S14, S05b, S07b, S10b),
  a citation audit, and the first real-model runs.

## 8. Open threads, most consequential first

1. **Where to prove emergence: Traitors, not wacky-manor (agreed with the owner at handover).** Wacky-manor is briefed at the host level on 10 of its 18 text paths, its plot,
   ids and narrator carry Wacky Races / Penelope Pitstop priors even in the renamed profile, only 5 of 17
   characters exist under neutral names, and its drive-expression rubric rewards being told what to feel.
   An emergent profile there means replacing the host's prompt path, descriptors, templates and plot —
   close to a new host. It is left compiling and explicitly BRIEFED, as the briefed demo. The emergence
   work should go to a clean Traitors host built on what exists: `CognitivePipelineBuilder` with
   `CharacterSource.EMERGENT` and the lint at FAIL, `social-inference` (hidden roles, shields, votes,
   murders), `interactionDynamics`, `anticipation` (dated banishments), `CognitiveWorld` save points for
   incremental runs and what-ifs, and the multi-agent harness (thread 6). The smallest emergence experiment
   from the wacky-manor plan (blind matching of excerpts to facet profiles; chance 20%, 35% rejects it)
   transfers unchanged. Reuse from wacky-manor only its wiring patterns (`ManorCognitivePipelineBuilder`,
   `ManorBiographyImporter`). **The owner intends to "finish" wacky-manor as a fun demo (narrator and all), not as the
   vehicle for empirical testing.** Finishing it means making the briefed demo healthy, nothing more:
   (a) fix its ten failing fast tests (five prompt-section expectations and one derivation test not yet
   investigated; two from appraisal/regulation not being switchable off; two from the ambiguous producer —
   the last four are neocortex-side); (b) wire the full PID-5 profile from
   `biographies/<id>/personality-profile.yaml` into `withFacets`, so the personality work reaches its
   characters; (c) run the demo once end to end (`-Dquarkus.profile` and port per `/home/user/examples/CLAUDE.md`);
   (d) merge the examples branch. Do NOT build the emergent profile there, and do not use its eval scores
   as evidence about emergence. Keep it BRIEFED and say so in its README/docs.
2. **Hostile and neutral characters still converge under a real appraiser** by about the 4th identical
   insult. Two upstream causes are identified and not resolved: the hostile-labile profile habituates
   faster (rate derived from boldness and Impulsivity, applied to provocation as well as to neutral
   repetition), and the neutral agent's appraisal worsens across the arc while the hostile agent's does
   not (drive lines in the appraisal prompt change most; the affiliation drive jumps after the first
   insult). See the "Open" section in the temporal-dynamics rationale.
3. **The relationship-aware default is on by a thin margin** (repair gain per exchange 0.0278 against
   formation 0.029, n = 15, about one standard error). Neither flag setting matches the intended single
   discount (≈ 0.0226; on 0.0278, off 0.0144). Re-sample at n ≥ 30 per setting; consider whether wariness
   should supply only the remainder. `LlmAppraisalStrategy(pipeline, false)` restores the mechanical path.
4. **Personality in recovery speed, action tendencies and anticipation** — designed, not built. Whether
   duration or intensity is what differs between people is contested (Verduyn & Brans 2012 against the
   reactivity sources); this needs full-text reading, which this environment cannot do.
5. **Traitors events not represented in social inference:** shields and no-murder nights (status in
   section 9), recruitment (needs role histories), an unknown number of traitors. Likelihoods other than
   the four bounded ones are unfitted; the fitting plan needs about 250 logged acts per cell.
6. **The multi-agent "proving ground"** (another session's design task, held until this base landed):
   agents exchanging turns with each other, a trajectory assertion API, composed macro tests, the Traitors
   format. Its checkpoint item is now "use `WorldSnapshot`".
7. **Citations:** about 545 author–year strings unchecked, mostly in older research documents and specs;
   a blog post and a few specs repeat items corrected elsewhere.
8. **Smaller items.**
   - Coping treats a sub-model reply that lists no remaining emotions as "emotion gone".
   - No action tendency for a past loss (needs a new `ActionReadiness` value, an API change).
   - The role word still appears in two sub-model prompts (regulation's shame-context line;
     `DriveDescriptionGenerationPhase`).
   - Resting mood is shaped by disposition axes only, not facets.
   - The appraisal system prompt still mentions "how well they know them and how close they feel", which
     the relationship block no longer shows.
   - Scripted vectors carry no `still-to-come` check; THREAT has no recorded real reply and is not re-based.
   - Existing scenarios S01–S14 run on random ids; only `WorldScenario` and `S09Replay` are deterministic.
   - `MemoryHygieneOrchestratorImpl`'s older record-eviction path has no reader-window rule and is unwired.
   - Records written before storage-by-kind have no identity; Qdrant gives such records colliding ids.
   - A `: eidos` suffix prints after each facet in the appraisal prompt.
   - 23 of 108 replayed real-model rows in `SustainedProvocationTraceTest` did not match its recomputation.
   - Agency `speech-ws` (`SpeechSession.perceiveUserMessage`) has never been compiled; it reads correctly.

## 9. State at handover

**Neocortex branch `claude/magical-sagan-5e2uum` — everything on it is verified** by an independent re-run
in the main session after the last change (install `social-inference` and `cognition`, then test dependents):

| Module | Tests | Failed | Skipped |
|---|---|---|---|
| social-inference | 63 | 0 | 0 |
| cognition | 1720 | 0 | 0 |
| cognition-longitudinal | 133 | 0 | 40 (real-model tests without `-Drealmodel=true`, trace and probe diagnostics) |
| cognitive-runtime | 140 | 0 | 0 |
| caps-llm-classifier | 80 | 0 | 0 |
| memory-seeding | 91 | 0 | 0 |
| agency (`agency` module) | 1407 | 0 | 0 |

No `@Disabled("FINDING …")` test remains anywhere in neocortex. Not run in this last pass, but run green
earlier in the session and not touched since: `memory-*` backends, `mindmap-*`, `caps-engine`,
`caps-testing`, `cognitive-index`, `cognition-api`, `knowledge-pipeline`, `cognitive-observability`.
Never run here: `memory-jpa` tests (need PostgreSQL), `memory-qdrant` tests (need Docker); both compile.

**Done in the final pass** (each fix test-first unless noted):
- Shields and nights with no murder in `social-inference`, as exact structural evidence
  (`EventType.SHIELDED` / `NO_MURDER`, `GameSetup.traitorsMayAbstain` default true because the real
  format's rule on abstention could not be confirmed, `NightParameters` with two unfitted numbers).
  Old saved worlds still restore. `cognition` needed no change; `SocialBeliefsPromptSection` does not yet
  mention shields.
- Finding 24: a newly appraised event ends the earlier regulation and clears its goal; goal text is plain
  description.
- Finding 25: the test was wrong for a mild stimulus and is restated as two properties that hold.
- Coping no longer reads an empty re-appraisal as "emotion gone".
- Appraisal prompt: no stray `: eidos`; the system prompt describes the relationship block as shown.
  **These two change the prompt text, so no real-model reply recorded before this point will replay;
  a rerun makes new calls.**

**Noticed in the final pass and NOT fixed:**
- ~~The regulation parser reads a missing `regulatedIntensity` as 0.0~~ **Fixed (pipeline-wiring pass):** a
  missing peak is the appraisal's strongest emotion, regulated intensity and effectiveness are recovered
  from each other by the prompt's own definition, and a reply with neither is no regulation
  (`RegulationResponseParsingTest`). `ProactiveRegulationParticipant` likewise skips an episode with no
  recorded effectiveness instead of reading it as total failure.
- The environmental-directive goal text is supplied by the sub-model and may be instruction-shaped.
- ~~An ambiguous CDI producer between `CognitionDefaultBeans` and `CognitionOrchestratorDefaults`~~ **Fixed:**
  the no-op `MentalModelLookup` producer is gone (`MentalModelMemory` is the lookup) and
  `DriveDescriptionGenerationPhase` resolves its optional beans with `isResolvable()`.
- `CognitionConfig.all()` enables appraisal and regulation, so a host that only ever switches them on
  cannot switch them off (wacky-manor's `manor.appraisal.enabled=false` has no effect). **Neocortex side
  fixed:** `CognitionConfig.withOverrides(lookup)` and `CognitionCoreFactory.withConfiguredOverrides(config)`
  (`casehub.cognition.subsystem.<name>.enabled`). Wacky-manor still has to apply its own flag (host side).
- Scenario numbers that moved in the long-run module after the finding-24 fix were not diffed.

**Pipeline-wiring pass (after handover).** Scripted flow harness `cognition/.../flow/PipelineFlowTest`
(both factory and builder paths, ~2 s). Wired or fixed: social inference in the factory; a default
`VolatileCapsEngine` with lazy per-agent CAPS initialisation (CAPS settlement and regulation learning were
dead without a host engine); cognitive-goal orchestrator and goal-emotion mood bridge defaults; factory
`IdSource` and curiosity using the drive's own bias (replay was not byte-identical on the factory path);
habit and proactive regulation honour their properties (both opt-in); hygiene reads the shared
`RetentionConfigSupplier` and `HygieneAdaptationPhase` can now be constructed; regulation social switch
renamed to `casehub.cognition.regulation.social.enabled`. Left for the owner: `DriveAdaptationPhase`
(needs host reinforcement data and host-seeded drive nodes), `MoodCongruentGoalAppraisal` and
`HeuristicActionAppraisal` (would make a trait act twice), the CBR record-eviction path and
`MemoryHygieneScheduler`. Long-run numbers after this pass: see the pass report.

**Examples branch `claude/magical-sagan-5e2uum` (wacky-manor).**
- The app compiles against current neocortex. Bugs B1–B3 of the plan are fixed, each with a test seen
  failing first: descriptors are found for renamed profiles (`ProfileCharacterIds`), biographies load from
  the classpath under the right id (`ManorBiographyImporter`), and personality facets are passed to
  derivation (`ManorCognitiveSetup.toDescriptorView(...).withFacets`, converting 0–100 to 0–1).
  Existing profiles are set to `CharacterSource.BRIEFED` explicitly.
- Verified in the main session: the two new test classes only (`ProfileCharacterWiringTest` 10,
  `ManorBiographyImporterTest` 5, all passing). The agent's `-Pfast` run: 727 tests, 10 failing — the same
  10 that failed before the fixes (712 run). Those 10 are NOT fixed: five prompt-section expectations and
  one derivation test not investigated; two from the appraisal/regulation flag problem above; two from the
  ambiguous producer above.
- **The effect of B3 is limited by the data:** the app's social configs hold only a few facets (no
  Anxiousness, Emotional Lability, Depressivity, Anhedonia). The full PID-5 scores sit in
  `biographies/<id>/personality-profile.yaml` and reach only MindMap node properties, not derivation.
  Wiring those into `withFacets` is the next step before any personality evaluation of the app.
- **Building wacky-manor in a fresh container:** `.mvn/slot-settings.xml` is machine-local and absent
  here. Two artifacts are not in `~/.m2` and must be built from source and installed first:
  `casehub-neocortex-corpus` (`mvn install -pl corpus-api,corpus -DskipTests` in neocortex) and
  `casehub-eidos-eval` (test scope, from `/home/user/eidos`). The pom's `github` repository returns 401
  here; mirror it to Maven Central in a settings file, with the session proxy. Quarkus deployment artifacts
  need `quarkus:go-offline` once (the proxy returns 404 intermittently; retry). Then
  `mvn --batch-mode -nsu -f wacky-manor/pom.xml test -Pfast -Denforcer.skip=true`.

**Agency branch** — merged to agency `main` by the owner earlier (`6bbfd6f`); nothing pending.

**What the owner still has to run** (this environment cannot push upstream):
```
git fetch https://github.com/mdproctor/neocortex claude/magical-sagan-5e2uum
git push https://github.com/casehubio/neocortex FETCH_HEAD:main
```
The examples branch is pushed to `casehubio/examples` as `claude/magical-sagan-5e2uum` and is not merged
to its `main`; merging it is the owner's call (ten of the app's fast tests fail, as they did before).

**Suggested first steps for the next session**
1. Rebuild the local Maven repository (section 4), then run the neocortex suites above to confirm the
   starting point.
2. Fix the two neocortex-side defects wacky-manor exposed (ambiguous producer; appraisal/regulation
   cannot be switched off) — they affect any host. Then finish wacky-manor as the briefed demo (section 8,
   thread 1, items a–d); it is a bounded job.
3. Emergence is to be proved in a Traitors host: start the multi-agent harness design (thread 6).
4. The three evidence experiments already specified: drive lines frozen and mood line frozen
   (temporal-dynamics rationale §9b, about 70 calls each), and the relationship-aware switch at n ≥ 30
   (cognitive-model rationale §10.4).
5. Then the remaining threads in section 8.
