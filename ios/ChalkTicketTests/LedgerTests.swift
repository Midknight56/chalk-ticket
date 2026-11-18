import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 5.6, S14 Ledger (Android ScreensMore.kt LedgerScreen): per feature counts on this device, in the cloud and
/// waiting; the waiting reads with Run now and Remove; the last 20 calls; the bytes sent. The counts are kept on the
/// device, so they survive a restart, and Delete my data clears them.
@MainActor
struct LedgerTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-ledger-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-ledger-\(UUID().uuidString)")!

  func rig(device: Bool) -> (AppModel, FakeBackend, Ticket, Fitting) {
    let fake = FakeBackend([], availability: device ? .available : .deviceNotEligible)
    let app = AppModel(folder: folder, defaults: defaults, availability: { device ? .available : .deviceNotEligible }, backend: fake)
    app.remote.set(KitConfig.cloudEnabledKey, "true")
    app.config.markFetched()
    app.startShop(unit: .cm, currency: "CAD")
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-11-20", rush: false, customerRef: nil)
    app.saveTicket(t)
    let f = app.newFitting(t, note: "Take in waist 2 cm.")
    app.saveFitting(t, f)
    return (app, fake, t, f)
  }

  @Test func aDeviceReadCountsOnThisDeviceAndIsKeptAcrossARestart() async {
    let (app, fake, t, f) = rig(device: true)
    fake.push(.answer(ReadServiceTests.wire([ReadServiceTests.waist]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    let page = await app.ledgerPage()
    #expect(page.rows.map(\.feature) == ["read", "second", "prices", "copy"])
    #expect(page.rows.first { $0.feature == "read" }?.device == 1)
    #expect(page.last.count == 1 && page.last.first?.feature == "read")
    let again = AppModel(folder: folder, defaults: defaults, availability: { .available }, backend: FakeBackend([]))
    #expect(await again.ledgerPage().rows.first { $0.feature == "read" }?.device == 1)
  }

  @Test func aQueuedReadIsWaitingAndRemoveTakesItOut() async {
    let (app, _, t, f) = rig(device: false)
    app.read.queue(t.id, f.id)
    var page = await app.ledgerPage()
    #expect(page.rows.first { $0.feature == "read" }?.waiting == 1)
    #expect(page.waiting.map(\.fittingId) == [f.id])
    app.read.removeQueued(f.id)
    page = await app.ledgerPage()
    #expect(page.rows.first { $0.feature == "read" }?.waiting == 0)
    #expect(page.empty)
  }

  @Test func deleteMyDataClearsTheLedger() async {
    let (app, fake, t, f) = rig(device: true)
    fake.push(.answer(ReadServiceTests.wire([ReadServiceTests.waist]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(await app.deleteMyData())
    #expect(await app.ledgerPage().last.isEmpty)
  }
}
