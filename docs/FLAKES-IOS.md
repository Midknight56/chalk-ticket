# iPhone test flakes

A test that failed once and then passed on reruns. A second failure of the same test gets a real look, not a rerun.

| Date | Test | Failure | Reruns |
| --- | --- | --- | --- |
| 18 Nov 2026 | `ChalkTicketUITests/CopyDeleteTests/testAFailedExplanationKeepsTheTranslatedTable` | `CopyDeleteTests.swift:65`: `send.waitForExistence(timeout: 10)` was false. The What goes up sheet did not show in 10 s, in a run of 187 tests, on the branch before a82661f | Passed alone, then 15 of 15 with `-test-iterations 3` |
