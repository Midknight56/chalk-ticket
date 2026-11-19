import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 25.7, R-39 (spec C: "Truncated generated JSON and nullable amount. Truncation is incomplete; null is
/// omitted during adaptation. No confirmed malformed record."; Android TruncatedReadTest), on the device read:
/// an answer cut off in the middle is asked once more, then makes no line and confirms nothing; a null amount makes a
/// proposed line whose synced record leaves the amount out and fits the shared schema.
@MainActor
struct TruncatedReadTests {
  let base = ReadServiceTests()

  @Test func aCutOffAnswerIsAskedOnceMoreThenMakesNoLine() async {
    let (app, fake, t, f) = base.rig(device: true, cloud: false)
    let cut = FakeBackend.Step.answer(#"{"lines":[{"part":"waist","op":"take_in","side":"none","amount":2,"unit":"cm","basis":"unst"#, source: .onDevice)
    fake.push(cut, cut)
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    let s = base.saved(app, t, f)
    #expect(fake.requests.count == 2, "a broken answer is asked once more, then left")
    #expect(s.lines.isEmpty, "a cut off answer makes no line, not part of one")
    #expect(s.status != "confirmed")
  }

  @Test func aNullAmountMakesAProposedLineWhoseRecordLeavesItOut() async throws {
    let (app, fake, t, _) = base.rig(device: true, cloud: false)
    let f = app.newFitting(t, note: "Take in waist a little.")
    app.saveFitting(t, f)
    fake.push(.answer(ReadServiceTests.wire([["part": "waist", "op": "take_in", "side": "none", "amount": NSNull(), "unit": "none",
                                               "basis": "unstated", "quote": "Take in waist a little"]]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    let s = base.saved(app, t, f)
    #expect(s.lines.count == 1, "the line is kept: \(s.dropped ?? [])")
    let line = try #require(s.lines.first)
    #expect(line.amount == nil && line.status != "confirmed" && s.status != "confirmed", "\(line)")
    guard case let .ok(_, data) = try #require(app.cloudRecord(uid: "uid-test", key: "fitting/\(t.id)/\(f.id)")) else {
      Issue.record("the fitting fails its schema: \(String(describing: app.cloudRecord(uid: "uid-test", key: "fitting/\(t.id)/\(f.id)")))")
      return
    }
    let lines = try #require(data.objectValue?["lines"]?.arrayValue)
    let first = try #require(lines.first?.objectValue)
    #expect(first["amount"] == nil, "the null amount is left out of the record: \(first)")
  }
}
