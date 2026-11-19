import ChalkLogic
import Foundation

/// S4 and S9 limits (CH-IOS-GAPS 11; web data/work.ts, Android CoreActs.kt): Renumber under R17, a new fitting after
/// work starts (16.A2), a linked ticket at 20 fittings or 50 versions, and fittings this device does not hold yet.
extension AppModel {
  /// Rule R17: an open ticket made later than another open ticket with the same number.
  func needsRenumber(_ ticket: Ticket) -> Bool {
    let open = tickets.filter { TicketState.open.contains($0.state) }.sorted { ($0.createdAt, $0.id) < ($1.createdAt, $1.id) }
    var seen = Set<String>()
    for t in open {
      if seen.contains(t.number) && t.id == ticket.id { return true }
      seen.insert(t.number)
    }
    return false
  }

  /// "Renumber" (R17, 6i): a number not on any ticket here; the next version's paper carries it.
  func renumber(_ ticket: Ticket) -> Ticket? {
    var t = ticket
    t.number = newNumber()
    return saveTicket(t) ? self.ticket(t.id) : nil
  }

  /// The approved version's snapshot no longer matches the ticket's number, garment, label, due date or rush.
  func detailsChanged(_ t: Ticket) -> Bool {
    guard let id = t.currentVersionId, let s = versions(t.id).first(where: { $0.id == id })?.ticketSnapshot else { return false }
    return s.number != t.number || s.garment != t.garment.rawValue || s.label != t.label || s.dueDate != t.dueDate || s.rush != t.rush
  }

  /// R-10 (16.A17), as web work.afterDetails and Android Core.afterDetails: details changed after approval. The version
  /// keeps its snapshot; an approved ticket or one in work goes out of date and back to fitted, so the current work
  /// needs a new approval. A ready, picked up or cancelled ticket keeps its state (its work is done).
  func afterDetails(_ old: Ticket?, _ next: Ticket) -> Ticket {
    guard let old, !next.stale, old.state == .approved || old.state == .inWork, detailsChanged(next) else { return next }
    var t = next
    t.stale = true
    t.state = .fitted
    return t
  }

  /// A new fitting on a ticket in work or ready first asks "Has the earlier work changed the garment?" (16.A2).
  func asksIfWorkChanged(_ ticket: Ticket) -> Bool { ticket.state == .inWork || ticket.state == .ready }

  /// "No work done": the ticket is fitted again and its old work order goes stale.
  func reviseAfterWork(_ ticket: Ticket) -> Ticket? {
    var t = ticket
    t.state = .fitted
    t.stale = true
    return saveTicket(t) ? self.ticket(t.id) : nil
  }

  /// "Garment has changed", a full ticket, or Start another fitting: a linked ticket for the garment as it is now,
  /// with the intake fields and the customer only.
  func linkedTicket(_ old: Ticket) -> Ticket? {
    var t = makeTicket(number: newNumber(), garment: old.garment, label: old.label, due: Dates.defaultDue(), rush: false, customerRef: old.customerRef)
    t.previousTicketId = old.id
    return saveTicket(t) ? ticket(t.id) : nil
  }

  /// At 20 confirmed fittings the next fitting goes on a linked ticket (16.A2, 16.A15 S4).
  func fittingsFull(_ ticket: Ticket) -> Bool {
    fittings(ticket.id).filter { $0.status == "confirmed" }.count >= rules.limits.fittingsPerTicket
  }

  /// The ticket counts more fittings than this device holds (16.A15 S4, S6).
  func notCached(_ ticket: Ticket) -> Bool { fittings(ticket.id).count < ticket.fittingCount }

  /// Why approval stops for a limit, in one line, or nil (16.A15 S4, S9).
  func approvalLimit(_ ticket: Ticket) -> String? {
    if notCached(ticket) { return T("s4.notCached") }
    if versions(ticket.id).count >= rules.limits.versionsPerTicket { return T("s4.linkedFull") }
    return nil
  }
}
