import ChalkLogic
import Foundation
import HybridKit
import Testing
@testable import Chalk_Ticket

@MainActor
struct AppModelTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-tests-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-tests-\(UUID().uuidString)")!

  func model() -> AppModel {
    AppModel(folder: folder, defaults: defaults, availability: { .available })
  }

  @Test func firstRunMakesAShopAndIsRemembered() {
    let app = model()
    #expect(!app.firstRunDone)
    app.startShop(unit: .in, currency: "CAD")
    #expect(app.shop?.unit == "in")
    #expect(model().firstRunDone)
    #expect(model().shop?.shopId == app.shop?.shopId)
  }

  @Test func ticketsSaveAndSortByDueDate() {
    let app = model()
    app.startShop(unit: .cm, currency: "CAD")
    let late = app.makeTicket(number: "BBBB", garment: .coat, label: "late", due: "2026-12-20", rush: false, customerRef: nil)
    let soon = app.makeTicket(number: "CCCC", garment: .shirt, label: "soon", due: "2026-11-20", rush: false, customerRef: nil)
    #expect(app.saveTicket(late))
    #expect(app.saveTicket(soon))
    #expect(model().tickets.map(\.number) == ["CCCC", "BBBB"])
  }

  @Test func newNumbersAreNeverTaken() {
    let app = model()
    app.startShop(unit: .cm, currency: "CAD")
    for _ in 0..<20 {
      let n = app.newNumber()
      #expect(!app.takenNumbers.contains(n))
      app.saveTicket(app.makeTicket(number: n, garment: .other, label: "", due: "2026-11-20", rush: false, customerRef: nil))
    }
    #expect(app.takenNumbers.count == 20)
  }

  @Test func labelIsCutAtSixty() {
    let app = model()
    let t = app.makeTicket(number: "BBBB", garment: .other, label: String(repeating: "a", count: 80), due: "2026-11-20",
                           rush: false, customerRef: nil)
    #expect(t.label.count == 60)
  }

  @Test func cancelKeepsTheTicketAsCancelled() {
    let app = model()
    app.startShop(unit: .cm, currency: "CAD")
    let t = app.makeTicket(number: "BBBB", garment: .other, label: "x", due: "2026-11-20", rush: false, customerRef: nil)
    app.saveTicket(t)
    app.cancelTicket(t)
    #expect(app.ticket(t.id)?.state == .cancelled)
  }

  @Test func customersStayOutOfTheWorkspaceFile() throws {
    let app = model()
    app.startShop(unit: .cm, currency: "CAD")
    let c = Customer(id: ULID.make(), name: "Sam Okafor", phone: "902 555 0144", email: nil,
                     createdAt: Dates.stamp(), updatedAt: Dates.stamp())
    #expect(app.saveCustomer(c))
    let workspace = try String(contentsOf: folder.appending(path: "workspace.json"), encoding: .utf8)
    #expect(!workspace.contains("Sam Okafor"))
    #expect(!workspace.contains("902 555 0144"))
    #expect(model().customers.map(\.name) == ["Sam Okafor"])
    app.removeAllCustomers()
    #expect(model().customers.isEmpty)
  }

  @Test func storeFolderIsLeftOutOfBackups() throws {
    let app = model()
    app.startShop(unit: .cm, currency: "CAD")
    let values = try folder.resourceValues(forKeys: [.isExcludedFromBackupKey])
    #expect(values.isExcludedFromBackup == true)
  }

  @Test func storeRefusesARecordTheSchemaRejects() {
    let app = model()
    app.startShop(unit: .cm, currency: "CAD")
    let bad = app.makeTicket(number: "bad number", garment: .other, label: "x", due: "2026-11-20", rush: false, customerRef: nil)
    #expect(!app.saveTicket(bad))
    #expect(app.tickets.isEmpty)
  }

  @Test func theTicketCountReadsTheSharedPluralKey() {
    _ = AppModel(folder: FileManager.default.temporaryDirectory.appending(path: "chalk-count-\(UUID().uuidString)"),
                 defaults: UserDefaults(suiteName: "chalk-count-\(UUID().uuidString)")!, availability: { .deviceNotEligible })
    #expect(T("s19.tickets", ["n": "1"]) == "1 ticket")
    #expect(T("s19.tickets", ["n": "2"]) == "2 tickets")
    #expect(T("s19.tickets", ["n": "0"]) == "0 tickets")
  }
}
