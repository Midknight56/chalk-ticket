import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 21.1 and 21.2 (spec line 4034 and 16.A15, Android StorageFullTest, web storage-full.test.tsx): a local
/// save that fails is never silent. err.notSaved shows above every screen until a save works. A full device keeps the
/// edit in memory and shows err.storage with Save a backup file.
@MainActor
struct SaveFailureTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-savefail-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-savefail-\(UUID().uuidString)")!

  func rig() -> (AppModel, Ticket) {
    let a = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible },
                     backend: FakeBackend([], availability: .deviceNotEligible))
    a.startShop(unit: .cm, currency: "CAD")
    let t = a.makeTicket(number: "K7M2", garment: .trousers, label: "Navy", due: "2026-11-24", rush: false, customerRef: nil)
    a.saveTicket(t)
    return (a, a.ticket(t.id)!)
  }

  @Test func aFailedSaveShowsUntilASaveWorks() {
    let (a, t) = rig()
    #expect(a.saveError == nil)
    a.workspace.writeData = { _, _ in throw CocoaError(.fileWriteNoPermission) }
    var changed = t
    changed.label = "Grey"
    a.saveTicket(changed)
    #expect(a.saveError != nil)
    #expect(a.ticket(t.id)?.label == "Navy")
    a.workspace.writeData = LocalStore.diskWrite
    a.saveTicket(changed)
    #expect(a.saveError == nil)
    #expect(a.ticket(t.id)?.label == "Grey")
  }

  @Test func aFullDeviceKeepsTheEditAndSaysSo() {
    let (a, t) = rig()
    a.workspace.writeData = { _, _ in throw CocoaError(.fileWriteOutOfSpace) }
    var changed = t
    changed.label = "Grey"
    a.saveTicket(changed)
    #expect(a.storageFull)
    #expect(a.saveError == nil)
    #expect(a.ticket(t.id)?.label == "Grey")
  }

  @Test func aCustomerSaveFailureShowsToo() {
    let (a, _) = rig()
    a.customerStore.writeData = { _, _ in throw CocoaError(.fileWriteNoPermission) }
    #expect(!a.saveCustomer(Customer(id: ULID.make(), name: "Ana", createdAt: Dates.stamp(), updatedAt: Dates.stamp())))
    #expect(a.saveError != nil)
  }
}
