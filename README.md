# Chalk Ticket

Check the instruction before the cut.

> Status: the shared checking code, the database rules and the cloud settings are built and tested. The web, Android
> and iPhone screens are being built. Lines marked **To be filled** are written once the build proves them.

## Judging criteria at a glance

**Technological Implementation:** “How well is the project built, and how effectively does it use Firebase AI Logic hybrid inference as part of the solution?”

Built now: one shared set of rules and checks that every platform runs on the same test files. Code checks every
line a model returns: a number, a unit or a side that is not in the tailor's own words is left blank and asked for
(`shared/logic/check.ts`). App Check is enforced for Firebase AI Logic on this project: a call with no token gets
HTTP 401, and one real call per cloud model with a token was made on 17 Nov 2026 (`docs/receipts/free-tier.md`).
Remote Config picks the cloud models by their free daily limit and turns the cloud on only in the countries where
the free tier may be used (`firebase/remoteconfig.template.json`). Cloud Firestore rules keep each shop's records to
its owner (`firebase/firestore.rules`). 317 logic tests and 31 rules tests pass.
**To be filled:** the hybrid inference call sites on web, Android and iPhone, the device runs, and the measured
results on the labelled notes.

**Design:** “Does the project deliver a complete, coherent product experience, not just a technical proof of concept?”

Built now: the logic behind every screen of the shop flow: reading a note, pins with one tap answers, the state of a
ticket across fittings, prices, the approval checks, the job ticket's words and its short code.
**To be filled:** the screens on each platform, the gallery pictures and the film times.

**Potential Impact:** “Does the project make a credible, specific case for solving a real problem for a real audience, and does the solution address it based on what's demonstrated?”

Chalk Ticket is for alteration tailors who work from short fitting notes. Built now: every shortening order needs a
fresh choice to cut or to turn up and keep the cloth before it can be approved (`shared/logic/approve.ts`), and a
change from centimetres to inches on a part measured before stops the fitting until the tailor answers
(`shared/logic/pins.ts`, rule R5).
**To be filled:** the film time of the unit catch, and whether a working tailor has tried it.

**Quality of the Idea:** “Is this a creative, non-obvious use of Firebase AI Logic, and does the team show genuine understanding of the problem space?”

The model never decides a measurement. It only finds the tailor's own words and sorts them. Built now: each line keeps
the place in the note it came from; code tells a new total from an additional change and asks when the note does not
say (rule R9); the wearer's left and right are kept apart, and a left and right that differ are asked about once
(rule R10). Code owns the units, the sides, the order of fittings and the sums. The tailor owns the cut.

## What it does

A tailor pins a garment and types a short note, such as "shorten both hems 2 cm, take in waist 1 in". Chalk Ticket
turns it into checked lines, each shown beside the words it came from. Anything unclear becomes a pin with one tap
answers. Approving the work fixes a version with its prices and a short code, and the printed job ticket says each
step in plain words.

## Which side does what

| Work | Where it runs | Cloud model when the cloud is used (Remote Config) |
| --- | --- | --- |
| Read the fitting note | On the device first; the cloud only when the device has no model and the tailor allows it | `gemini-3.5-flash-lite` |
| Second reader | Cloud, a different model from the first reader | `gemini-4-hydrogen` |
| Price list import | Cloud (a long list is too large for the device model) | `gemini-3.5-flash-lite` |
| Customer explanation in Spanish or French | On the device when it has the language, else the cloud | `gemini-3.5-flash-lite` |
| Units, sides, sums, prices, approval | Code only, on every platform | none |

When a cloud model reaches its free daily limit, the next one in `model_step_down` is tried. The cloud is off by
default and turns on only after a fresh Remote Config fetch says so for the device's country.

## Check it

| What | Where |
| --- | --- |
| Reading checks, pins, state, prices, approval | `shared/logic/` with test files in `shared/fixtures/` |
| Pin answers, one tap each | `shared/logic/answer.ts`, `shared/fixtures/answers.json` |
| Second reader compare | `shared/logic/compare.ts`, `shared/fixtures/compare.json` |
| Database rules and their tests | `firebase/firestore.rules`, `web/tests/rules/firestore.test.ts` |
| Remote Config template | `firebase/remoteconfig.template.json` |
| Allowed cloud models and free limits | `shared/rules/models.allow.json`, `docs/receipts/free-tier.md` |
| Firebase AI Logic calls per platform | **To be filled** |

## Run the tests

Needs Node 24. From the repo root:

```bash
npm --prefix web ci
npm --prefix web run test:shared
```

The rules tests run on the Firestore emulator, which needs Java 21 or newer. Set `JAVA21_HOME` to such a JDK when
your default Java is older, then:

```bash
npm --prefix web run test:rules
```

## Run the app

**To be filled** for web, Android and iPhone, each from a fresh clone with your own Firebase project.

## Privacy

Built now: the database refuses any top level field for a name, a phone or an email, and only the signed in owner can
read or write a shop's records (rules tests `T-21` and the owner tests). **To be filled:** what stays on the device,
what may go to the cloud, and the tests that prove it.

## Cost

The Firebase project is on the free Spark plan with no billing account, so nothing in it can bill anyone. The free
cloud limits per day were read for this project: 500 requests for `gemini-3.5-flash-lite`, 20 for
`gemini-4-hydrogen` and 20 for `gemini-3.8-flash` (`docs/receipts/free-tier.md`). When they run out, the app waits
for the next day and the tailor goes on by hand.

## Licence

Apache 2.0, see `LICENSE`. Notices for the libraries used: **To be filled** in `NOTICE`.
