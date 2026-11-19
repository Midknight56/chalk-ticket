import ChalkLogic
import Foundation

/// The acts the screens count (spec 4h), in one place so a test drives each one (CH-IOS-GAPS 8.3). Each counts its
/// start, then its end or fail, the way web and Android do.
extension AppModel {
  /// S1: the tour shows.
  func tourShown() { usage.count("tour_start") }

  /// S1 Start: the shop opens and the tour ends.
  func finishTour(unit: ChalkLogic.Unit, currency: String) {
    startShop(unit: unit, currency: currency)
    usage.count("tour_end")
  }

  /// S3 opens for a new ticket.
  func newTicketShown() { usage.count("ticket_new_start") }

  /// S3 Save on a new ticket.
  @discardableResult
  func saveNewTicket(_ ticket: Ticket) -> Bool {
    guard saveTicket(ticket) else { return false }
    usage.count("ticket_new_end")
    return true
  }

  /// S6 Confirm lines, then the second reader.
  func confirmLines(_ ticket: Ticket, _ fitting: Fitting) -> Bool {
    usage.count("lines_confirm_start")
    guard confirmAndCheck(ticket, fitting) else { return false }
    usage.count("lines_confirm_end")
    return true
  }

  /// S9 Approve.
  func approveCounted(_ ticket: Ticket, lines: [VersionLine], totals: Totals, agreedAt: String?) -> Version? {
    usage.count("approve_start")
    guard let v = approve(ticket, lines: lines, totals: totals, agreedAt: agreedAt) else {
      usage.count("approve_fail")
      return nil
    }
    usage.count("approve_end")
    return v
  }

  /// S9 Hold to approve: one version per press id, however often the press fires (T-48).
  func approveOnce(press: String, _ ticket: Ticket, lines: [VersionLine], totals: Totals, agreedAt: String?) -> Version? {
    if let id = pressVersions[press], let v = versions(ticket.id).first(where: { $0.id == id }) { return v }
    let v = approveCounted(ticket, lines: lines, totals: totals, agreedAt: agreedAt)
    if let v { pressVersions[press] = v.id }
    return v
  }

  /// S10 Picked up.
  func pickUp(_ ticket: Ticket, paidMinor: Int?, remark: String?) {
    usage.count("pickup_start")
    setState(ticket, .pickedUp, paidMinor: paidMinor, remark: remark)
    usage.count("pickup_end")
  }

  /// S10 and S18 Print: start, then end when the print sheet sent or queued the page, or fail. A cancel counts nothing
  /// more (R-50).
  func printStarted() { usage.count("print_start") }
  func printDone(_ outcome: PrintOutcome) {
    switch outcome {
    case .printed: usage.count("print_end")
    case .failed: usage.count("print_fail")
    case .cancelled: break
    }
  }

  /// S6: a pin shows the first time, and the tailor answers one.
  func pinShown() { usage.count("pin_shown") }
  func pinAnswered() { usage.count("pin_answered") }
}
