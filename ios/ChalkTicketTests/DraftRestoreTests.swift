import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 25.2, R-20 (spec C: "Kill after S5 says saved; restart. Masked local draft restored exactly."): the note
/// holds the customer's name, a phone number, accents, a fraction, a line break and two spaces. After S5's draft save, a
/// new model over the same store holds the masked draft, every character the same, with no name or number; S5 shows
/// that text (it loads noteText as it is). Android DraftRestoreTest.
@MainActor
struct DraftRestoreTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-draft-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-draft-\(UUID().uuidString)")!

  func model() -> AppModel {
    AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible }, backend: FakeBackend([], availability: .deviceNotEligible))
  }

  @Test func afterTheDraftSaveARestartBringsBackTheMaskedDraftExactly() throws {
    let app = model()
    app.startShop(unit: .cm, currency: "CAD")
    let c = Customer(id: ULID.make(), name: "Ana Ruiz", createdAt: Dates.stamp(), updatedAt: Dates.stamp())
    #expect(app.saveCustomer(c))
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-12-01", rush: false, customerRef: c.id)
    app.saveTicket(t)
    let typed = "Ana Ruiz, call 902 555 0142.\nTake in waist ½ in  café hem, left sleeve 1.5 cm."
    let f = try #require(app.saveNoteDraft(t, nil, typed))

    // The process dies: a new model over the same saved store.
    let again = model()
    let restored = try #require(again.fittings(t.id).first { $0.id == f.id }?.noteText)
    let masked = "[customer] [customer], call [phone].\nTake in waist ½ in  café hem, left sleeve 1.5 cm."
    #expect(Array(restored.unicodeScalars) == Array(masked.unicodeScalars), "\(restored)")
    #expect(!restored.contains("Ana") && !restored.contains("Ruiz") && !restored.contains("0142"))
    // A second save of the same draft keeps it masked.
    let f2 = try #require(again.saveNoteDraft(again.ticket(t.id)!, again.fittings(t.id).first { $0.id == f.id }, typed))
    #expect(f2.noteText == masked)
  }
}
