import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 28.1, R-10 (spec 16.A17), as web details-after-approval.test.tsx and Android DetailsAfterApprovalTest:
/// the label, due date, garment or ticket number changed after approval. The old version keeps its snapshot, so the
/// printed page does too; the current work needs a new approval, so the ticket goes out of date with its own words.
@MainActor
struct DetailsAfterApprovalTests {
  let page = TicketPageTests()

  @Test func aNewLabelOnAnApprovedTicketNeedsANewApprovalAndTheVersionKeepsItsSnapshot() throws {
    let app = page.rig()
    let (t, v) = try page.approved(app)
    #expect(!t.stale)
    var next = t
    next.label = "Hem for the wedding"
    #expect(app.saveTicket(next))
    let now = try #require(app.ticket(t.id))
    #expect(now.label == "Hem for the wedding")
    #expect(now.stale)
    #expect(now.state == .fitted)
    let kept = try #require(app.versions(t.id).first { $0.id == v.id })
    #expect(kept.ticketSnapshot == v.ticketSnapshot && kept.ticketSnapshot.label == "Navy suit")
    let html = try #require(app.ticketHtml(now, kept, includeName: false, online: true))
    #expect(html.contains("Navy suit") && !html.contains("Hem for the wedding"))
  }

  @Test func aNewDueDateOrANewNumberInWorkNeedsANewApprovalToo() throws {
    let app = page.rig()
    let (t, _) = try page.approved(app)
    var due = t
    due.dueDate = "2026-12-24"
    app.saveTicket(due)
    #expect(app.ticket(t.id)?.stale == true)
    let app2 = page.rig()
    let (t2, _) = try page.approved(app2)
    app2.setState(t2, .inWork)
    #expect(app2.ticket(t2.id)?.stale == false)
    _ = app2.renumber(try #require(app2.ticket(t2.id)))
    #expect(app2.ticket(t2.id)?.stale == true)
    #expect(app2.ticket(t2.id)?.state == .fitted)
  }

  @Test func theSameDetailsOrADraftTicketLoseNoApproval() throws {
    let app = page.rig()
    let (t, _) = try page.approved(app)
    app.saveTicket(t)
    #expect(app.ticket(t.id)?.stale == false)
    #expect(app.ticket(t.id)?.state == .approved)
    var draft = app.makeTicket(number: app.newNumber(), garment: .jacket, label: "Grey tweed", due: "2026-12-01", rush: false, customerRef: nil)
    app.saveTicket(draft)
    draft.label = "New words"
    app.saveTicket(draft)
    #expect(app.ticket(draft.id)?.stale == false)
  }

  @Test func theTicketSaysItsDetailsChangedNotALaterFitting() throws {
    let app = page.rig()
    let (t, _) = try page.approved(app)
    #expect(!app.detailsChanged(t))
    var next = t
    next.label = "Hem for the wedding"
    app.saveTicket(next)
    #expect(app.detailsChanged(try #require(app.ticket(t.id))))
    #expect(T("s4.detailsChanged") == "The ticket details changed after approval. Approve again.")
  }
}
