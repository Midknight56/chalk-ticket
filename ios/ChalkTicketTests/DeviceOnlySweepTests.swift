import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// T-37 (spec 9b), Device model only through every flow: read, read again, read with no signal, confirm and the second
/// reader, customer copy and the price list import. No call can reach the cloud, the What goes up sheet never shows,
/// no cloud job is saved, and the second reader says off. Web device-only-sweep.test.ts, Android DeviceOnlySweepTest.
@MainActor
struct DeviceOnlySweepTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-sweep-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-sweep-\(UUID().uuidString)")!
  static let note = "Take in waist 2 cm."

  @Test func deviceModelOnlySendsNothingAsksNothingAndSavesNoCloudJob() async {
    let fake = FakeBackend([], availability: .available)
    let app = AppModel(folder: folder, defaults: defaults, availability: { .available }, backend: fake)
    app.remote.set(KitConfig.cloudEnabledKey, "true")
    app.remote.set("second_reader_enabled", "true")
    app.config.markFetched()
    app.startShop(unit: .cm, currency: "CAD")
    var shop = app.shop!
    shop.deviceOnly = true
    shop.secondReader = true
    app.saveShop(shop)
    // Any sheet that shows is counted and answered Not now, so a wrong flow fails here and does not hang.
    var sheets = 0
    let watching = Task { @MainActor in
      while !Task.isCancelled {
        if let ask = app.asks.pending.first {
          sheets += 1
          ask.answer(.notNow)
        }
        try? await Task.sleep(for: .milliseconds(5))
      }
    }
    defer { watching.cancel() }
    let lines = ReadServiceTests.wire([ReadServiceTests.waist])

    // Read, then read again.
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-11-20", rush: false, customerRef: nil)
    app.saveTicket(t)
    let f = app.newFitting(t, note: Self.note)
    app.saveFitting(t, f)
    fake.push(.answer(lines, source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    fake.push(.answer(lines, source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(app.fittings(t.id).first { $0.id == f.id }?.lines.count == 1)

    // A read with no signal: the device model still reads.
    app.signal.forcedOffline = true
    let t2 = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-11-21", rush: false, customerRef: nil)
    app.saveTicket(t2)
    let f2 = app.newFitting(t2, note: Self.note)
    app.saveFitting(t2, f2)
    fake.push(.answer(lines, source: .onDevice))
    app.read.start(t2.id, f2.id)
    await app.read.wait(f2.id)
    #expect(app.fittings(t2.id).first { $0.id == f2.id }?.lines.isEmpty == false)
    app.signal.forcedOffline = false

    // Confirm: the second reader would run here.
    let read = app.fittings(t.id).first { $0.id == f.id }!
    #expect(app.confirmFitting(app.ticket(t.id)!, read))
    app.second.start(t.id, f.id)
    await app.second.wait(f.id)

    // Customer copy, on the device.
    fake.push(.answer(CopyUsageTests.say(["Ajustar la cintura 2 cm."]), source: .onDevice))
    _ = await app.copy.makeCopy(["Take in the waist by 2 cm."], .es)

    // The price list import, as S13's Paste would ask it.
    fake.push(.answer("{\"rows\": [{\"label\": \"Hem trousers\", \"garment\": \"trousers\", \"part\": \"leg_hem\", \"op\": \"shorten\", \"price\": 15, \"quote\": \"Hem trousers $15\"}]}", source: .inCloud))
    let prices = await app.prices.importList("Hem trousers $15")
    try? await Task.sleep(for: .milliseconds(100))

    #expect(fake.requests.filter { $0.route != .device }.map(\.route) == [])
    #expect(sheets == 0 && app.usage.pending["preview_shown"] == nil)
    #expect(app.read.queued.isEmpty && app.second.queued.isEmpty && app.prices.queued.isEmpty)
    #expect(defaults.object(forKey: PriceService.queueKey) == nil)
    #expect(prices == .notSent)
    let second = app.fittings(t.id).first { $0.id == f.id }?.secondReader?.status
    #expect(second == "off")
    #expect(T("s9.sr.off") == "Second reader is off")
  }
}
