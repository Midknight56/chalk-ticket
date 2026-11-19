import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 26.3, R-17 (Android CopyRemarkPrivacyTest): the customer copy (C7) request holds only the code built
/// sentences. A ticket for a named customer, with a number, prices and a remark that names a person: no name, remark,
/// number or price is in any C7 request; the sentences are.
@MainActor
struct CopyRemarkPrivacyTests {
  @Test func theCopyRequestHoldsOnlyTheCodeBuiltSentences() async throws {
    let (app, fake) = CopyUsageTests().rig(device: false)
    let c = Customer(id: ULID.make(), name: "Marisol Quintero", phone: "902 555 0142", createdAt: Dates.stamp(), updatedAt: Dates.stamp())
    #expect(app.saveCustomer(c))
    let t = app.makeTicket(number: "Q7X4", garment: .trousers, label: "Navy suit", due: "2026-12-01", rush: false, customerRef: c.id)
    app.saveTicket(t)
    var f = app.newFitting(t, note: "Shorten left leg 2 cm. Take in waist 1 cm.")
    var hem = Line(id: ULID.make(), part: "leg_hem", op: "shorten", side: .left, unit: "cm", basis: "unstated", status: "confirmed", origin: "manual")
    hem.amount = 2
    hem.nm = 20_000_000
    var waist = Line(id: ULID.make(), part: "waist", op: "take_in", side: .none, unit: "cm", basis: "unstated", status: "confirmed", origin: "manual")
    waist.amount = 1
    waist.nm = 10_000_000
    var note = Line(id: ULID.make(), part: "other", op: "other", side: .none, unit: "none", basis: "unstated", status: "confirmed", origin: "manual")
    note.remark = "Call Dorotea Vance before pickup"
    f.lines = [hem, waist, note]
    f.status = "confirmed"
    #expect(app.saveFitting(t, f))
    let ticket = try #require(app.ticket(t.id))
    let lines = app.versionLines(ticket, app.currentState(t.id).lines) { _ in (minor: 4375, rowId: nil) }
    let v = try #require(app.approve(ticket, lines: lines, totals: app.totals(ticket, subtotal: 4375 * lines.count), agreedAt: nil))

    let (_, sentences) = app.copyLines(try #require(app.ticket(t.id)), v)
    #expect(sentences.count == 2, "\(sentences)")
    fake.push(.answer(CopyUsageTests.say(CopyUsageTests.es(sentences)), source: .inCloud))
    _ = await CopyUsageTests().make(app, sentences)
    #expect(!fake.requests.isEmpty)
    for r in fake.requests {
      for s in sentences { #expect(r.prompt.contains(s)) }
      for secret in ["Marisol", "Quintero", "555 0142", "Dorotea", "Vance", "Call ", "Q7X4", "43.75", "4375", "87.50", "131.25"] {
        #expect(!r.prompt.contains(secret), "the copy request holds \(secret)")
      }
    }
  }
}
