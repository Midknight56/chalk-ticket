import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 5.8 and 5.9, S15 Data and What goes up (spec 4g, web data/backup.ts, Android CoreActs.kt backup):
/// the backup file fits backup.schema.json and holds customers only when asked; Merge adds by id, keeps the later
/// record, never replaces a version and counts what it skipped; Clear this device empties the device copy; the last
/// thing sent is kept with its time. Counted: backup_save_* and backup_open_*.
@MainActor
struct BackupTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-backup-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-backup-\(UUID().uuidString)")!

  func rig(_ name: String = "a") -> AppModel {
    let app = AppModel(folder: folder.appending(path: name), defaults: UserDefaults(suiteName: "chalk-backup-\(UUID().uuidString)")!,
                       availability: { .deviceNotEligible }, backend: FakeBackend([], availability: .deviceNotEligible))
    app.startShop(unit: .cm, currency: "CAD")
    return app
  }

  /// One ticket with a confirmed fitting, an approved version and one price row.
  func filled(_ app: AppModel) -> Ticket {
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "Navy suit", due: "2026-12-01", rush: false, customerRef: nil)
    app.saveTicket(t)
    var f = app.newFitting(t, note: "shorten hem 2 cm")
    f.status = "confirmed"
    _ = app.saveFitting(t, f)
    _ = app.savePriceRow(PriceRow(id: ULID.make(), label: "Hem", garment: "trousers", part: "leg_hem", op: "shorten", priceMinor: 1500,
                                  currency: "CAD", chargeScope: "each_side", origin: "manual"))
    _ = app.saveCustomer(Customer(id: ULID.make(), name: "Ana", createdAt: Dates.stamp(), updatedAt: Dates.stamp()))
    return t
  }

  @Test func theFileFitsTheSchemaAndHoldsCustomersOnlyWhenAsked() throws {
    let app = rig()
    _ = filled(app)
    let without = try #require(app.backupData(includeCustomers: false))
    let with = try #require(app.backupData(includeCustomers: true))
    let schema = try #require(app.guards["backup.schema.json"])
    for data in [without, with] { #expect(schema.validate(try JSONValue(data: data)) == []) }
    let a = try #require(try JSONValue(data: without).objectValue)
    let b = try #require(try JSONValue(data: with).objectValue)
    #expect(a["customers"]?.arrayValue?.count == 0 && a["includesCustomers"] == .bool(false))
    #expect(b["customers"]?.arrayValue?.count == 1 && b["includesCustomers"] == .bool(true))
    #expect(a["tickets"]?.arrayValue?.first?.objectValue?["fittings"]?.arrayValue?.count == 1)
  }

  @Test func savingIsCounted() {
    let app = rig()
    #expect(app.saveBackup(includeCustomers: false) { _ in })
    #expect(!app.saveBackup(includeCustomers: false) { _ in throw CocoaError(.fileWriteNoPermission) })
    #expect(app.usage.pending["backup_save_start"] == 2 && app.usage.pending["backup_save_end"] == 1 && app.usage.pending["backup_save_fail"] == 1)
  }

  @Test func mergeIntoAnotherDeviceAddsEverything() throws {
    let from = rig("from")
    let t = filled(from)
    let data = try #require(from.backupData(includeCustomers: true))
    let to = rig("to")
    guard case let .ready(preview) = to.openBackup(data) else { Issue.record("not ready"); return }
    #expect(preview.tickets == 1 && preview.newerHere == 0)
    let c = try #require(to.mergeBackup(data))
    #expect(c == MergeCounts(added: 1, same: 0, conflict: 0, invalid: 0))
    #expect(to.tickets.map(\.id) == [t.id])
    #expect(to.fittings(t.id).count == 1 && to.priceRows.count == 1 && to.customers.count == 1)
    #expect(to.usage.pending["backup_open_start"] == 1 && to.usage.pending["backup_open_end"] == 1)
    // The same file again changes nothing.
    #expect(to.mergeBackup(data) == MergeCounts(added: 0, same: 1, conflict: 0, invalid: 0))
  }

  @Test func aNewerTicketHereStaysAndCountsAsConflicting() throws {
    let app = rig()
    var t = filled(app)
    // The file's copy is older (stamps count whole seconds, so the test sets the time).
    let first = try #require(app.backupData(includeCustomers: false))
    var o = try #require(try JSONValue(data: first).objectValue)
    var entry = try #require(o["tickets"]?.arrayValue?.first?.objectValue)
    var ticket = try #require(entry["ticket"]?.objectValue)
    ticket["updatedAt"] = .string("2000-01-01T00:00:00Z")
    entry["ticket"] = .object(ticket)
    o["tickets"] = .array([.object(entry)])
    let data = Data(JSONValue.object(o).serialized().utf8)
    t.label = "Changed here"
    app.saveTicket(t)
    guard case let .ready(preview) = app.openBackup(data) else { Issue.record("not ready"); return }
    #expect(preview.newerHere == 1)
    #expect(app.mergeBackup(data) == MergeCounts(added: 0, same: 0, conflict: 1, invalid: 0))
    #expect(app.ticket(t.id)?.label == "Changed here")
  }

  @Test func aBadRecordIsSkippedAndCounted() throws {
    let from = rig("from")
    _ = filled(from)
    var o = try #require(try JSONValue(data: from.backupData(includeCustomers: false)!).objectValue)
    var rows = o["priceRows"]?.arrayValue ?? []
    rows.append(.object(["id": .string("x")]))
    o["priceRows"] = .array(rows)
    let to = rig("to")
    let c = try #require(to.mergeBackup(Data(JSONValue.object(o).serialized().utf8)))
    #expect(c.invalid == 1 && c.added == 1)
    #expect(to.priceRows.count == 1)
  }

  @Test func aFileThatIsNotABackupMergesNothing() {
    let app = rig()
    #expect(app.openBackup(Data("{\"app\":\"other\"}".utf8)) == .mismatch)
    #expect(app.openBackup(Data("not json".utf8)) == .mismatch)
    #expect(app.openBackup(Data(count: 50 * 1024 * 1024 + 1)) == .tooBig)
    #expect(app.usage.pending["backup_open_start"] == 3 && app.usage.pending["backup_open_fail"] == 3)
    #expect(app.mergeBackup(Data("not json".utf8)) == nil)
  }

  @Test func clearThisDeviceEmptiesTheDeviceCopy() {
    let app = rig()
    _ = filled(app)
    app.read.noteSent("a payload")
    #expect(app.clearAsk)
    app.clearDevice()
    #expect(app.shop == nil && app.tickets.isEmpty && app.customers.isEmpty && app.priceRows.isEmpty)
    #expect(app.read.lastSent == nil && !app.firstRunDone)
    #expect(!app.clearAsk)
  }

  @Test func theLastThingSentIsKeptWithItsTime() {
    let folder = folder.appending(path: "keep")
    let defaults = UserDefaults(suiteName: "chalk-backup-\(UUID().uuidString)")!
    let app = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible }, backend: FakeBackend([], availability: .deviceNotEligible))
    #expect(app.read.lastSent == nil)
    app.read.noteSent("hem 2 cm")
    let again = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible }, backend: FakeBackend([], availability: .deviceNotEligible))
    #expect(again.read.lastSent?.text == "hem 2 cm")
    #expect(again.read.lastSent?.at.isEmpty == false)
  }
}
