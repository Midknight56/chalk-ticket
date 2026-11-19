import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 24.4, T-33 (spec 9b): no device model and no signal: one job is saved and a line can go in by hand.
/// Signal returns, even signal that flickers: the job runs once, its lines arrive as proposed, the hand line stays, and
/// the job is gone. Web read-when-signal.test.ts, Android ReadWhenSignalReturnsTest.
@MainActor
struct ReadWhenSignalReturnsTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-signal-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-signal-\(UUID().uuidString)")!

  @Test func theButtonWordIsReadWhenSignalReturns() {
    _ = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible }, backend: FakeBackend([], availability: .deviceNotEligible))
    #expect(T("s5.readLater") == "Save. Read when signal returns")
  }

  @Test func signalBackRunsTheJobOnceWithTheLinesProposedAndTheHandLineKept() async throws {
    let fake = FakeBackend([], availability: .deviceNotEligible)
    let app = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible }, backend: fake)
    app.remote.set(KitConfig.cloudEnabledKey, "true")
    app.config.markFetched()
    app.startShop(unit: .cm, currency: "CAD")
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-11-20", rush: false, customerRef: nil)
    app.saveTicket(t)
    let f = app.newFitting(t, note: "Take in waist 2 cm.")
    app.saveFitting(t, f)
    app.signal.forcedOffline = true
    #expect(app.read.canQueue)
    app.read.queue(t.id, f.id)
    #expect(app.read.queued == [[t.id, f.id]])
    #expect(fake.requests.isEmpty)

    // A line by hand while the job waits.
    var waiting = try #require(app.fittings(t.id).first { $0.id == f.id })
    var hand = Line(id: ULID.make(), part: "leg_hem", op: "shorten", side: .left, nm: 10_000_000, unit: "cm", basis: "total",
                    status: "edited", origin: "manual")
    hand.amount = 1
    hand.meaningConfirmed = true
    waiting.lines.append(hand)
    app.saveFitting(t, waiting)

    // Answers for every run, so a second run would show as a second request.
    for _ in 0..<3 { fake.push(.answer(ReadServiceTests.wire([ReadServiceTests.waist]), source: .inCloud)) }
    let answering = Task { @MainActor in
      while !Task.isCancelled {
        app.read.ask?.answer(.send)
        try? await Task.sleep(for: .milliseconds(5))
      }
    }
    defer { answering.cancel() }
    // Signal that flickers: on, off, on.
    app.signal.forcedOffline = false
    app.read.signalChanged(true)
    app.signal.forcedOffline = true
    app.read.signalChanged(false)
    app.signal.forcedOffline = false
    app.read.signalChanged(true)
    await app.read.wait(f.id)
    try? await Task.sleep(for: .milliseconds(200))
    await app.read.wait(f.id)

    #expect(fake.requests.filter { $0.prompt.contains("Take in waist") }.count == 1)
    let lines = try #require(app.fittings(t.id).first { $0.id == f.id }).lines
    #expect(lines.filter { $0.part == "waist" }.map(\.status) == ["proposed"])
    #expect(lines.contains { $0.id == hand.id })
    #expect(app.read.queued.isEmpty)
  }
}
