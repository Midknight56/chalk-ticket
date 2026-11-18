# Chalk Ticket iPhone log

## 17 Nov: every greyed main button says why

| Screen | Button | Greyed when | What the tailor sees | Tap on the greyed button |
| --- | --- | --- | --- | --- |
| S5 | Read note, Save. Read when signal returns | the note is empty | "Type the note first." | opens the note box with the keyboard and a red outline |
| S5 | Read note | no model and no signal | `s5.who.none` just above (already there) | nothing |
| S6 | Confirm lines | a read is running | `s6.reading` under the button | nothing (the app is busy) |
| S6 | Confirm lines | red pins | `s9.blocked.pins` as a button | scrolls to the first red pin and outlines it until a pin is answered |
| S6 | Confirm lines | no lines and no remarks (an empty note) | "Add a line first." | opens a new line |
| S10 | Print, Save as PDF | the paper is out of date | `s10.outOfDate` under the buttons; Approve again sits above | nothing |
| S1, S3, S9 | Start, Save, Approve | a choice is missing | their reasons were already shown | no change |

A greyed button now looks greyed: 55% as the web's `.btn:disabled`. Save as PDF is greyed on an out of date paper, as on the web.

For the lead: lines with no key

| File | Words |
| --- | --- |
| `ios/ChalkTicket/Screens/S05Note.swift` | Type the note first. |
| `ios/ChalkTicket/Screens/S06Review.swift` | Add a line first. |

Tests: `GreyedTests` (4 UI tests) failed on the old screens (all 4) and pass on the new ones. UI 18, app 28, logic 71 pass. Theme check PASS (after `GarmentIcon.swift:44` named its circle width for the stricter check). Gates PASS. Pictures: `docs/ios-screens/S05-greyed.png`, `S06-greyed-empty.png`, `S06-greyed-pointed.png`, `S10-greyed.png`.

## 17 Nov: the real model, proved on this phone and in the cloud

The app builds the real Firebase backend (kit `HybridStart`); the scripted model runs only in DEBUG with `-fakeModel`. The config file is copied into the built app only.

| Call | Where | Result | Picture |
| --- | --- | --- | --- |
| Part read, "sleeves up 1.5 both, keep buttons" | the Apple model on this Mac's simulator | "On this device" chip; 6 of 6 runs passed after the fix below, 6.5 to 8.2 s | `docs/ios-screens/proof-device-read.png` |
| Whole note read with no device model (`-model none`) | Gemini through Firebase AI Logic, App Check debug token from the environment | "In the cloud" chip | `docs/ios-screens/proof-cloud-read.png` |

The device read failed 2 of 7 times before: the model repeated one row until the answer filled the 4096 token window ("Content contains 4092 tokens, which exceeds the maximum allowed context size of 4096"). Two fixes:

- The part read uses `DeviceReadAnswer`, the same rows with the limit of 2 from `read.wire.json`. It is safe here because the part read never goes to the cloud (the cloud refuses a guided shape with limits). The parity test checks the 2 against the shared file.
- Kit 97c5e28: `FeatureSpec.deviceAnswerTokens` caps a device answer (400 for the part read), so a runaway answer fails in seconds. The cloud gets no cap.

Tests: logic 71, app 29, UI 18 plus the 2 proof tests (skipped with no token). Release build passes. Gates PASS; `wiring_gate --platform ios` PASS.

For the lead: `s6.readFailed` says "The cloud could not read this note" also when the device read failed. A device failure may want its own words.

## C7 customer copy, usage counts, Delete my data (17 Nov, owner)

Built in the owner session (the lane could not start: folder trust prompt, not answered for the person).

What changed:

| Part | Files |
| --- | --- |
| Copy table (16.A6, `copyRows` and `DICT`) | `ios/ChalkLogic/Sources/ChalkLogic/CopyTable.swift`, test `CopyTableTests` |
| Copy check and fold (`checkCopy`, `foldSentences`) | `ios/ChalkLogic/Sources/ChalkLogic/CopyCheck.swift`, test `CopyCheckTests` |
| C7 service: PREFER_IN_CLOUD, 6 a cloud call, 1 a device call, one retry, device only on WAIT kinds, What goes up sheet before each cloud call | `ios/ChalkTicket/AI/CopyService.swift` |
| S18 screen, opened from S9 and S10 as on the web | `ios/ChalkTicket/Screens/S18CustomerCopy.swift`, `Routes.swift`, `S08S09.swift`, `S10Paper.swift` |
| Usage counts: 48 names from `events.json`, 999 cap, once a minute and on background, only while Share usage counts is on, doc keys `schemaVersion`, `month`, `platform: "ios"`, `counts` | `ios/ChalkTicket/Data/Usage.swift`, `FirestoreUsageWriter.swift` |
| Delete my data: two confirms (ask, then type DELETE), the web's order (marker, usage months, shop, marker done, sign out), then every local record | `AppModel.deleteMyData`, `MoreScreens.swift` |
| About: the 48 names and the licences lines, About words now from keys | `MoreScreens.swift` |

The usage write needs a live `shops/{uid}` document (rules `live(uid)`), so the writer sends the shop document first with the web sync's keys.

Counted at the iPhone act that matches the web: tour, ticket_new, note_read, lines_confirm, approve, print (S10 and S18), copy, pickup, delete, pin_shown, pin_answered, cloud_429, private_on/off (at the one place the shop is saved), preview_shown/refused.
Not counted, the iPhone has no such act yet: model_get_* (Apple's model has no download button), second_read_*, prices_import_*, backup_save_*, backup_open_*, link_*.

Tests, each shown red first (compile red: `cannot find 'CopyTable' in scope`; app: `value of type 'AppModel' has no member 'copy'`, `'usage'`, `'deleteMyData'`):

| Run | Result |
| --- | --- |
| `swift test` in `ios/ChalkLogic` | 79 tests pass |
| App tests (Swift Testing) | 46 pass, 14 new in `CopyUsageTests` |
| UI tests (XCTest, real proof skipped) | 21 pass, 3 new in `CopyDeleteTests` |
| Release build | `** BUILD SUCCEEDED **` |
| Theme check, 4 gates, wiring gate ios | PASS, PASS x4, PASS |

Wiring gate note: with the method names `make`, `run` and `confirm` the gate still passed when the S18 call was cut (it matched `ULID.make()` in screens). Renamed to `makeCopy`, `translate`, `askBeforeCloud`: now the cut fails (`feature "c7_copy" ... no screen reaches it`) and the restore passes.

Real proof (token only in the environment, never printed):

| Call | Result |
| --- | --- |
| C7 cloud, Spanish | PASS. "Acortar ambos largos de manga 1 cm." `docs/ios-screens/proof-copy-cloud.png` |
| Usage write, read back from the server (counts only) | `copy_end=1 copy_fail=2 copy_start=3 preview_shown=1`, later `copy_start=7 copy_fail=6`: increments land |
| C7 device, French | BLOCKED. Apple's model in the simulator refuses every call: `FoundationModels.LanguageModelSession.GenerationError Code=-1`, under it `ModelManagerServices.ModelManagerError Code=1026`, while `availability` reads available. The control (`testOneRealReadOnTheDevice`, green earlier today) now fails the same way. The Mac's own model answers a host script. Not fixed by a simulator restart or by shutting the other 3 simulators. |

Pictures, looked at: `s18-copy-scripted.png`, `proof-copy-cloud.png`, `s15-delete.png`, `s15-delete-ask1.png`, `s15-delete-ask2.png`, `s16-usage.png`.
