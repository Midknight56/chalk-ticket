# iPhone test flakes

A test that failed once and then passed on reruns. A second failure of the same test gets a real look, not a rerun.

| Date | Test | Failure | Reruns |
| --- | --- | --- | --- |
| 18 Nov 2026 | `ChalkTicketUITests/CopyDeleteTests/testAFailedExplanationKeepsTheTranslatedTable` | `CopyDeleteTests.swift:65`: `send.waitForExistence(timeout: 10)` was false. The What goes up sheet did not show in 10 s, in a run of 187 tests, on the branch before a82661f | Passed alone, then 15 of 15 with `-test-iterations 3` |
| 19 Nov 2026 | `ChalkTicketTests/AccountSyncTests/theSavedPayloadsAreWhatTheSyncWritesNow` | `AccountSyncTests.swift:298`: the saved ios.json did not match what the sync wrote, in a full run of 256 tests. The change under test did not touch what the sync writes. Not yet proven: under load two records may share a time stamp to the millisecond, or the saves' own syncs may write in another order, so the steady form differs | Passed alone, 9 of 9 in its suite, twice |

## Found cause

The `testAFailedExplanationKeepsTheTranslatedTable` failure was not a flake. It failed again at line 67 (the same wait) on 18 Nov 2026 in a full run, then every time alone. UI test launches keep the app's data, and `-seed` only fills an empty install. A run with `-deviceOnly` (FailWordsTests, RealModelProofTests) saved Device model only on, and a later run started with it still on: the copy went to the device model, which is not there in these runs (the app's proof note: `copy failed: device_missing device true`), so no What goes up sheet showed. Fix: in a screen run the switch follows the launch flag both ways (`applyModelFlags` in `DemoModel.swift`).

The `theSavedPayloadsAreWhatTheSyncWritesNow` failure was not a flake either. It failed again on 24 Nov 2026 in two of five full unit runs (272 tests), and passed alone and as a suite. The app's time stamps have whole seconds, and the saved ios.json holds one time for all 15 stamps. A run that crossed a second boundary between two writes (the shop's createdAt and updatedAt, for one) gave two times, so the files differed. Fix: `AccountSyncTests.steady` treats times up to 5 seconds apart as one moment. Red first: `aSecondBoundaryInsideOneRunKeepsTheTimesEqual` failed on the old normaliser.
