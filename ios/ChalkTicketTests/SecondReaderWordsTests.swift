import ChalkLogic
import Foundation
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 6.2 (spec 16.A3, web S09Approve.tsx:55): equal complete second readings say "Second reader matches
/// these lines."; "differs" counts only the differences not kept.
@MainActor
struct SecondReaderWordsTests {
  init() { _ = AppModel(folder: FileManager.default.temporaryDirectory.appending(path: "chalk-sr-\(UUID().uuidString)")) }

  func reader(_ json: String) throws -> Fitting.SecondReader {
    try JSONDecoder().decode(Fitting.SecondReader.self, from: Data(json.utf8))
  }

  @Test func agreedSaysMatches() throws {
    #expect(ApproveScreen.secondReaderWords(try reader(#"{"status":"agreed","diffs":[]}"#)) == "Second reader matches these lines.")
  }

  @Test func differsCountsOnlyTheDifferencesNotKept() throws {
    let d = #"{"id":"%@","kind":"extra","key":"k","text":"t","quote":"q","kept":%@}"#
    let sr = try reader(#"{"status":"differs","diffs":["# + String(format: d, "a", "true") + "," + String(format: d, "b", "false") + "]}")
    #expect(ApproveScreen.secondReaderWords(sr) == "Second reader differs: see 1")
  }

  @Test func offWaitingAndFailedKeepTheirWords() throws {
    #expect(ApproveScreen.secondReaderWords(nil) == "Second reader is off")
    #expect(ApproveScreen.secondReaderWords(try reader(#"{"status":"waiting","diffs":[]}"#)) == "Second reader is waiting for signal")
    #expect(ApproveScreen.secondReaderWords(try reader(#"{"status":"failed","diffs":[]}"#)) == "Second reader could not complete the check.")
  }
}
