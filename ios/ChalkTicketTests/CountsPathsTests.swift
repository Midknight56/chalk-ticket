import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 8.3 (web events-paths.test.ts, Android EventsPathsTest.kt): every usage count name in events.json has
/// a test here that drives its act and checks the count. The guard fails on a name with no such check.
@MainActor
struct CountsPathsTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-counts-\(UUID().uuidString)")

  /// Names with no act on the iPhone yet, each with its reason.
  static let notOnIPhone: [String: String] = [
    "link_start": "no Link Google on the iPhone yet (CH-IOS-GAPS 8.1)",
    "link_end": "no Link Google on the iPhone yet (CH-IOS-GAPS 8.1)",
    "link_fail": "no Link Google on the iPhone yet (CH-IOS-GAPS 8.1)",
    "model_get_start": "the device model is Apple's; the app never downloads one (CH-IOS-GAPS 5.11)",
    "model_get_end": "the device model is Apple's; the app never downloads one (CH-IOS-GAPS 5.11)",
    "model_get_fail": "the device model is Apple's; the app never downloads one (CH-IOS-GAPS 5.11)",
  ]

  @Test func everyCountNameHasATestThatChecksIt() throws {
    let here = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
    let shared = here.deletingLastPathComponent().deletingLastPathComponent().appending(path: "shared/rules/events.json")
    let names = try #require(try JSONSerialization.jsonObject(with: Data(contentsOf: shared)) as? [String: Any]).keys.filter { !$0.hasPrefix("$") }
    #expect(names.count > 40)
    let tests = try FileManager.default.contentsOfDirectory(at: here, includingPropertiesForKeys: nil)
      .filter { $0.pathExtension == "swift" }.map { try String(contentsOf: $0, encoding: .utf8) }.joined()
    for name in names.sorted() where Self.notOnIPhone[name] == nil {
      #expect(tests.contains("pending[\"\(name)\"]"), "\(name) has no test that checks its count")
    }
  }

  func app(shop: Bool = true) -> AppModel {
    let a = AppModel(folder: folder, defaults: UserDefaults(suiteName: "chalk-counts-\(UUID().uuidString)")!, availability: { .available },
                     backend: FakeBackend([], availability: .available))
    if shop { a.startShop(unit: .cm, currency: "CAD") }
    return a
  }

  func ticket(_ a: AppModel) -> Ticket {
    let t = a.makeTicket(number: a.newNumber(), garment: .trousers, label: "", due: "2026-12-01", rush: false, customerRef: nil)
    a.saveTicket(t)
    return t
  }

  @Test func theTourCountsItsStartAndEnd() {
    let a = app(shop: false)
    a.tourShown()
    a.finishTour(unit: .cm, currency: "CAD")
    #expect(a.usage.pending["tour_start"] == 1 && a.usage.pending["tour_end"] == 1 && a.shop != nil)
  }

  @Test func aNewTicketCountsItsStartAndEnd() {
    let a = app()
    a.newTicketShown()
    #expect(a.saveNewTicket(a.makeTicket(number: a.newNumber(), garment: .skirt, label: "", due: "2026-12-01", rush: false, customerRef: nil)))
    #expect(a.usage.pending["ticket_new_start"] == 1 && a.usage.pending["ticket_new_end"] == 1)
  }

  @Test func readConfirmApproveAndPickUpAreCounted() async throws {
    let a = app()
    let fake = try #require(a.backend as? FakeBackend)
    let t = ticket(a)
    let f = a.newFitting(t, note: "Take in waist 2 cm.")
    a.saveFitting(t, f)
    fake.push(.answer(ReadServiceTests.wire([ReadServiceTests.waist]), source: .onDevice))
    a.read.start(t.id, f.id)
    await a.read.wait(f.id)
    #expect(a.usage.pending["note_read_start"] == 1 && a.usage.pending["note_read_end"] == 1)
    let read = try #require(a.fittings(t.id).first { $0.id == f.id })
    #expect(a.confirmLines(a.ticket(t.id)!, read))
    #expect(a.usage.pending["lines_confirm_start"] == 1 && a.usage.pending["lines_confirm_end"] == 1)
    let now = try #require(a.ticket(t.id))
    let lines = a.versionLines(now, a.currentState(t.id).lines) { _ in (0, nil) }
    #expect(a.approveCounted(now, lines: lines, totals: a.totals(now, subtotal: 0), agreedAt: nil) != nil)
    #expect(a.usage.pending["approve_start"] == 1 && a.usage.pending["approve_end"] == 1)
    a.pickUp(a.ticket(t.id)!, paidMinor: nil, remark: nil)
    #expect(a.usage.pending["pickup_start"] == 1 && a.usage.pending["pickup_end"] == 1)
    #expect(a.ticket(t.id)?.state == .pickedUp)
  }

  @Test func anApprovalWithNoConfirmedFittingFails() {
    let a = app()
    let t = ticket(a)
    #expect(a.approveCounted(t, lines: [], totals: a.totals(t, subtotal: 0), agreedAt: nil) == nil)
    #expect(a.usage.pending["approve_fail"] == 1 && a.usage.pending["approve_end"] == nil)
  }

  @Test func printAndPinsAreCounted() {
    let a = app()
    a.printStarted()
    a.printDone(.printed)
    a.printDone(.failed)
    a.pinShown()
    a.pinAnswered()
    #expect(a.usage.pending["print_start"] == 1 && a.usage.pending["print_end"] == 1 && a.usage.pending["print_fail"] == 1)
    #expect(a.usage.pending["pin_shown"] == 1 && a.usage.pending["pin_answered"] == 1)
  }

  @Test func theDeviceOnlySwitchCountsOnAndOff() {
    let a = app()
    var s = a.shop!
    s.deviceOnly = true
    a.saveShop(s)
    s.deviceOnly = false
    a.saveShop(s)
    #expect(a.usage.pending["private_on"] == 1 && a.usage.pending["private_off"] == 1)
  }
}
