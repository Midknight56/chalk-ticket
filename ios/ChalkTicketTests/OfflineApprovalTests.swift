import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 15, the offline approval line (spec 16.A9 step 7, web offline-approval.test.tsx, Android
/// OfflineApprovalTest): an approval made with no signal is remembered on this device, and its paper says
/// s10.offlineApproval until the version has reached the account.
@MainActor
struct OfflineApprovalTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-offline-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-offline-\(UUID().uuidString)")!

  func approved(online: Bool, account: MemoryChalkAccount? = nil) -> (AppModel, Ticket, Version) {
    let a = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible },
                     backend: FakeBackend([], availability: .deviceNotEligible), account: account)
    a.signal.forcedOffline = !online
    a.startShop(unit: .cm, currency: "CAD")
    let t = a.makeTicket(number: "K7M2", garment: .trousers, label: "", due: "2026-11-24", rush: false, customerRef: nil)
    a.saveTicket(t)
    var f = a.newFitting(a.ticket(t.id)!, note: "Shorten left leg 2 cm.")
    f.status = "confirmed"
    a.saveFitting(a.ticket(t.id)!, f)
    let v = a.approve(a.ticket(t.id)!, lines: [], totals: a.totals(a.ticket(t.id)!, subtotal: 0), agreedAt: nil)!
    return (a, a.ticket(t.id)!, v)
  }

  @Test func anApprovalWithNoSignalShowsTheLine() {
    let (a, t, v) = approved(online: false)
    #expect(a.approvedOffline(t.id, v.id))
  }

  @Test func anApprovalWithSignalDoesNot() {
    let (a, t, v) = approved(online: true)
    #expect(!a.approvedOffline(t.id, v.id))
  }

  @Test func theLineGoesOnceTheVersionReachedTheAccount() async {
    let acc = MemoryChalkAccount()
    let (a, t, v) = approved(online: false, account: acc)
    #expect(a.approvedOffline(t.id, v.id))
    a.signal.forcedOffline = false
    await a.syncNow()
    #expect(!a.unsynced.contains("version/\(t.id)/\(v.id)"))
    #expect(!a.approvedOffline(t.id, v.id))
  }

  @Test func theLineSurvivesARestart() {
    let (_, t, v) = approved(online: false)
    let again = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible },
                         backend: FakeBackend([], availability: .deviceNotEligible))
    #expect(again.approvedOffline(t.id, v.id))
  }
}
