import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 10.2 (kit deleteDeviceData; web wipeThisDevice, Android DeleteWipesDeviceTest): Delete my data leaves
/// nothing of the app on this iPhone. Every record, every app key (queues, payload log, ledger, "do not ask" ticks, the
/// kit's own keys) and the Firestore offline cache.
@MainActor
struct DeleteLeavesNothingTests {
  final class FakeCache: LocalCache, @unchecked Sendable {
    var cleared = 0
    func clearLocalCache() async throws { cleared += 1 }
  }

  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-delete-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-delete-\(UUID().uuidString)")!

  func appKeys() -> [String] {
    defaults.dictionaryRepresentation().keys.filter { $0.hasPrefix("chalk") || $0.hasPrefix("hybridkit.") }.sorted()
  }

  @Test func deleteMyDataLeavesNoAppKeyNoRecordAndClearsTheCache() async {
    let app = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible },
                       backend: FakeBackend([], availability: .deviceNotEligible))
    let cache = FakeCache()
    app.localCache = cache
    app.startShop(unit: .cm, currency: "CAD")
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-12-01", rush: false, customerRef: nil)
    app.saveTicket(t)
    _ = app.saveCustomer(Customer(id: ULID.make(), name: "Ana", createdAt: Dates.stamp(), updatedAt: Dates.stamp()))
    app.read.noteSent("hem 2 cm")
    // A "do not ask" tick and a receipt, kept by the kit under the app's prefix and under its own.
    UserDefaultsStore(defaults, prefix: "chalk-ticket.").set(true, for: "whatgoesup.skip.c7_copy")
    UserDefaultsStore(defaults).set(true, for: "receipt.c4_read_whole")
    #expect(!appKeys().isEmpty)
    #expect(await app.deleteMyData())
    #expect(appKeys() == [])
    #expect(app.tickets.isEmpty && app.customers.isEmpty && app.shop == nil)
    #expect(cache.cleared == 1)
    // 8.2: the counts from before the delete are gone; only delete_end waits.
    #expect(app.usage.pending == ["delete_end": 1])
  }
}

/// 10.2b: a Delete my data with no signal leaves the install id delete pending. Each start tries it again, once.
@MainActor
struct InstallDeleteRetryTests {
  final class Calls: @unchecked Sendable { var n = 0 }

  @Test func aPendingDeleteIsTriedAtStartAndANoneIsNot() async {
    let calls = Calls()
    await AppModel.retryInstallDelete(pending: true) { calls.n += 1 }
    #expect(calls.n == 1)
    await AppModel.retryInstallDelete(pending: false) { calls.n += 1 }
    #expect(calls.n == 1)
    // No signal again: it fails quietly and stays pending for the next start.
    await AppModel.retryInstallDelete(pending: true) { throw URLError(.notConnectedToInternet) }
  }
}
