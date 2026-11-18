import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 21.4 (spec C line 4053, web sync.ts busy, Android StorageFullTest aBusyAccountSaysSoAndKeepsTheRecordWaiting):
/// a service quota refusal keeps the record waiting on the device, shows err.serviceQuota with Save a backup file above
/// every screen, and clears once a write goes through. The sync chip stays short.
@MainActor
struct SyncBusyTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-busy-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-busy-\(UUID().uuidString)")!

  func app(_ account: MemoryChalkAccount) -> AppModel {
    let a = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible },
                     backend: FakeBackend([], availability: .deviceNotEligible), account: account)
    a.signal.forcedOffline = false
    return a
  }

  @Test func aBusyAccountSaysSoAndKeepsTheRecordWaiting() async {
    let account = MemoryChalkAccount()
    account.quotaBusy = true
    let a = app(account)
    a.startShop(unit: .cm, currency: "USD")
    await a.syncNow()
    #expect(a.syncBusy)
    #expect(a.unsynced.contains { $0.hasPrefix("shop/") })
    #expect(account.docs.isEmpty)
    #expect(a.syncWords == T("chip.sync.notYet"))
    account.quotaBusy = false
    await a.syncNow()
    #expect(!a.syncBusy)
    #expect(!a.unsynced.contains { $0.hasPrefix("shop/") })
    #expect(a.syncWords == T("chip.sync.allSaved"))
  }

  @Test func aLostConnectionIsNotBusy() async {
    let account = MemoryChalkAccount()
    account.failWrites = true
    let a = app(account)
    a.startShop(unit: .cm, currency: "USD")
    await a.syncNow()
    #expect(!a.syncBusy)
    #expect(a.unsynced.contains { $0.hasPrefix("shop/") })
  }
}
