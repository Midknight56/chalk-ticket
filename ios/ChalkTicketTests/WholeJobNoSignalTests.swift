import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 26.2, T-47 (Android WholeJobNoSignalTest): a whole job with no signal. Shop, ticket, a fitting by hand,
/// confirm, approval, sewing, ready and pickup are all saved on the phone, the chip says "{n} waiting for signal", and
/// nothing reaches the account; signal back lands every record and the chip says "All saved".
@MainActor
struct WholeJobNoSignalTests {
  @Test func aWholeJobWithNoSignalWaitsThenLandsWhole() async throws {
    let account = MemoryChalkAccount()
    let a = AppModel(folder: FileManager.default.temporaryDirectory.appending(path: "chalk-nosignal-\(UUID().uuidString)"),
                     defaults: UserDefaults(suiteName: "chalk-nosignal-\(UUID().uuidString)")!, availability: { .deviceNotEligible },
                     backend: FakeBackend([], availability: .deviceNotEligible), account: account)
    // Signed in once with signal, then the signal goes.
    a.signal.forcedOffline = false
    await a.syncNow()
    #expect(a.signedIn)
    a.signal.forcedOffline = true

    a.startShop(unit: .cm, currency: "CAD")
    let t = a.makeTicket(number: a.newNumber(), garment: .trousers, label: "Navy suit", due: "2026-12-01", rush: false, customerRef: nil)
    a.saveTicket(t)
    var f = a.newFitting(t, note: "Shorten left leg 2 cm.")
    var l = Line(id: ULID.make(), part: "leg_hem", op: "shorten", side: .left, unit: "cm", basis: "unstated", status: "confirmed", origin: "manual")
    l.amount = 2
    l.nm = 20_000_000
    f.lines = [l]
    f.status = "confirmed"
    #expect(a.saveFitting(t, f))
    let confirmed = try #require(a.ticket(t.id))
    let v = try #require(a.approve(confirmed, lines: [], totals: a.totals(confirmed, subtotal: 0), agreedAt: nil))
    for state in [TicketState.inWork, .ready] { a.setState(try #require(a.ticket(t.id)), state) }
    a.pickUp(try #require(a.ticket(t.id)), paidMinor: nil, remark: nil)
    await a.syncNow()

    #expect(a.ticket(t.id)?.state == .pickedUp && a.versions(t.id).map(\.id) == [v.id] && a.fittings(t.id).count == 1)
    #expect(account.docs.isEmpty, "nothing reaches the account: \(account.docs.keys.sorted())")
    let waiting = a.unsynced.count
    #expect(waiting >= 4, "\(a.unsynced.sorted())")
    #expect(a.syncWords == T("chip.sync.waiting", ["n": "\(waiting)"]))

    a.signal.forcedOffline = false
    await a.syncNow()
    #expect(a.unsynced.isEmpty)
    #expect(account.docs.keys.contains { $0.hasSuffix("/tickets/\(t.id)") })
    #expect(account.docs.keys.contains { $0.hasSuffix("/versions/\(v.id)") })
    #expect(account.docs.keys.contains { $0.hasSuffix("/fittings/\(f.id)") })
    #expect(a.syncWords == T("chip.sync.allSaved"))
  }
}
