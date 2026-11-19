import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 25.9, R-48 (spec C: "Expected fallback writes an error log. Test requires the expected source and
/// recovery. It does not fail solely for the known fallback log."; Android ExpectedFallbackLogTest). The app's error log
/// is RunTrace. Each known fallback log is named with its source and the recovery that must follow it; the test passes
/// with that log when the recovery happened, and fails on any log line no known source explains.
@MainActor
struct ExpectedFallbackLogTests {
  struct Known {
    var source: String
    var pattern: String
    var recovery: String
  }

  static let known = [
    Known(source: "ReadService.askChunk: a broken model answer", pattern: #"^bad_output (device|cloud)$"#,
          recovery: "the read asks once more and keeps the second answer"),
  ]

  @Test func aBrokenAnswerIsLoggedAsItsKnownSourceAndTheReadRecovers() async {
    var log: [String] = []
    let base = ReadServiceTests()
    let (app, fake, t, f) = base.rig(device: true, cloud: false)
    app.read.trace = { log.append($0) }
    fake.push(.answer(#"{"lines":[{"part":"waist","op":"take_in""#, source: .onDevice),
              .answer(ReadServiceTests.wire([ReadServiceTests.waist, ReadServiceTests.leg]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)

    let unknown = log.filter { line in !Self.known.contains { line.range(of: $0.pattern, options: .regularExpression) != nil } }
    #expect(unknown.isEmpty, "every error log line has a known source: \(unknown)")
    let bad = Self.known[0]
    #expect(log.filter { $0.range(of: bad.pattern, options: .regularExpression) != nil }.count == 1, "the broken answer is logged once, from \(bad.source): \(log)")
    #expect(fake.requests.count == 2, "recovery: \(bad.recovery)")
    #expect(base.saved(app, t, f).lines.map(\.part) == ["waist", "leg_hem"], "recovery: the lines come from the second answer")
  }
}
