import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 11 (web s4-limits.test.tsx, Android S4LimitsTest.kt): Renumber under R17, the "has the work changed the
/// garment" answers, a linked ticket at 20 fittings and at 50 versions, and the not saved on this device block.
@MainActor
struct S4LimitsTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-s4-\(UUID().uuidString)")

  func app() -> AppModel {
    let a = AppModel(folder: folder, defaults: UserDefaults(suiteName: "chalk-s4-\(UUID().uuidString)")!, availability: { .deviceNotEligible },
                     backend: FakeBackend([], availability: .deviceNotEligible))
    a.startShop(unit: .cm, currency: "CAD")
    return a
  }

  func ticket(_ a: AppModel, number: String? = nil, created: String? = nil, customer: String? = nil) -> Ticket {
    var t = a.makeTicket(number: number ?? a.newNumber(), garment: .trousers, label: "Navy suit", due: "2026-12-01", rush: false, customerRef: customer)
    if let created { t.createdAt = created }
    #expect(a.saveTicket(t))
    return a.ticket(t.id)!
  }

  func confirmed(_ a: AppModel, _ t: Ticket) {
    var f = a.newFitting(t, note: "hem 2 cm")
    f.status = "confirmed"
    #expect(a.saveFitting(a.ticket(t.id)!, f))
  }

  /// 11.1, R17: only the later of two open tickets with one number offers Renumber; it draws a free number.
  @Test func onlyTheLaterOfTwoOpenTicketsWithOneNumberRenumbers() throws {
    let a = app()
    let first = ticket(a, number: "0412", created: "2026-11-01T10:00:00Z")
    let later = ticket(a, number: "0412", created: "2026-11-02T10:00:00Z")
    #expect(!a.needsRenumber(first) && a.needsRenumber(later))
    let renumbered = try #require(a.renumber(later))
    #expect(renumbered.number != "0412" && !a.needsRenumber(renumbered) && !a.needsRenumber(a.ticket(first.id)!))
    // A closed ticket with the number does not count.
    var closed = ticket(a, number: "0500", created: "2026-11-01T10:00:00Z")
    closed.state = .pickedUp
    a.saveTicket(closed)
    #expect(!a.needsRenumber(ticket(a, number: "0500", created: "2026-11-03T10:00:00Z")))
  }

  /// 11.2, 16.A2: a new fitting on a ticket in work or ready asks first. "No work done" fits it again and marks it
  /// stale; "Garment has changed" starts a linked ticket with the intake fields and customer only.
  @Test func aNewFittingAfterWorkAsksAndEachAnswerDoesItsThing() throws {
    let a = app()
    var t = ticket(a, customer: ULID.make())
    confirmed(a, t)
    #expect(!a.asksIfWorkChanged(a.ticket(t.id)!))
    t = a.ticket(t.id)!
    t.state = .inWork
    a.saveTicket(t)
    #expect(a.asksIfWorkChanged(a.ticket(t.id)!))
    let revised = try #require(a.reviseAfterWork(a.ticket(t.id)!))
    #expect(revised.state == .fitted && revised.stale)
    let linked = try #require(a.linkedTicket(a.ticket(t.id)!))
    #expect(linked.previousTicketId == t.id && linked.garment == t.garment && linked.label == t.label && linked.customerRef == t.customerRef)
    #expect(linked.state == .draft && a.fittings(linked.id).isEmpty && linked.number != t.number)
  }

  /// 11.3: at 20 confirmed fittings the next one goes on a linked ticket.
  @Test func twentyConfirmedFittingsAreFull() {
    let a = app()
    let t = ticket(a)
    for _ in 0..<19 { confirmed(a, t) }
    #expect(!a.fittingsFull(a.ticket(t.id)!))
    confirmed(a, t)
    #expect(a.fittingsFull(a.ticket(t.id)!))
  }

  /// 11.4 and 11.5: at 50 versions, or with fittings this device does not hold, approval stops with its words.
  @Test func fiftyVersionsOrAFittingNotHereStopApproval() throws {
    let a = app()
    var t = ticket(a)
    confirmed(a, t)
    #expect(a.approvalLimit(a.ticket(t.id)!) == nil)
    t = a.ticket(t.id)!
    // The ticket summary counts one fitting more than this device holds.
    t.fittingCount = a.fittings(t.id).count + 1
    try a.workspace.put([("ticket", t.id, t)])
    a.reload()
    #expect(a.approvalLimit(a.ticket(t.id)!) == T("s4.notCached"))
    t.fittingCount = a.fittings(t.id).count
    try a.workspace.put([("ticket", t.id, t)])
    a.reload()
    for _ in 0..<50 { _ = a.approve(a.ticket(t.id)!, lines: [], totals: a.totals(a.ticket(t.id)!, subtotal: 0), agreedAt: nil) }
    #expect(a.versions(t.id).count == 50)
    #expect(a.approvalLimit(a.ticket(t.id)!) == T("s4.linkedFull"))
  }
}
