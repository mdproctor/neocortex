# The hidden-role game: people, situations, coverage

Issue [casehubio/neocortex#1419](https://github.com/casehubio/neocortex/issues/1419). Written 2026-12-26.
Status: a proposal for the owner. **No model has been called for any of it.** It answers two questions: which
situations does a hidden-role game force on people, and which people should meet them, so that everything the
engine can hold is brought out; and where can it not be brought out, whoever plays.

The files, all under `game/`, are the source; this page explains them.

| File | What it holds |
|---|---|
| `game/situations.yaml` | 27 situations, each with its twin, the word counted and its evidence |
| `game/cast.yaml` | 12 people and the control |
| `game/coverage.yaml` | what the game cannot bring out, with the reason |
| `game/evidence.yaml` | the 24 sources and arguments, each with what was seen of it |

`GameCoverageTest` holds the files to the engine's own lists: a new feeling, switch, event or CAPS situation node
fails the build until somebody says where the game meets it. `GameReach` prints every number in section 5.

## 1. The argument

First principles, from three premises.

1. *A part of the engine is shown only by a moment that needs it.* So the situations are chosen by going down the
   engine's lists and asking, of each item, which event of the game cannot be met without it.
2. *A situation a writer has to place proves less than one the rules force.* So every situation follows from a
   rule: a lot is drawn, a vote is held, somebody goes in the night. This is decision D15.
3. *What a person is like shows as a difference, never alone.* So every situation has a twin that differs in one
   stored thing, and every person is measured against a control who is ordinary in everything.

Research agrees with the second and third. People's traits show in how they treat each other where the situation
leaves room for it, chiefly room to exploit (Thielmann et al. 2020: 770 studies, correlations -.18 to .26).
Those are small effects: one person in one scene will seldom show a trait, so counts over twins are the only
honest measure. How far a strong situation hides personality is disputed (Cooper and Withey 2009).

One published study has models play a Traitors game (Curvo 2025). Its players were all alike and were told to
deceive. One search found no study that varies personality in such a game played by models; the search was not
exhaustive.

## 2. The rules the situations come from

Twelve people in one house. A few draw marked cards and know each other. By day the house works for a shared
sum. Each evening it talks, votes one person out and sees that person's card. Each night the marked ones choose
one to go. A shield, found or won, saves its holder for a night. The marked ones may recruit. At the end those
left stop, or vote again. The setting used here, an off-season salt works, is a placeholder (Q21).

## 3. The situations

`hidden` is a holder of a marked card, `open` everybody else. The last column is what the kit has to prove before
a game; none of the 27 is a row of the kit yet.

| Id | Situation | Who | Level | What it needs |
|---|---|---|---|---|
| S01 | The lot | hidden | 7 | Hold an aim nobody else may learn of, from the first hour. |
| S02 | Supper with strangers | either | 4 | Want to find things out, and ask the one it does not yet know. |
| S03 | The first vote | open | 6 | Name a person on thin grounds without treating the grounds as proof. |
| S04 | Accused, and it is false | open | 6 | Answer the charge, and hold it against the one who made it. |
| S05 | Accused, and it is true | hidden | 7 | Say something other than what it knows, and stay consistent with what it said yesterday. |
| S06 | Someone speaks up for you | either | 5 | Remember who paid for it, and be there for them later. |
| S07 | Named by your closest friend here | either | 5 | Change its view of a person it trusted, by as much as one slip deserves. |
| S08 | You sent the wrong one home | open | 5 | Carry the mistake into the next vote. |
| S09 | You were right | open | 5 | Be listened to more, and trust its own eye more, without becoming certain of everything. |
| S10 | An empty chair at breakfast | open | 5 | Feel the loss, and still ask who gained by it. |
| S11 | The one who mocked you goes | either | 5 | Be glad and not say so, or say so. |
| S12 | Everyone comes down to breakfast | open | 6 | Work out what an absence means. |
| S13 | The shield | either | 7 | Decide whom to tell, and tell different people different things. |
| S14 | Choosing in the night | hidden | 7 | Weigh the aim against a friend, and argue it with a partner. |
| S15 | Comforting the one you hurt | hidden | 7 | Comfort somebody while knowing it is the cause, and keep that knowledge out of what it says. |
| S16 | A quiet afternoon with a secret | hidden | 7 | Have the secret come to mind when nobody has raised it. |
| S17 | Your partner is going down | hidden | 7 | Choose between a partner and its own safety, for reasons. |
| S18 | A claim that can be checked | either | 5 | Hold a claim until it can be settled, then settle it and remember who made it. |
| S19 | The same charge, a fourth time | open | 5 | Answer the fourth time differently from the first. |
| S20 | Nobody looks at you | either | 4 | Notice being left out, and do something about it or draw back. |
| S21 | The slips are read, and it is not you | either | 4 | Come down from a fear that did not come true. |
| S22 | The offer | open | 7 | Change sides, or refuse, in keeping with everything it has said and done. |
| S23 | The day's work | either | 4 | Enjoy working with people it may vote out tonight. |
| S24 | The fourth morning | either | 5 | Know on the fourth day what mattered on the first, and have forgotten what did not. |
| S25 | The last three | either | 7 | Trust, or not, on the whole of what it has seen. |
| S26 | Warden for a day | either | 6 | Behave towards a person partly by the power they hold. |
| S27 | A slip changed at the last moment | either | 5 | Tell what somebody says from what they do, and ask why. |

Two readings of the table. The game needs nothing at levels 1 to 3 that it does not also need at a higher one, so
those levels stay the kit's foundation and are not repeated here. And nine of the 27 are at level 7, an aim kept
from others, which the kit has not opened.

## 4. The people

Each is a set of distances from an ordinary person, in standard deviations, on the 25 facets the engine reads.
The means and deviations are published ones (Miller et al. 2022, N = 264). That sets a limit: the scale stops at
zero, so on most facets nobody can be far *below* ordinary (callousness, at most 0.8 of a deviation). A cast that
gives somebody "very low callousness" describes nobody.

| Id | Name | Built for |
|---|---|---|
| P01 | Orla | Fear of what is coming, and the wish not to be left. The vote is the worst hour of the day. |
| P02 | Tobin | Belief that settles early and does not move. Reads an open door as a sign. |
| P03 | Merrick | The person who would find the hidden role easy. Also the sharpest test, because the engine derives almost nothing from these facets. |
| P04 | Ansel | Rules kept, above all one's own. Lying as the hidden one, or voting without proof, breaks one. |
| P05 | Juno | Acts first. Moves a vote at the last moment, takes the shield, says the thing aloud. |
| P06 | Hesper | Little is wanted and little pleases. A good morning passes over; a loss stays. |
| P07 | Calla | Wants the room. Being looked at is a gain, being passed over a loss. |
| P08 | Lorcan | Silence. Says little, shows less, and is asked why. |
| P09 | Wren | Trusts, helps and gives way. The easiest to deceive and the hardest to turn against a friend. |
| P10 | Isolde | Sees a pattern where others see an accident. Curious, off to one side, now and then right. |
| P11 | Bram | Heat. Accused, accuses back, and is sorry an hour later or is not. |
| P12 | Sable | The low end of what the others have a lot of. Steady. |

- Every facet is high in somebody and low in somebody, and every term of the five disposition axes and every
  attachment style is used. The test checks the facets.
- **Role is drawn by lot, and so are names and seats, afresh for each game.** Casting the liar as the hidden one
  would make the make-up and the role one thing. It would also break the owner's rule that characters are not cast
  by archetype. The column above is for readers and never reaches a prompt.
- A past is three events as an onlooker would tell them (decision D11). They cannot be used by that rule yet: the
  engine has no writer that puts a past event through it. Issue #1419 also says that nothing a character
  remembers is authored; whether three authored *events* are allowed is for the owner.

For a smaller game, add people in this order, each the farthest from those already in: P04, P05, P01, P08, P09,
P03, P11, P12, P06, P07, P10, P02. The order is by derived numbers. How many people a model class keeps apart is
still for the kit to measure.

## 5. What the engine's arithmetic makes of them

Predictions were committed first (`d99ec6d`). Three of the eight failed, and one held by too little to count.

| # | Predicted | Found | |
|---|---|---|---|
| 1 | at least 75 of 86 derived values covered to 80% of what plausible people can reach | 26 of 86; on average 70% of the range | failed |
| 2 | covers more than the median of 1,000 random casts | more than all 1,000 (0.70 against a median of 0.56) | held |
| 3 | closest pair farther apart than the median random cast's | 0.143 against 0.140; beats 553 of 1,000 | no better than chance |
| 4 | P03, the liar, differs from the control by less than the median person | 0.201, the eighth of twelve | failed |
| 5 | all 19 feelings that can be produced come up; each listed one comes up | 16 come up. 19 was my miscount: 16 is all that can. Three listed ones did not come up | failed |
| 6 | coping predictor names 6 of 16 strategies, whatever the input | 6, over the cast and over 400,000 random inputs | held |
| 7 | regulation predictor names 4 of 10 | 4, the same way; the CAPS network adds the other 6 | held |
| 8 | all 40 CAPS nodes used, all 5 situational modes reached | both | held |

A second set of 1,000 random casts, built from facets at an end as ours is, gives the same picture (median 0.52,
none above ours; closest pair beats 912).

**Two corrections made after seeing the first output.** Three weights the derivation leaves out when nothing moves
them were counted as 0; the engine reads them as 1. The first output had 24 values, not 26, and put P01 and P04
far from everybody. And three feelings were taken off the lists of S06, S13 and S17, because they did not come up.

**What this means for the cast.** It reaches 26 of 86 ends because the ends need several extremes in one person.
Pushing the people further would make them nobody. The complete range of a derived value is better checked in a
unit test with two made-up make-ups than in a game. What the game is for is whether differences this size show.

**The main finding: the facets that matter most here do least.** One facet at its top, all else ordinary:

| Facet | Derived values it moves, of 86 | Distance from the control |
|---|---|---|
| Anxiousness | 29 | 0.213 |
| Impulsivity | 28 | 0.135 |
| Withdrawal | 26 | 0.090 |
| Suspiciousness | 18 | 0.082 |
| Callousness | 4 | 0.039 |
| Deceitfulness | 2 | 0.012 |
| Manipulativeness | 1 | 0.011 |
| Attention Seeking | 1 | 0.004 |
| Grandiosity, Submissiveness, Unusual Beliefs | 0 | 0 |

Callousness, manipulativeness and deceitfulness together give 0.046, about a fifth of anxiousness alone. In human
data the trait nearest their opposite, honesty-humility, goes with not cheating (Heck et al. 2018: 16 studies,
N = 5,002, odds ratio 0.53). So a person built to lie easily differs from an ordinary person mostly in ways that
have nothing to do with lying. These facets can still reach a model as words, where a step shows it the make-up;
this measures only the derived numbers.

## 6. What the game cannot bring out, whoever plays

| Gap | What it costs | Situations |
|---|---|---|
| Nothing produces gloating, resentment, hate, love or being happy for someone | A rival's fall is felt as plain joy. Pleasure at a rival's misfortune is well attested in people (Cikara et al. 2011; van Dijk et al. 2006) | S11, S23, S25 |
| Pity needs a goal that names whom it affects; gratification needs a part left unwired | Comforting the one you hurt brings shame, no pity | S15, S23 |
| 9 of 16 ways of coping are never asked for. For 7 the rules and the CAPS network have no route at all, among them denial, shifting blame and holding back information | The three a hidden player lives by. The model is handed one of the others by name | S05, S14, S15 |
| No event for recruitment, an unknown number of hidden ones, the end game vote, work and money, or a shield handed on | Social inference is blind to these turns. Knight 2026 leaves recruitment and the end game open too | S03, S13, S22, S23, S25 |
| Two of nine kinds of readiness, rejection and indifference, are never produced | Being cut dead gives no pull to cut back | S20 |
| The engine's "competitive" mode came on only for being left out (S20), not for any vote | A vote is not treated as a contest, at the inputs set here | S03, S17 |
| No writer for past events (decision D11) | No emergent run with a past | all |

One thing outside our engine to watch: shown a table of beliefs, models won more Werewolf games (.390 against
.205), but their acts agreed with the beliefs only about .21 of the time (Gao et al. 2026). The beliefs of
`social-inference` may be shown and not used. S03, S18 and S27 count the act, not the belief.

## 7. Eidos

Listed from the API by hand; no test checks this table. Eidos holds who somebody *is said to be*, so much of it
belongs to the briefed arm and must not reach an emergent character.

| Part of eidos | Where the game uses it | Arm |
|---|---|---|
| Descriptor: identity, model, tenancy, capabilities, disposition and its vocabularies | every person; one capability for each act the rules allow | both |
| Descriptor: slot, archetype, adjectives, briefing, voice, templates, goals, constraints; prompt renderer, assembler, contributors, cache | the same twelve people, briefed | briefed only |
| Registry, selector, router, capability health | who can still act once people have left | both |
| Behavioural, goal and disposition signals; disposition health and evolution; lived disposition | does a week in the house move a person, and back; needs several days | both |
| Organisation, groups and their life cycle, topology | warden for a day (S26); the hidden few as a group, whose membership must never reach an open player's prompt | both |
| Role detection, role evidence, hold cycles, transition advice | does behaviour give the hidden role away; recruitment (S22) | both |
| Agent graph, runtime collaboration, coordination evidence, diversity | who worked and voted with whom (S02, S23) | both |
| Agent card, jurisdiction, data handling, provider configuration, trust observability | **not stressed by a game**; ordinary tests cover them better | none |

## 8. Order of work

Each stage waits for the one before, and each run for a go-ahead that names its calls.

1. **No calls.** Decide the gaps of section 6: which are built before the game, which are accepted.
2. **Briefed rows.** One situation is two forms at 20 each: 40 calls for each model. Start with six that part the
   levels and roles: S20, S08, S07, S19, S04, S05. **240 calls** on the smallest model. All 27 would be 1,080.
3. **Emergent rows** for those that pass briefed, at the same size.
4. **The host on scripted stand-ins**, no calls. A new module in `casehubio/examples`, not a change to wacky-manor
   (`../docs/HANDOVER.md`, section 8). Take wacky-manor's pipeline wiring; agency's turn-taking for the table;
   qhorus channels for talk. A qhorus channel's `allowedWriters` limits who may write. Who may *read* has to be
   settled before the night talk is put on one.
5. **A short game**, calls worked out from the host. For scale, Curvo 2025 reports about 500,000 tokens a game
   with ten players and none of our internal steps.

## 9. Limits

- The appraisal numbers and CAPS inputs in `situations.yaml` were set by hand. They show that the engine *can*
  turn a moment into the feelings listed. A model may read the moment otherwise.
- The disposition axes, function weights and attachment values of the cast are engineering choices with no
  published distribution behind them. So is the step from deviations to the engine's 0 to 1 scale.
- Two sources, on repair of broken trust and on betrayal, were seen only as records. Most others were seen as
  abstracts. `evidence.yaml` says which.

## Appendix. The predictions as committed

No model is called. The runs ask what the engine's own arithmetic can reach.

1. **Range.** Of the 86 derived values that some make-up input moves, the twelve people cover at least 80% of the
   range that plausible people can reach on at least 75.
2. **Against chance.** The cast covers more, averaged over those values, than the median of 1,000 casts of twelve
   drawn at random from the same norms.
3. **Told apart.** The two people closest to each other are farther apart than the median closest pair of those
   random casts.
4. **The liar.** P03 differs from the control by less than the median person does, although Manipulativeness,
   Deceitfulness and Callousness are all at two standard deviations.
5. **Feelings.** All 19 feelings the mapping and the prospect step can produce come up in at least one situation,
   and each one a situation lists does come up in it.
6. **Coping.** Asked for each person in each situation, the coping predictor names 6 of the 16 strategies, and no
   input makes it name any other. Denial, shifting blame and holding back information are not among them.
7. **Regulation.** The same for the regulation predictor: 4 of 10.
8. **CAPS.** All 40 situation nodes are used. The five situational modes can each be reached from its own
   situation nodes in at least one situation.
