import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// An account in memory whose signed in user can change, as a second person signing in on the same phone.
nonisolated final class SwitchingAccount: ChalkAccount, @unchecked Sendable {
  private let lock = NSLock()
  private var uidValue: String
  private var pathsValue: [String] = []
  var uid: String {
    get { lock.withLock { uidValue } }
    set { lock.withLock { uidValue = newValue } }
  }
  var paths: [String] { lock.withLock { pathsValue } }

  init(_ uid: String) { uidValue = uid }

  func signIn() async -> String? { uid }
  func write(_ path: String, _ data: JSONValue) async -> Bool { lock.withLock { pathsValue.append(path) }; return true }
  func delete(_ path: String) async -> Bool { true }
  func listIds(_ collection: String) async -> [String]? { [] }
  func deleteUser() async -> Bool { true }
}

/// CH-IOS-GAPS 25.3, R-23 (another user signs in on the same phone; Android OwnerSwitchTest): after sign out and a
/// different uid, no shop, ticket, draft, waiting record or customer of the first user shows and nothing is written
/// under the new uid; the first uid back brings all of it, and its waiting ticket goes to its own account.
@MainActor
struct OwnerSwitchTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-owner-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-owner-\(UUID().uuidString)")!

  @Test func aSecondUserSeesNothingOfTheFirstAndTheFirstGetsItAllBack() async throws {
    let account = SwitchingAccount("uid-a")
    let app = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible },
                       backend: FakeBackend([], availability: .deviceNotEligible), account: account)
    app.signal.forcedOffline = false
    app.startShop(unit: .cm, currency: "CAD")
    let c = Customer(id: ULID.make(), name: "Ana Ruiz", createdAt: Dates.stamp(), updatedAt: Dates.stamp())
    #expect(app.saveCustomer(c))
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "Navy", due: "2026-12-01", rush: false, customerRef: c.id)
    app.saveTicket(t)
    let draft = app.newFitting(t, note: "Take in waist 2 cm.")
    app.saveFitting(t, draft)
    await app.syncNow()
    // Each save started its own sync too: let them finish before the signal goes.
    try? await Task.sleep(for: .milliseconds(300))
    await app.syncNow()
    #expect(account.paths.contains("shops/uid-a/tickets/\(t.id)"))
    // A ticket made with no signal waits to go up, and a read waits for signal.
    app.signal.forcedOffline = true
    let waiting = app.makeTicket(number: app.newNumber(), garment: .skirt, label: "Grey", due: "2026-12-02", rush: false, customerRef: nil)
    app.saveTicket(waiting)
    app.read.queue(t.id, draft.id)
    #expect(app.unsynced.contains("ticket/\(waiting.id)") && !app.read.queued.isEmpty)

    // The first user signs out; a different user signs in.
    await app.signOut()
    account.uid = "uid-b"
    app.signal.forcedOffline = false
    let before = account.paths.count
    await app.syncNow()
    #expect(app.shop == nil && app.tickets.isEmpty && app.customers.isEmpty)
    #expect(app.fittings(t.id).isEmpty && app.unsynced.isEmpty && app.read.queued.isEmpty)
    #expect(!account.paths.dropFirst(before).contains { $0.hasPrefix("shops/uid-b") }, "\(account.paths.dropFirst(before))")

    // The first user comes back: everything returns, and the waiting ticket goes to its own account.
    account.uid = "uid-a"
    await app.syncNow()
    #expect(app.shop != nil && Set(app.tickets.map(\.id)) == [t.id, waiting.id])
    #expect(app.customers.map(\.id) == [c.id] && app.fittings(t.id).map(\.id) == [draft.id])
    #expect(app.read.queued.contains { $0.count >= 2 && $0[1] == draft.id })
    #expect(account.paths.contains("shops/uid-a/tickets/\(waiting.id)"), "\(account.paths)")
    #expect(!account.paths.contains { $0.hasPrefix("shops/uid-b") })
    #expect(app.unsynced.isEmpty)
  }
}
