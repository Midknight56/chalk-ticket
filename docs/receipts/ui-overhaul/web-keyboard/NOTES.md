# Keyboard open, web (25 Nov 2026)

320 x 568, text at 200%, 260 px keyboard (308 px of screen left), headless browser, not a real phone.
Test: `web/tests/e2e/keyboard-320.mjs` (`npm --prefix web run keyboard320`).

| Screens and sheets with a text field | Result |
| --- | --- |
| 18: queue (3), new ticket (3), edit ticket, note (2), line editor, pickup, history (2), price sheets (2), settings, customer sheets (2) | Each field with focus is whole with nothing on it. Each main or delete button is reached by scrolling, whole and uncovered. |

No change to the app. Control (in the same run): with the bars forced to stay on screen, 4 of 6 screens fail.

Seen in the pictures, not a fault this check measures: the queue search box shows "Number or la" of its grey hint at 200%.
