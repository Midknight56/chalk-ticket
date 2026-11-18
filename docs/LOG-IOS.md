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
