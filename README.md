# Chalk Ticket

Check the instruction before the cut.

## Judging criteria at a glance

Chalk Ticket is a hybrid AI app for alteration tailors, built with Firebase AI Logic. Gemini Nano reads the fitting
note on the device in Chrome and on Android, Apple Foundation Models read it on iPhone, and Gemini models in the cloud
read it when the device has no model and check it a second time before the cut.

**Technological Implementation:** "How well is the project built, and how effectively does it use Firebase AI Logic hybrid inference as part of the solution?"
Chalk Ticket turns an alteration tailor's fitting note into a checked job ticket. Every model call goes through
Firebase AI Logic, and each feature has its own mode. The note is read in
small parts with PREFER_ON_DEVICE. When the device has no model, the whole note is read ONLY_IN_CLOUD after the tailor
sees what goes up. A second reader, a different cloud model, runs ONLY_IN_CLOUD before approval. The price list import
runs ONLY_IN_CLOUD. The customer copy in Spanish or French runs PREFER_IN_CLOUD, or ONLY_ON_DEVICE when the shop turns
on "Device model only". Each line shows which side read it, from the SDK's own `inferenceSource` on the web and Android
and `modelVersion` on iPhone. If the SDK does not say which side answered, the chip says "Source not reported" and never guesses. Plain code checks every line: its quote must be in the note, a line twice is dropped, and
each dropped line is listed with why. App Check guards every cloud call: on 18 Nov a call with no token got HTTP 401
and a call with a token got HTTP 200. Sign in is quiet and anonymous, Cloud Firestore keeps tickets with no signal,
and Remote Config holds the model names. Proof: 41 of 41 Firestore rules tests pass, and 33 of them fail against a
rules file that allows everything; 797 web and shared logic, 592 Android and 17 browser tests pass.

**Design:** "Does the project deliver a complete, coherent product experience, not just a technical proof of concept?"
It is a full shop tool. A work queue, a ticket for each garment, a note for each fitting, a review screen with each
line beside the words it came from, a compare view between fittings, an approval sheet, a printed ticket, prices,
pickup, history, customers and settings. Each problem shows as a pin with one tap answers. Approving a cut is a held
press. 100 web screen pictures, at phone and desktop sizes, are in the repo under `captures/web/`. An outside judge
walk followed the testing steps word for word and passed all 9, on a computer and on a phone, with the first lines
back in 5.5 to 12.7 seconds and no errors.

**Potential Impact:** "Does the project make a credible, specific case for solving a real problem for a real audience, and does the solution address it based on what's demonstrated?"
A wrong cut cannot be undone. In a New Zealand Disputes Tribunal case, a shop cut 6 cm off a new kilt while hemming
it. The tribunal found "it was the shop's responsibility to make it clear that the hem would be cut", and ordered the
shop to pay NZ$182.50 ([[2018] NZDT 1481](https://www.justice.govt.nz/assets/ZC-v-NU-Ltd-2018-NZDT-1481-2-August-2018.pdf), 2 August 2018). Fewer hands do the work: the Associated Press, citing the U.S. Bureau of Labor
Statistics, reported "fewer than 17,000 tailors, custom sewers and dressmakers working in business establishments
nationwide", "a 30% decline from a decade earlier" ([Associated Press via WTOP](https://wtop.com/national/2026/04/tailors-and-dressmakers-retire-their-pincushions-as-us-demand-for-skilled-sewers-grows/), 6 April 2026). Chalk Ticket makes every shortening order say cut or
turn up before approval, and pins a unit that changed since the last fitting. A ticket of 60 lines prints every line on 80 mm shop paper, A6, A5 and Letter.

**Quality of the Idea:** "Is this a creative, non-obvious use of Firebase AI Logic, and does the team show genuine understanding of the problem space?"
Most hybrid apps put the device first for privacy alone. Here the device is first because the note is written at the
fitting, where signal is weak and a mistake costs the most. The cloud is the second pair of eyes before the cut. The
model never decides a measurement. It only finds the tailor's own words and sorts them. Code owns the units, the
wearer's left and right, the order of fittings and the sums. A new total and an added change are kept apart. The
tailor owns the cut.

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
| Customer explanation in Spanish or French | The cloud first (PREFER_IN_CLOUD); on the device only when Settings, Device model only is on | `gemini-3.5-flash-lite` |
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
| Firebase AI Logic calls, web | `web/kit/firebaseBackend.ts` (imports `firebase/ai`, reads `inferenceSource`); features in `web/src/ai/read.ts`, `copy.ts`, `prices.ts` |
| Firebase AI Logic calls, Android | `android/kit/src/main/kotlin/com/midknightltd/hybridkit/ai/FirebaseEngine.kt`; features in `android/app/src/main/java/com/midknightltd/chalkticket/data/Core.kt` |
| Firebase AI Logic calls, iPhone | `ios/Kit/Sources/HybridKitFirebase/FirebaseBackend.swift`; features in `ios/ChalkTicket/AI/ReadService.swift`, `CopyService.swift` |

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

To test the finished app, follow `docs/JUDGES.md`. It needs no build and no login.

To build it yourself you need your own Firebase project with Firebase AI Logic (Gemini Developer API), anonymous
sign in, Cloud Firestore with `firebase/firestore.rules`, Remote Config from `firebase/remoteconfig.template.json`,
and App Check (reCAPTCHA Enterprise on the web, Play Integrity on Android, App Attest on iPhone). The config files are
never committed.

- Web: put your web app config in `web/.env.local` as `VITE_FB_API_KEY`, `VITE_FB_AUTH_DOMAIN`, `VITE_FB_PROJECT_ID`,
  `VITE_FB_STORAGE_BUCKET`, `VITE_FB_MESSAGING_SENDER_ID`, `VITE_FB_APP_ID` and `VITE_RECAPTCHA_ENTERPRISE_SITE_KEY`,
  then run `npm --prefix web ci` and `npm --prefix web run dev`.
- Android: put your `google-services.json` in `android/app/`, then run `./gradlew :app:installDebug` in `android/`
  (JDK 17). A debug build uses the App Check debug provider: register its debug token in the Firebase console.
- iPhone: see "iPhone" below.

### iPhone

You need a Mac with Xcode (built and tested with Xcode 27.2) and XcodeGen (`brew install xcodegen`). The Xcode
project is not in the repo. XcodeGen makes it from `ios/project.yml`. The app needs iOS 26.0 or newer.

Firebase config: the real `GoogleService-Info.plist` is never in the repo. Copy the example, then fill it from your
own Firebase project (Project settings, Your apps, an iOS app with the bundle id `com.midknightltd.chalkticket`):

```sh
cp ios/Config/GoogleService-Info.example.plist ios/Config/GoogleService-Info.plist
```

A build step copies that file into the built app. Without it the app still builds and opens, but Firebase does not
start, so no model answers and the app shows that no model is ready.

Make the project, then run the tests on a simulator:

```sh
cd ios
xcodegen
xcodebuild test -project ChalkTicket.xcodeproj -scheme ChalkTicket -destination 'platform=iOS Simulator,name=iPhone 17'
```

To run it, open `ios/ChalkTicket.xcodeproj` in Xcode, pick the `ChalkTicket` scheme and an iPhone simulator, and press Run. The
on device model is Apple Foundation Models, so on device answers need a device with Apple Intelligence turned on.

## Privacy

The full policy is `PRIVACY.md`, also at /privacy on the site and behind Privacy on More. It lists every record,
every field and where it is kept.

- Stays on the device: customer names, phones and emails, and this install's settings. They go into a backup file
  only when you tick the box.
- May go to the cloud: a note, a price list or a customer copy, only when the device has no model of its own, there
  is signal, and you said yes on the **What goes up** sheet, which shows the exact words first. Settings, Device model
  only turns the cloud off.
- Your account: tickets, fittings, prices and waiting cloud jobs, in Cloud Firestore. Only the signed in owner can
  read or write them, and the database refuses any top level field for a name, a phone or an email (rules tests
  `T-21` and the owner tests).

Tests that prove it: `web/tests/unit/sync.test.ts` ("never the customer record", "sends only keys the rules allow"),
`web/tests/unit/privacy-records.test.ts` (the policy names every stored record and field), `web/tests/unit/privacy.test.ts`
(the usage counts hold no text, no id and no time), and the rules tests in `web/tests/rules/firestore.test.ts`.

## Cost

The Firebase project is on the free Spark plan with no billing account, so nothing in it can bill anyone. The free
cloud limits per day were read for this project: 500 requests for `gemini-3.5-flash-lite`, 20 for
`gemini-4-hydrogen` and 20 for `gemini-3.8-flash` (`docs/receipts/free-tier.md`). When they run out, the app waits
for the next day and the tailor goes on by hand.

## Licence

Apache 2.0, see `LICENSE`. Notices for the libraries used, with their licences, are in `NOTICE`.
