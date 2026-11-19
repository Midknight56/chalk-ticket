import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// 24.1 (T-48, spec 9a, S9 controls; web hold-to-approve.test.tsx, Android HoldToApproveTest): one held press makes one
/// version, even when the press fires its done twice.
@MainActor
struct HoldToApproveTests {
  @Test func aPressThatFiresTwiceMakesOneVersion() async throws {
    let a = AppModel(folder: FileManager.default.temporaryDirectory.appending(path: "chalk-hold-\(UUID().uuidString)"),
                     defaults: UserDefaults(suiteName: "chalk-hold-\(UUID().uuidString)")!, availability: { .available },
                     backend: FakeBackend([], availability: .available))
    a.startShop(unit: .cm, currency: "CAD")
    let t = a.makeTicket(number: a.newNumber(), garment: .trousers, label: "", due: "2026-11-20", rush: false, customerRef: nil)
    a.saveTicket(t)
    let f = a.newFitting(t, note: "Take in waist 2 cm.")
    a.saveFitting(t, f)
    let fake = try #require(a.backend as? FakeBackend)
    fake.push(.answer(ReadServiceTests.wire([ReadServiceTests.waist]), source: .onDevice))
    a.read.start(t.id, f.id)
    await a.read.wait(f.id)
    #expect(a.confirmLines(a.ticket(t.id)!, try #require(a.fittings(t.id).first { $0.id == f.id })))
    let now = try #require(a.ticket(t.id))
    let lines = a.versionLines(now, a.currentState(t.id).lines) { _ in (0, nil) }
    let totals = a.totals(now, subtotal: 0)
    let first = try #require(a.approveOnce(press: "p1", now, lines: lines, totals: totals, agreedAt: nil))
    let again = try #require(a.approveOnce(press: "p1", a.ticket(t.id)!, lines: lines, totals: totals, agreedAt: nil))
    #expect(again.id == first.id, "the second done made a new version")
    #expect(a.versions(t.id).count == 1)
  }
}
