import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 21.3 (spec C lines 1201 and 1260, web and Android c1_read): the small read is hybrid. When the device
/// model cannot answer (busy, full, too long, missing), the chunk goes to the same cloud chain as the whole read, after
/// the What goes up sheet. A device refusal (guardrail) never goes to the cloud, and Device model only never does.
@MainActor
struct SmallReadCloudTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-c1cloud-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-c1cloud-\(UUID().uuidString)")!
  static let note = "Take in waist 2 cm."
  static let waist: [String: Any] = ["part": "waist", "op": "take_in", "side": "none", "amount": 2, "unit": "cm", "basis": "unstated", "quote": "Take in waist 2 cm"]

  func rig() -> (AppModel, FakeBackend, Ticket, Fitting) {
    let fake = FakeBackend([], availability: .available)
    let app = AppModel(folder: folder, defaults: defaults, availability: { .available }, backend: fake)
    app.remote.set(KitConfig.cloudEnabledKey, "true")
    app.config.markFetched()
    app.startShop(unit: .cm, currency: "CAD")
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-11-20", rush: false, customerRef: nil)
    app.saveTicket(t)
    let f = app.newFitting(t, note: Self.note)
    app.saveFitting(t, f)
    return (app, fake, t, f)
  }

  func answerSheet(_ app: AppModel, _ d: WhatGoesUp.Decision) async {
    for _ in 0..<200 {
      if let ask = app.read.ask { ask.answer(d); return }
      try? await Task.sleep(for: .milliseconds(10))
    }
    Issue.record("the What goes up sheet never showed")
  }

  func cloud(_ fake: FakeBackend) -> Int { fake.requests.filter { $0.route != .device }.count }

  @Test func aBusyDeviceSendsTheChunkToTheCloudAfterTheSheet() async {
    let (app, fake, t, f) = rig()
    fake.push(.fail(.deviceBusy))
    fake.push(.answer(ReadServiceTests.wire([Self.waist]), source: .inCloud, model: "m"))
    app.read.start(t.id, f.id)
    await answerSheet(app, .send)
    await app.read.wait(f.id)
    #expect(cloud(fake) == 1)
    let saved = app.fittings(t.id).first { $0.id == f.id }!
    #expect(saved.lines.count == 1 && saved.readBy == "cloud")
  }

  @Test func notThisTimeSendsNothing() async {
    let (app, fake, t, f) = rig()
    fake.push(.fail(.deviceBusy))
    app.read.start(t.id, f.id)
    await answerSheet(app, .notNow)
    await app.read.wait(f.id)
    #expect(cloud(fake) == 0)
  }

  @Test func aDeviceRefusalNeverGoesToTheCloud() async {
    let (app, fake, t, f) = rig()
    fake.push(.fail(.guardrail))
    fake.push(.fail(.guardrail))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(cloud(fake) == 0 && app.read.ask == nil)
    #expect(app.read.errors[f.id] != nil)
  }

  @Test func deviceModelOnlyNeverGoesToTheCloud() async {
    let (app, fake, t, f) = rig()
    if var shop = app.shop {
      shop.deviceOnly = true
      app.saveShop(shop)
    }
    fake.push(.fail(.deviceBusy))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(cloud(fake) == 0 && app.read.ask == nil)
  }
}
