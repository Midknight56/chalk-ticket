# iPhone deep walk: report (25 Nov 2026)

Branch `ios-chalk-deepwalk`, built on Chalk main 37cb0af (the iOS code on origin/main b2382a0 is the same as 37cb0af).
All three jobs are green. Simulators used: ios2-se `8461C99F` (iPhone SE size) and ios2-d `E17137AE` (iPhone 17 size). Both
are back to light mode.

## Result

| Job | Old main (red) | This branch (green) |
| --- | --- | --- |
| 1. Deep walk, every screen, XXXL, dark | SE size: 20 of 29 tests fail. iPhone 17 size: 17 of 29 fail. | SE size: 30 of 30 pass. iPhone 17 size: 30 of 30 pass. |
| 2. Side remark rule | 3 of 5 logic tests fail | 113 of 113 logic tests pass (`swift test`) |
| 3. Queue margins at 320 wide, XXXL | `testQueueKeepsItsMarginsAt320AtTheLargestText` fails | passes on both sizes |
| Regression | | Unit tests 274 of 274 pass. Other UI tests (every file except the walk) 41 pass, 0 fail, 7 skip (the real model and real account tests skip themselves). |

The old main runs used the new walk tests (`AccessibilityWalkTests.swift`) copied onto a checkout of origin/main. The failure text of
every test is saved in `docs/receipts/ios-deepwalk/red-old-main-se.txt` and `red-old-main-iphone17.txt`.

## Job 2: side remark rule

Red, on origin/main's logic with the new test file (`ios/ChalkLogic/Tests/ChalkLogicTests/CheckSideRemarkTests.swift`):

```
Expectation failed: l.remark == "both sides"      l.remark -> nil
Expectation failed: ... remark == "Left and Right"   remark -> nil
Expectation failed: sentence(...) == "Take in the waist by 2 cm. (both sides)"   -> "Take in the waist by 2 cm."
Test run with 5 tests in 1 suite failed after 0.006 seconds with 3 issues.
```

The other 2 of the 5 tests (no remark when the note names no side; no remark on a part that has a side) pass on old main by design.
Green: 5 of 5, and the whole logic package 113 of 113. The Swift code (`Units.sideWordsAsWritten`, one line in `Check.swift`) is the same rule
as `shared/logic/units.ts` and `check.ts`: the part has no side (`sided == "never"`), so the tailor's side words, from the first
side word to the last with a trailing "side" or "sides", go into the remark, at most 120 characters. The ticket line reads exactly
`Take in the waist by 2 cm. (both sides)`.

## Job 3: Queue margins

Cause: at XXXL on a 320 wide phone, a ticket card put the state chip (a fixed width pill) beside the garment tile. That row could not
get narrower than the tile plus the chip, which was wider than the screen. The scroll view took that width, so the whole screen
(header included) was centred and cut at both sides. Fix in `S02Queue.swift`: on the narrow layout the chip goes under the whole row.

Red text on old main (SE size): `'Queue' runs from -13 to 157 of 320`, `'Number or label' runs from 49 to 321 of 320`,
`'Not saved to your account yet' runs from -3 to 307 of 320`. On the iPhone 17 size: `'Queue' runs from 0 to 170 of 320`, and others.

Pictures, top of the page, old against new (dark and light, both sizes), `docs/receipts/ios-deepwalk/`:
`queue-top-320-se-dark-before.png` / `-after.png`, `queue-top-320-se-light-...`, `queue-top-320-d-dark-...`, `queue-top-320-d-light-...`.
(`queue-320-<se|d>-before|after.png` are the test's own pictures, taken after three swipes.)

Also fixed on the Queue: the header now scrolls with the page at the accessibility sizes (it took half the screen), through
`tabHeader` and `FlowPage` from the WIP helpers.

## Job 1: deep walk

One test per screen (More, S0 to S19) plus the two tab tests. Each walk opens the screen with `-screen`, scrolls it in steps, and at
every step checks: text cut off, text over other text, buttons under 44 points, controls with no name, buttons no swipe reaches, and
Apple's accessibility audit (dynamic type, clipped text, element description, hit region). The test keeps a picture of every step.

What I kept from the WIP commit: the walk tests, the layout helpers (`FlowPage`, `FlowHeaderRow`, `tabHeader`, `PinnedBar`,
`segmentedUnlessLarge`, `NudgeRow`) and their use on S04 to S18 and More. The side remark logic was already right. What I
changed or added is below.

### Faults fixed in the app

| Fault on old main | Screens | Fix |
| --- | --- | --- |
| The sync chip in the header ("Not saved to your account yet") wrapped to 3 lines in a box sized for 2, so it ran over the next chip and over the title | More, Queue, S4, S5, S6e, S6r, S8, S9, S10o, S11, S13, S13p, S18, tabs | `StatusChips` is always a column at the accessibility sizes. `StatusChip` takes `wraps`: the whole line, its own height (`UI/Components.swift`) |
| The ticket card on the Queue made the screen wider than 320 | Queue | Chip under the row (above) |
| Header and action bar pinned, so they took most of a small screen; buttons no swipe reached | S9, S9d, S10, S10o, S18 | The header scrolls first and the action bar last (`FlowPage`, WIP helpers, kept) |
| Two fitting pickers and an arrow in one row: each word broke into single letters and ran over the "Changed" title | S8 | Stacked at the accessibility sizes (`S08S09.swift`) |
| Segmented controls and steppers under 44 points | S7, S15 | Menu rows at the large sizes, `NudgeRow` for tax and rush (WIP helpers, kept) |
| The answer chip "in" was 34 points wide. The 44 point frame was outside the button, so the tap area was the word | S6r | Padding and the 44 point minimum inside the button label (`FlowChips` in `S06Review.swift`) |
| Shop name field cut at "Harbour Alte..." | S15 | The field wraps (1 to 4 lines), keeps its name, Return ends the entry |
| "$25.30" read alone with no word for what it is | S11 | The Total row is one accessibility element: "Total, $25.30" |
| The scrolling header in a Form sat in a rounded row with 16 point side gaps (ruler strip with rounded ends) | S11, More | `FlowHeaderRow` is its own section with no side margin |
| "Add price" and "Paste your price list" clipped | S13 | `ButtonPair` (WIP, kept) |

### Changes to the check (every one has a reason and a picture)

1. **Unnamed switch inside a named switch (S0, S3, S13p, S18).** A SwiftUI Toggle shows two switches: the named row VoiceOver reads and
   the system's own unnamed knob inside it. A probe of S3 at XXXL printed `switch 'Rush' (16, 1234, 343 by 63)` and
   `switch '' (298, 1252, 63 by 28)` (`probe-switch-and-remove-all.txt`). The check skips an unnamed switch whose centre is inside a named
   one. A switch with no name outside a named one still fails. Picture: `S3-1-se-after.png` (the Rush row with its label).
2. **Text that scrolled under the pinned header (S3, S14, S15).** The header (system navigation bar, or the app's strip with Back) is solid,
   so text that starts under it is cut at its lower edge and is not over the title. The check now leaves out text that starts under the
   header, except the header's own title. Picture: `S14-under-the-header.png` (text cut at the bar's edge).
3. **"Remove all" on S19, iPhone 17 size only.** The audit says `User will not be able to change the font size of this
   SwiftUI.AccessibilityNode` for this plain destructive list button. I tried the app's own button style, no destructive role, and an
   explicit scaling font: the audit kept flagging it. So only this one audit item is let through, in a comment in the test, and
   `testRemoveAllScalesWithTheTextSize` measures the row: 52 points at the default size and 93 at XXXL (1.8 times; the test asks for 1.5).
   Pictures: `S19-remove-all-large.png` and `S19-remove-all-xxxl.png`. The row is the system default, left as it was.
4. The overlap message now prints both frames, and the walk keeps a picture of every step (it kept only faulting steps before).

No test was skipped to get green. Nothing was removed from the walk.

### Pictures

`docs/receipts/ios-deepwalk/`: for every screen that failed on old main, `<screen>-<step>-<se|d>-before.png` (old main) and `-after.png`
(this branch) at the same scroll step: 19 pairs at the SE size, 17 at the iPhone 17 size, 8 Queue top pairs, the two S19 pictures and
`S14-under-the-header.png`. Pictures are 1300 points high copies.
Note: where the fix changed the page length, the same step shows a different part of the page.

## Things to know

- **The "+ New ticket" button wraps** to three lines at XXXL on a 320 wide phone ("+" on its own line, then "New", "ticket"). Nothing is cut,
  the walk passes, but it looks rough (see `queue-top-320-se-dark-after.png`). Before the fix it fitted on one line only because the screen
  was wider than the phone. I left it: it is a look call.
- The first full pass after the fixes was stopped when the Mac hit a load average of 201 (other sessions' test runs). I stopped my two
  parallel passes and re-ran them one after the other. The numbers above are from that clean run (`final3`).
- Not checked: other text sizes than XXXL, light mode on the walk, iPad, landscape.
- The old main was not touched. The checkout of origin/main used for the red runs was in the scratch folder and is removed.
