# iOS brief: link choice words and Older shops (20 Nov 2026)

For the Mac session. Three branches changed web and Android. iOS needs the same changes. The strings are already in
the shared strings files, so iOS only needs the screen and data code. Same brief in both repos:
`highwater-list/docs/IOS-BRIEF-2026-11-20-LINK-WORDS-OLDER-SHOPS.md` and
`chalk-ticket/docs/IOS-BRIEF-2026-11-20-LINK-WORDS-OLDER-SHOPS.md`.

Why: on his Pixel, he tapped "Use account list" (Highwater) and "Open it" (Chalk) without seeing what they do to the
phone's own list. In Chalk, the phone's tickets were then kept in a file that no screen could open.

Write a failing test first for each change (red first), then the change.

## 1. Highwater: `hw-clash-words` (93262e6)

The card shown when the Google account already has a list. Each button says what it does to this device's list.
Both sides show an item count and a last saved date (spec line 887 asks for both).

Strings (shared/tables/strings.en.json):

| Key | Text |
| --- | --- |
| more.collision | This Google account already has a list. |
| more.collision_row | {n} {n\|item\|items}, saved {date} |
| more.collision_row_new | {n} {n\|item\|items} |
| more.use_account | Use account list |
| more.use_account_note | This device's list is saved in Older lists. Then the account list opens. |
| more.keep_this | Keep this list |
| more.keep_this_note | Nothing changes. This device keeps its own list. |

`more.collision_row_new` is for a side with no saved date.

iOS changes:
- `ios/HighwaterList/Data/GoogleLink.swift:61` `peekItems`: also read the claim's `updated_at` (text, or a Firestore
  Timestamp read as ISO text). Return the count and that time, as Android `OtherList(items, savedAt)`.
- `ios/HighwaterList/Data/AppModel+Link.swift:71` and `:118`: carry the time into `.clash` (Android
  `LinkView.Clash(handle, theirs, theirSaved)`).
- `ios/HighwaterList/Screens/S19More.swift:279` to `:290`:
  - "This device" (bold), then its row: the item count and `workspace.claim.updatedAt`.
  - "Your account" (bold), then its row.
  - "Use account list" full width, then `more.use_account_note` in small text.
  - "Keep this list" (the main button) full width, then `more.keep_this_note` in small text.
  - The two buttons are stacked, not side by side.
- Tests (`ios/HighwaterListTests/LinkGoogleTests.swift:21` holds the test version of `peekItems`): the card shows both rows with
  dates and both notes. It fits a 320 pt wide screen.
- Android reference: `android/app/src/main/java/com/midknightltd/highwaterlist/ui/ScreensMore.kt` (Clash block and
  `sideText`), test `MoreTest.theChoiceSaysWhatEachButtonDoesWithCountsAndDates`.

## 2. Chalk: `chalk-clash-words` (82f27b5), changed again by `chalk-older-shops`

The question "This account has a shop. Open it, or move this device's tickets into it?" gets one note under each
button. Final text after `chalk-older-shops` (shared/rules/strings.en.json):

| Key | Text |
| --- | --- |
| s21.openItNote | This device's tickets are saved in Older shops. Then that shop opens. |
| s21.moveNote | This device's tickets go into that shop. You see the count first. |

iOS changes:
- `ios/ChalkTicket/Screens/MoreScreens.swift:263` to `:265`: buttons stay full width, each followed by its note in
  small text.

## 3. Chalk: `chalk-older-shops` (fc15f37)

"Open it" and "Use an existing shop" keep this device's workspace in a file. Before this change, no screen could
open that file. Now Settings has "Older shops". Spec line 3497: "Open it keeps the guest workspace locally,
unselected". So it must be reachable.

Strings:

| Key | Text |
| --- | --- |
| s15.useExistingNote | This device's tickets are saved in Older shops. Then that shop opens. |
| s15.olderShops | Older shops |
| s15.olderRow | {date}, {n} {n\|ticket\|tickets} |
| s15.olderNone | No older shops on this device. |
| s15.olderUse | Use this shop here |
| s15.olderUseNote | The shop in use now is saved in Older shops first. Then this one opens, and its tickets go to the account you use now. |
| s15.olderUseFailed | That shop did not open. The shop in use now is still here. |

Behaviour (the same on web and Android; iOS must match):
1. Settings, Data section, after "Customers on this device": an "Older shops" row. It opens a list of the kept
   workspace files, newest first. Each row reads `s15.olderRow`: the time from the file name (ms), and its ticket count.
   With none: `s15.olderNone`. A file that does not read as a workspace is left out and left in place.
2. A row opens the shop read only: the row text, the shop name, one line per ticket (`<number> <label>`, or the
   garment name `garment.<id>` when the label is empty), `s15.olderUseNote`, "Use this shop here", and Cancel.
   Nothing changes until "Use this shop here".
3. "Use this shop here":
   - First keep the shop in use as a new file (`archiveWorkspace`). If that fails, change nothing and show
     `s15.olderUseFailed`.
   - Then put the kept shop's tickets, fittings, versions and price rows in place.
   - The shop record keeps the CURRENT `shopId` and `createdAt`, with the kept shop's other settings and
     `updatedAt` = now. Reason: `firebase/firestore.rules:113` (`kept(['shopId','createdAt'])`) refuses a change to
     either. Web first sent the kept shop's own ids: the shop write was refused, and no ticket went up (found by the
     emulator test).
   - Mark every record of the returned shop unsynced (iOS kinds: shop, ticket, fitting, version, `price-row`), so it
     goes up to the account in use. Sync never removes a cloud record, so the account keeps its own tickets in the
     cloud. I read `AppModel+Sync.swift`: iOS sync is key based like Android, with no removes.
   - Then remove the file of the shop now in use. Then show "Done".
4. Under "Use an existing shop" (signed in, not linked): `s15.useExistingNote`. Hide it while the question card
   (`inUse` or the move count) is showing, so the same sentence is not shown twice.
5. Customers never move: they stay on the device as they are.

iOS specifics:
- `ios/ChalkTicket/Data/AccountLink.swift:170` writes `workspace-<ms>.json` BESIDE the workspace file (not in an
  `archive/` folder), as `JSONValue.object(workspace.records)`. Older shops lists `workspace-*.json` in that folder.
  It must skip `owner-<uid>.json` (the `R-23` park, `AppModel+Owner.swift:14`).
- Two keeps in the same millisecond must not overwrite each other: take the next free number (web does this).
- The Settings screen is `ios/ChalkTicket/Screens/MoreScreens.swift` (`s15.customers` at `:105`,
  `s15.useExisting` at `:244`).
- Red tests first. Model them on `ios/ChalkTicketTests/AccountLinkTests.swift:88` to `:96`, which already finds the
  kept file after `openIt()`:
  - After openIt, Older shops lists one row with the guest's ticket count.
  - The row opens read only and changes nothing.
  - "Use this shop here" brings the guest tickets back.
  - The shop that was in use is now the only kept file.
  - The shop keeps the account's `shopId`.
  - The returned records are unsynced.
  - The view fits 320 pt.
- Android reference: `android/app/src/main/java/com/midknightltd/chalkticket/data/OlderShops.kt`, the Older shops
  block in `ui/ScreensMore.kt`, test `ui/OlderShopsTest.kt`. Web: `web/src/data/accountShop.ts` (`olderShops`,
  `useOlder`), `web/src/screens/S15Settings.tsx`, `web/tests/unit/older-shops.test.tsx`, and the emulator test
  `web/tests/e2e/shop-in-use.spec.ts` ("Older shops").

## Test results on web and Android (20 Nov)

| Branch | Results |
| --- | --- |
| `hw-clash-words` | web unit 377/377, shared 263/263, Android 470/470, e2e 112 passed + 1 failed (`journeys.spec.ts:188`, fails the same on main 20bfcaf) |
| `chalk-clash-words` | web unit 792, shared 437/437, Android 588/588 |
| `chalk-older-shops` | web unit 794, rules 41/41 (emulator), shared 437/437, Android 592/592, emulator e2e `shop-in-use` 3/3 |
