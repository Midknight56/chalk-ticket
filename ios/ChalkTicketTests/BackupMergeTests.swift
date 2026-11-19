import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 24.3, T-26 backup (spec 4g): a file that is not a Chalk Ticket backup says so on S15; a newer ticket in
/// the file replaces the one here; a version is never replaced, whatever its time. Web backup-merge.test.tsx, Android
/// BackupMergeTest and BackupRefusalTest.
@MainActor
struct BackupMergeTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-merge-\(UUID().uuidString)")

  func rig(_ name: String = "a") -> AppModel {
    let app = AppModel(folder: folder.appending(path: name), defaults: UserDefaults(suiteName: "chalk-merge-\(UUID().uuidString)")!,
                       availability: { .deviceNotEligible }, backend: FakeBackend([], availability: .deviceNotEligible))
    app.startShop(unit: .cm, currency: "CAD")
    return app
  }

  /// One ticket with a confirmed fitting and one approved version.
  func approved(_ app: AppModel) throws -> (Ticket, Version) {
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "Navy suit", due: "2026-12-01", rush: false, customerRef: nil)
    app.saveTicket(t)
    var f = app.newFitting(t, note: "shorten hem 2 cm")
    f.status = "confirmed"
    _ = app.saveFitting(t, f)
    let v = try #require(app.approve(app.ticket(t.id)!, lines: [], totals: app.totals(app.ticket(t.id)!, subtotal: 0), agreedAt: nil))
    return (app.ticket(t.id)!, v)
  }

  /// The backup with its one ticket entry changed by `edit`.
  func edited(_ app: AppModel, _ edit: (inout [String: JSONValue]) -> Void) throws -> Data {
    let file = try #require(app.backupData(includeCustomers: false))
    var o = try #require(try JSONValue(data: file).objectValue)
    var entry = try #require(o["tickets"]?.arrayValue?.first?.objectValue)
    edit(&entry)
    o["tickets"] = .array([.object(entry)])
    return Data(JSONValue.object(o).serialized().utf8)
  }

  @Test func aFileThatIsNotOursSaysSoOnS15() throws {
    let app = rig()
    let other = Data("{\"app\":\"other\",\"schemaVersion\":1,\"tickets\":[]}".utf8)
    let file = try #require(app.backupData(includeCustomers: false))
    var o = try #require(try JSONValue(data: file).objectValue)
    o["schemaVersion"] = .number(2)
    let newer = Data(JSONValue.object(o).serialized().utf8)
    for data in [other, newer, Data("not json".utf8)] {
      let r = app.openBackup(data)
      #expect(r == .notOurs)
      #expect(r.refusalKey.map { T($0) } == "This is not a Chalk Ticket backup.")
    }
    #expect(BackupOpen.tooBig.refusalKey == "s15.backupTooBig")
    #expect(BackupOpen.ready(BackupPreview(tickets: 1, newerHere: 0)).refusalKey == nil)
  }

  @Test func aNewerTicketInTheFileReplacesTheOneHere() throws {
    let app = rig()
    let (t, _) = try approved(app)
    let data = try edited(app) { entry in
      var ticket = entry["ticket"]!.objectValue!
      ticket["label"] = .string("From the file")
      ticket["updatedAt"] = .string("2999-01-01T00:00:00Z")
      entry["ticket"] = .object(ticket)
    }
    #expect(app.mergeBackup(data) == MergeCounts(added: 1, same: 0, conflict: 0, invalid: 0))
    #expect(app.ticket(t.id)?.label == "From the file")
  }

  @Test func anOlderTicketInTheFileWithAnyOtherTimeNeverWins() throws {
    let app = rig()
    let (t, _) = try approved(app)
    let data = try edited(app) { entry in
      var ticket = entry["ticket"]!.objectValue!
      ticket["label"] = .string("From the file")
      ticket["updatedAt"] = .string("2000-01-01T00:00:00Z")
      entry["ticket"] = .object(ticket)
    }
    #expect(app.mergeBackup(data) == MergeCounts(added: 0, same: 0, conflict: 1, invalid: 0))
    #expect(app.ticket(t.id)?.label == "Navy suit")
  }

  @Test func aVersionIsNeverReplacedWhateverItsTime() throws {
    let app = rig()
    let (t, v) = try approved(app)
    let data = try edited(app) { entry in
      var version = entry["versions"]!.arrayValue!.first!.objectValue!
      version["remarks"] = .array([.string("From the file")])
      version["approvedAt"] = .string("2999-01-01T00:00:00Z")
      entry["versions"] = .array([.object(version)])
    }
    let c = try #require(app.mergeBackup(data))
    #expect(c.invalid == 0)
    #expect(app.versions(t.id).map(\.id) == [v.id])
    #expect(app.versions(t.id).first?.remarks == v.remarks)
  }
}
