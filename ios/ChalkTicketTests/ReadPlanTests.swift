import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 28.4, T-22 (spec C 5c, web read.ts and Android Core.kt runRead follow planRead): with the device model
/// ready, "Not this time" makes that read ONLY_ON_DEVICE. The chunk the device could not read gets no line, the rest of
/// the read goes on, on the device, and nothing goes up. The next read asks again.
@MainActor
struct ReadPlanTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-plan-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-plan-\(UUID().uuidString)")!
  /// Two small chunks: the first two sentences, then the waist.
  static let note = "Hem looks fine. Pockets fine. Take in waist 2 cm."
  static let waist = SmallReadCloudTests.waist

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

  func answerSheet(_ app: AppModel, _ d: WhatGoesUp.Decision) async -> Bool {
    for _ in 0..<200 {
      if let ask = app.read.ask { ask.answer(d); return true }
      try? await Task.sleep(for: .milliseconds(10))
    }
    return false
  }

  @Test func theNoteHasTwoSmallChunks() {
    let (app, _, _, _) = rig()
    #expect(Chunker(app.rules).smallChunks(Self.note).count == 2)
  }

  @Test func notThisTimeKeepsThatReadOnTheDevice() async {
    let (app, fake, t, f) = rig()
    #expect(app.read.plan(.ready, .notNow).mode == .onlyOnDevice)
    fake.push(.fail(.deviceBusy))
    fake.push(.answer(ReadServiceTests.wire([Self.waist]), source: .onDevice))
    app.read.start(t.id, f.id)
    #expect(await answerSheet(app, .notNow))
    await app.read.wait(f.id)
    #expect(fake.requests.count == 2)
    #expect(fake.requests.allSatisfy { $0.route == .device })
    let saved = app.fittings(t.id).first { $0.id == f.id }!
    #expect(saved.lines.map(\.quote) == ["Take in waist 2 cm"])
    #expect(app.read.errors[f.id] == nil)
    #expect(app.shop?.deviceOnly == false)
  }

  @Test func theNextReadAsksAgain() async {
    let (app, fake, t, f) = rig()
    fake.push(.fail(.deviceBusy))
    fake.push(.fail(.deviceBusy))
    app.read.start(t.id, f.id)
    #expect(await answerSheet(app, .notNow))
    await app.read.wait(f.id)
    let g = app.newFitting(t, note: "Take in waist 2 cm.")
    app.saveFitting(t, g)
    fake.push(.fail(.deviceBusy))
    fake.push(.answer(ReadServiceTests.wire([Self.waist]), source: .inCloud, model: "m"))
    app.read.start(t.id, g.id)
    #expect(await answerSheet(app, .send))
    await app.read.wait(g.id)
    #expect(fake.requests.last?.route != .device)
    #expect(app.fittings(t.id).first { $0.id == g.id }?.lines.count == 1)
  }
}
