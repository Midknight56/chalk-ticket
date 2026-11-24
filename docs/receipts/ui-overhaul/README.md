# iPhone UI overhaul receipts

Each picture has four parts, left to right: the board at 390 pt in light, the simulator in light, the board in dark, the
simulator in dark. The simulator is an iPhone 17 size device on iOS 26, launched with `-seed -screen <name>`.

| Screen | Picture |
| --- | --- |
| 01 Queue | ios-queue.png |
| 02 Fitting note | ios-note.png |
| 03 Review lines | ios-review.png |
| 04 Approve | ios-approve.png |
| 05 Job ticket | ios-ticket.png |

## 320 pt with text at 200%

`ios-320-<screen>.png`: the same screens at the debug width of 320 pt (`-width 320`) with the text size at
Accessibility L, light mode.

## What differs from the board, on purpose

- Back is the kit header's: the arrow and the word, drawn in the screen. The system bar is hidden there and the edge swipe
  back still works (ChromeTests.testSwipeBackStillWorks). The note screen turns the swipe off, because it asks "keep or
  discard" before it leaves.
- The tab bar is the kit's: full width, the open tab on a tape tile. Its labels stop growing at the first accessibility
  size, as the system bar's do. It hides on the screens with a pinned action bar.
- A control that is off has a dashed outline, the card fill and quiet words, not a faded look (ButtonLookTests).
- The model chip shows the state of the simulator's model ("On this device ready"). The board shows "Cloud only".
- The job ticket page stays black on white in dark mode. It is the printed page, the same on screen and on paper.
