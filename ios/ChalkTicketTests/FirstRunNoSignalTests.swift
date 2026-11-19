import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// An account that cannot sign in yet (no signal at first run): no user id, and every write is noted.
nonisolated final class NoUidAccount: ChalkAccount, @unchecked Sendable {
  private let lock = NSLock()
  private var pathsValue: [String] = []
  var paths: [String] { lock.withLock { pathsValue } }

  func signIn() async -> String? { nil }
  func write(_ path: String, _ data: JSONValue) async -> Bool { lock.withLock { pathsValue.append(path) }; return true }
  func delete(_ path: String) async -> Bool { lock.withLock { pathsValue.append(path) }; return true }
  func listIds(_ collection: String) async -> [String]? { [] }
  func deleteUser() async -> Bool { true }
}

/// CH-IOS-GAPS 26.4, R-19 (Android FirstRunNoSignalTest): a first run with no signal and no sign in. A ticket made and
/// approved, then a sync: nothing is written, no path holds an invented id, and every record waits.
@MainActor
struct FirstRunNoSignalTests {
  @Test func aFirstRunWithNoUserIdWritesNothingAndWaits() async throws {
    let account = NoUidAccount()
    let page = TicketPageTests()
    let app = AppModel(folder: page.folder, defaults: UserDefaults(suiteName: "chalk-firstrun-\(UUID().uuidString)")!,
                       availability: { .deviceNotEligible }, backend: FakeBackend([], availability: .deviceNotEligible), account: account)
    app.signal.forcedOffline = true
    app.startShop(unit: .cm, currency: "CAD")
    let (t, v) = try page.approved(app)
    await app.syncNow()
    // The signal comes back but the sign in still gives no id.
    app.signal.forcedOffline = false
    await app.syncNow()
    #expect(account.paths.isEmpty, "\(account.paths)")
    #expect(!app.signedIn)
    #expect(app.unsynced.contains("ticket/\(t.id)") && app.unsynced.contains("version/\(t.id)/\(v.id)"), "\(app.unsynced.sorted())")
    #expect(app.defaults.string(forKey: AppModel.ownerKey) == nil, "no owner id is made up")
  }
}
