import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// Customers stay on the device (web accountShop.ts localTree). A note typed for a saved customer names them and
/// gives their phone: the cloud read and the second reader send neither, and the sheet shows what is sent.
/// The customer copy has its own test (CopyRemarkPrivacyTests).
@MainActor
struct CustomerStaysOnDeviceTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-customer-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-customer-\(UUID().uuidString)")!
  static let note = "Marisol Quintero: take in waist 2 cm. Shorten left leg 3 cm. Call 902 555 0142."
  static let secrets = ["Marisol", "Quintero", "555 0142", "5550142"]

  func rig() -> (AppModel, FakeBackend, Ticket, Fitting) {
    let fake = FakeBackend([], availability: .deviceNotEligible)
    let app = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible }, backend: fake)
    app.remote.set(KitConfig.cloudEnabledKey, "true")
    app.config.markFetched()
    app.startShop(unit: .cm, currency: "CAD")
    let c = Customer(id: ULID.make(), name: "Marisol Quintero", phone: "902 555 0142", createdAt: Dates.stamp(), updatedAt: Dates.stamp())
    #expect(app.saveCustomer(c))
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-11-20", rush: false, customerRef: c.id)
    app.saveTicket(t)
    let f = app.newFitting(t, note: Self.note)
    app.saveFitting(t, f)
    return (app, fake, t, f)
  }

  func holdsNoSecret(_ text: String?, _ what: String) {
    #expect(text?.isEmpty == false, "\(what) is empty")
    for secret in Self.secrets { #expect(text?.contains(secret) != true, "\(what) holds \(secret)") }
  }

  func answer(_ ask: () -> Ask?) async {
    for _ in 0..<200 {
      if let a = ask() { a.answer(.send); return }
      try? await Task.sleep(for: .milliseconds(10))
    }
    Issue.record("the What goes up sheet never showed")
  }

  @Test func theCloudReadAndTheSecondReaderSendNoCustomerNameOrPhone() async throws {
    let (app, fake, t, f) = rig()
    fake.push(.answer(ReadServiceTests.wire([ReadServiceTests.waist, ReadServiceTests.leg]), source: .inCloud, model: "m"))
    app.read.start(t.id, f.id)
    await answer { app.read.ask }
    await app.read.wait(f.id)
    let read = try #require(app.fittings(t.id).first { $0.id == f.id })
    #expect(read.readBy == "cloud")
    holdsNoSecret(app.read.lastPayload, "the read sheet")
    for r in fake.requests { holdsNoSecret(r.prompt, "a read request") }
    let reads = fake.requests.count
    #expect(reads > 0)

    #expect(app.confirmFitting(try #require(app.ticket(t.id)), read))
    fake.push(.answer(ReadServiceTests.wire([ReadServiceTests.waist, ReadServiceTests.leg]), source: .inCloud, model: "m2"))
    app.second.start(t.id, f.id)
    await answer { app.second.ask }
    await app.second.wait(f.id)
    #expect(fake.requests.count > reads)
    for r in fake.requests.dropFirst(reads) { holdsNoSecret(r.prompt, "a second reader request") }
  }
}
