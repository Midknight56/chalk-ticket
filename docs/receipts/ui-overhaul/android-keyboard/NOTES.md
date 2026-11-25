# Keyboard open, Android (25 Nov 2026)

320 x 568 dp, text at 200%, the phone's 24 dp status and 48 dp navigation bars (sheet windows too), the model download
running, a 260 dp keyboard. A screen test on the PC, not a real phone. Test: `ScrollRoomKeyboardTest`.

| Screens | Result |
| --- | --- |
| 11 with a text field: queue, new and edit ticket, note, line editor, pickup, history, price sheet, paste, settings, customer edit | Each focused field shows as tall as it is, above the keyboard; every scroll area keeps 142 dp or more; each main button shows whole. |
| 2 tab screens with no field (prices, more) | Every scroll area keeps 142 dp or more. |

No change to the app. Control (in the test): a field in a page squeezed to 4 dp is reported.

Seen in the pictures: the note screen's shorthand chips are one row that scrolls sideways (by design in the code), so
the last chip shows cut at 200%.
