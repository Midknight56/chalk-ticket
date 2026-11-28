# Chalk Ticket

Check the instruction before the cut.

## Judging criteria at a glance

Chalk Ticket is a hybrid AI app for alteration tailors, built with Firebase AI Logic. On supported devices, Gemini
Nano reads fitting notes in Chrome and on Android, and Apple Foundation Models read them on iPhone. When allowed,
Gemini models can read notes in the cloud and give a second reading.

**Technological Implementation:** "How well is the project built, and how effectively does it use Firebase AI Logic hybrid inference as part of the solution?"
Chalk Ticket turns a fitting note into a checked job ticket. In the release app, model calls go through Firebase
AI Logic. A ready device model reads in small parts. The app uses PREFER_ON_DEVICE when cloud reading is allowed
and keeps the read on the device when the cloud is off or the tailor keeps the words here. With approval, the app
can send the whole note ONLY_IN_CLOUD or use the cloud after a device read fails. On the web, the tailor can choose
the cloud for a note.

After the tailor confirms the lines, the optional second reader runs ONLY_IN_CLOUD. It tries a different model first
and labels a repeat using the same model. Approval can show a result or that the reading is still waiting.
Price list import runs ONLY_IN_CLOUD. The Spanish or French customer copy runs PREFER_IN_CLOUD and can use a
ready device model when cloud reading is off, declined or unavailable.

Web and Android use the SDK's `inferenceSource`, and iPhone uses `modelVersion`, to label the source. Review shows
"Source not reported" for an unknown source. Code checks proposed lines against the note, drops duplicates and
lists dropped lines with a reason. App Check is set up for Firebase AI Logic. On 17 Nov, project checks returned
HTTP 401 without App Check and HTTP 200 with App Check on two models. The app can sign in as a guest, keep tickets
on the device without signal and sync them to Firestore. Remote Config sets the cloud model lists.

Proof: 41 of 41 Firestore rules tests pass, and 33 of them fail against a rules file that allows everything. 931 web and shared logic, 904 Android app, 324 Android kit and 99 browser tests pass, with 0 failed. 
**Design:** "Does the project deliver a complete, coherent product experience, not just a technical proof of concept?"
It is a full shop tool. A work queue, a ticket for each garment, a note for each fitting, a review screen with each
line beside the words it came from, a compare view between fittings, an approval sheet, a printed ticket, prices,
pickup, history, customers and settings. Pins flag problems and give the tailor choices. Approval offers a held
press or a separate confirmation. On 27 Nov we followed the judge walk on desktop and passed all 9 steps. The first answer took 5.6 seconds. The run had 0 console errors. The phone run checked layout only. 
**Potential Impact:** "Does the project make a credible, specific case for solving a real problem for a real audience, and does the solution address it based on what's demonstrated?"
A wrong cut cannot be undone. In a New Zealand Disputes Tribunal case, a shop cut 6 cm off a new kilt while hemming
it. The tribunal found "it was the shop's responsibility to make it clear that the hem would be cut", and ordered the
shop to pay NZ$182.50 ([[2018] NZDT 1481](https://www.justice.govt.nz/assets/ZC-v-NU-Ltd-2018-NZDT-1481-2-August-2018.pdf), 2 August 2018). Fewer hands do the work: the Associated Press, citing the U.S. Bureau of Labor
Statistics, reported "fewer than 17,000 tailors, custom sewers and dressmakers working in business establishments
nationwide", "a 30% decline from a decade earlier" ([Associated Press via WTOP](https://wtop.com/national/2026/04/tailors-and-dressmakers-retire-their-pincushions-as-us-demand-for-skilled-sewers-grows/), 6 April 2026). Chalk Ticket asks whether to cut or
turn up the cloth before approving a measured shortening change. It flags when the same measurement used a different
unit in an earlier fitting.
A ticket of 60 lines prints every line on 80 mm shop paper, A6, A5 and Letter.
We ran it on the kilt case above, as a skirt with the note "Shorten hem 6 cm.". The device model first read it as a leg
hem, and the app flagged "Skirts have no leg hem. Check this line." After that fix, **Approve** would not go on until
the shop chose: "Choose Cut or Turn up for the hem."

**Quality of the Idea:** "Is this a creative, non-obvious use of Firebase AI Logic, and does the team show genuine understanding of the problem space?"
Here the device is first because the note is written at the fitting, where signal is weak and a mistake costs the
most. The cloud offers a second reading.
The model proposes lines from the note. Code checks the source words, handles units and sides, keeps fittings
in order and calculates sums. It keeps a new total apart from an added change. The tailor decides what to cut.

## What it does

A tailor pins a garment and types a short note, such as "shorten both hems 2 cm, take in waist 1 in". Chalk Ticket
turns it into proposed lines beside the words they came from. Pins flag problems and give the tailor choices.
Approving the work fixes a version with its prices and a short code, and the printed job ticket says each
step in plain words.

## Which side does what

| Work | Where it runs | Cloud model when the cloud is used (Remote Config) |
| --- | --- | --- |
| Read the fitting note | On the device first when ready. The cloud needs the tailor's approval | `gemini-3.5-flash-lite` |
| Second reader | Cloud, with a different model tried first | `gemini-4-hydrogen` |
| Price list import | Cloud only | `gemini-3.5-flash-lite` |
| Customer explanation in Spanish or French | The cloud first (PREFER_IN_CLOUD). A ready device model can take over | `gemini-3.5-flash-lite` |
| Units, sides, sums, prices, approval | Code only, on every platform | none |

For fitting notes, the app can try another configured model when one reaches its limit. Cloud features start off.
They need a successful Remote Config fetch for an allowed country and respect "Device model only".

## Check it

| What | Where |
| --- | --- |
| Reading checks, pins, state, prices, approval | `shared/logic/` with test data in `shared/fixtures/` |
| Pin answers | `shared/logic/answer.ts`, `shared/fixtures/answers.json` |
| Second reader compare | `shared/logic/compare.ts`, `shared/fixtures/compare.json` |
| Database rules and their tests | `firebase/firestore.rules`, `web/tests/rules/firestore.test.ts` |
| Remote Config template | `firebase/remoteconfig.template.json` |
| Allowed cloud models and free limits | `shared/rules/models.allow.json`, `docs/receipts/free-tier.md` |
| Firebase AI Logic calls, web | `web/kit/firebaseBackend.ts` (imports `firebase/ai`, reads `inferenceSource`); features in `web/src/ai/read.ts`, `web/src/ai/copy.ts`, `web/src/ai/prices.ts` |
| Firebase AI Logic calls, Android | `android/kit/src/main/kotlin/com/midknightltd/hybridkit/ai/FirebaseEngine.kt`; features in `android/app/src/main/java/com/midknightltd/chalkticket/data/Core.kt` |
| Firebase AI Logic calls, iPhone | `ios/Kit/Sources/HybridKitFirebase/FirebaseBackend.swift`; features in `ios/ChalkTicket/AI/ReadService.swift`, `ios/ChalkTicket/AI/CopyService.swift` |

## Run the tests

Use Node 24.12 or newer in the Node 24 series. From the repo root:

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

To try the hosted web app without a build or account setup, follow `docs/JUDGES.md`.

To build it yourself you need your own Firebase project with Firebase AI Logic (Gemini Developer API), anonymous
sign in, Cloud Firestore with `firebase/firestore.rules`, Remote Config from `firebase/remoteconfig.template.json`,
and App Check (reCAPTCHA Enterprise on the web, Play Integrity on Android, App Attest on iPhone). Keep local
config files out of Git.

- Web: put your web app config in `web/.env.local` as `VITE_FB_API_KEY`, `VITE_FB_AUTH_DOMAIN`, `VITE_FB_PROJECT_ID`,
  `VITE_FB_STORAGE_BUCKET`, `VITE_FB_MESSAGING_SENDER_ID`, `VITE_FB_APP_ID` and `VITE_RECAPTCHA_ENTERPRISE_SITE_KEY`,
  then run `npm --prefix web ci` and `npm --prefix web run dev`.
- Android: put your `google-services.json` in `android/app/`, then run `./gradlew :app:installDebug` in `android/`
  (JDK 17). A debug build uses the App Check debug provider: register its debug token in the Firebase console.
- iPhone: see "iPhone" below.

### iPhone

You need a Mac with Xcode and XcodeGen (`brew install xcodegen`). The Xcode
project is not in the repo. XcodeGen makes it from `ios/project.yml`. The app needs iOS 26.0 or newer.

Copy the example to create your local Firebase config. Fill it from your own Firebase project (Project settings,
Your apps, an iOS app with the bundle id `com.midknightltd.chalkticket`):

```sh
cp ios/Config/GoogleService-Info.example.plist ios/Config/GoogleService-Info.plist
```

A build step copies the Firebase config into the app when it finds one. Firebase model calls need that config.

Make the project, then run the tests on a simulator:

```sh
cd ios
xcodegen
xcodebuild test -project ChalkTicket.xcodeproj -scheme ChalkTicket -destination 'platform=iOS Simulator,name=iPhone 17'
```

To run it, open `ios/ChalkTicket.xcodeproj` in Xcode, pick the `ChalkTicket` scheme and an iPhone simulator, and press Run. The
on device model is Apple Foundation Models, so on device answers need a device with Apple Intelligence turned on.

## Privacy

The policy is in `PRIVACY.md`, at /privacy on the site and under Privacy on More. It lists stored records, their fields
and where they are kept.

- Customer records stay on the device and go into a backup only when you tick the box. Install settings stay on
  that install.
- Cloud model requests can include a fitting note, a second reading, a price list or a customer copy. The app asks
  before sending and can reuse approval for the same words. "Device model only" turns cloud model calls off.
- Tickets, fitting notes and prices can sync to Cloud Firestore. The database rules require the signed in owner
  and reject extra top level fields, including customer names, phones and emails.

Related checks include `web/tests/unit/sync.test.ts` ("never the customer record", "sends only keys the rules allow"),
`web/tests/unit/privacy-records.test.ts` (the policy names every stored record and field), `web/tests/unit/privacy.test.ts`
(the usage counts hold no text, no id and no time), and the rules tests in `web/tests/rules/firestore.test.ts`.

## Cost

The 24 Nov billing check recorded no billing account for this Firebase project. On 17 Nov, the recorded daily free
limits were 500 requests for `gemini-3.5-flash-lite`, 20 for `gemini-4-hydrogen` and 20 for `gemini-3.8-flash`
(`docs/receipts/free-tier.md`). If the cloud cannot answer, the tailor can keep working by hand.

## Licence

Apache 2.0, see `LICENSE`. Notices for the libraries used, with their licences, are in `NOTICE`.
