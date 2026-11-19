import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 25.10, R-50 (Android: a cancel counts nothing more and shows no error; failed counts print_fail; queued
/// or done counts print_end): S10 Print with the print sheet closed by the person counts print_start only.
@MainActor @Suite(.serialized)
struct PrintCancelTests {
  /// Prints once with the print sheet answering as UIPrintInteractionController would: completed, error.
  func print(_ completed: Bool, _ error: Error?) throws -> [String: Int] {
    let page = TicketPageTests()
    let app = page.rig()
    let (t, v) = try page.approved(app)
    let real = TicketPrint.sendToPrinter
    defer { TicketPrint.sendToPrinter = real }
    TicketPrint.sendToPrinter = { _, _, done in done(PrintOutcome(completed: completed, error: error)) }
    app.printTicket(t, v, includeName: true, checked: Date())
    return app.usage.pending.filter { $0.key.hasPrefix("print_") }
  }

  @Test func aCancelledPrintCountsOnlyTheStart() throws {
    #expect(try print(false, nil) == ["print_start": 1])
  }

  @Test func aSentPageCountsTheEndAndAnErrorCountsAFail() throws {
    #expect(try print(true, nil) == ["print_start": 1, "print_end": 1])
    #expect(try print(false, URLError(.cannotConnectToHost)) == ["print_start": 1, "print_fail": 1])
  }
}
