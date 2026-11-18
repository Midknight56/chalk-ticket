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
