import ChalkLogic
import Foundation
import HybridKit
import Testing
@testable import Chalk_Ticket

/// No scripted model outside debug screen runs: an app built with no backend gets the real one, or, with no
/// Firebase config (as in a unit test host), the no model backend. A read then ends with no lines, never made up ones.
@MainActor
struct RealModelTests {
  @Test func anAppWithNoBackendNeverGetsTheScriptedModel() async {
    let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-real-\(UUID().uuidString)")
    let defaults = UserDefaults(suiteName: "chalk-real-\(UUID().uuidString)")!
    let app = AppModel(folder: folder, defaults: defaults)
    #expect(app.backend is NoModelBackend, "the app built \(type(of: app.backend))")
    #expect(app.gateState != .ready, "a build with no model must not say the device model is ready")
    app.startShop(unit: .cm, currency: "CAD")
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-11-20", rush: false, customerRef: nil)
    app.saveTicket(t)
    let f = app.newFitting(t, note: "Take in waist 2 cm.")
    app.saveFitting(t, f)
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(app.fittings(t.id).first { $0.id == f.id }?.lines.isEmpty == true)
  }
}
