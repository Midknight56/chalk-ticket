import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 25.1, R-18 (spec C: "First contains no customer fields or references"): a standard backup, the customer
/// box off, holds no customerRef and no customer id, name or phone anywhere; opening it on the same device counts no
/// conflict and keeps each ticket's customer link; a customer backup keeps the link. Android BackupNoCustomersTest.
@MainActor
struct BackupNoCustomersTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-nocust-\(UUID().uuidString)")

  func walk(_ v: JSONValue, _ keys: inout [String], _ values: inout [String]) {
    switch v {
    case let .object(o): for (k, x) in o { keys.append(k); walk(x, &keys, &values) }
    case let .array(a): for x in a { walk(x, &keys, &values) }
    case let .string(s): values.append(s)
    default: break
    }
  }

  @Test func aStandardBackupHoldsNoCustomerFieldOrReference() throws {
    let app = AppModel(folder: folder, defaults: UserDefaults(suiteName: "chalk-nocust-\(UUID().uuidString)")!,
                       availability: { .deviceNotEligible }, backend: FakeBackend([], availability: .deviceNotEligible))
    app.startShop(unit: .cm, currency: "CAD")
    let c = Customer(id: ULID.make(), name: "Ana Ruiz", phone: "902 555 0142", createdAt: Dates.stamp(), updatedAt: Dates.stamp())
    #expect(app.saveCustomer(c))
    let t = app.makeTicket(number: app.newNumber(), garment: .skirt, label: "Grey skirt", due: "2026-12-01", rush: false, customerRef: c.id)
    app.saveTicket(t)
    var f = app.newFitting(t, note: "shorten hem 2 cm")
    f.status = "confirmed"
    _ = app.saveFitting(t, f)
    #expect(app.ticket(t.id)?.customerRef == c.id)

    let data = try #require(app.backupData(includeCustomers: false))
    let file = try JSONValue(data: data)
    #expect(try #require(app.guards["backup.schema.json"]).validate(file) == [])
    var keys: [String] = []
    var values: [String] = []
    walk(file, &keys, &values)
    #expect(!keys.contains("customerRef"), "a ticket in a standard backup points at a customer")
    for v in [c.id, c.name, c.phone!] { #expect(!values.contains { $0.contains(v) }, "a standard backup holds \(v)") }

    // Opening that standard backup on the same device keeps every ticket's own customer link.
    let counts = try #require(app.mergeBackup(data))
    #expect(counts.conflict == 0, "\(counts)")
    #expect(app.ticket(t.id)?.customerRef == c.id)

    // The ticked box keeps the link.
    var allKeys: [String] = []
    var ignored: [String] = []
    walk(try JSONValue(data: #require(app.backupData(includeCustomers: true))), &allKeys, &ignored)
    #expect(allKeys.contains("customerRef"))
  }
}
