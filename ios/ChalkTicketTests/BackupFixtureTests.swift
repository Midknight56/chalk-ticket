import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 19.1, one backup file on every platform (spec 4g, shared/schemas/backup.schema.json): the iPhone opens
/// the file the web code makes (shared/fixtures/backup/web-backup.json) and the file Android makes (android-backup.json)
/// with no record skipped, and what it then saves opens again whole. Web and Android open each other's file in
/// web/tests/unit/backup-shared.test.ts and android BackupSharedTest.kt.
@MainActor
struct BackupFixtureTests {
  static let fixtures = Bundle.main.url(forResource: "shared", withExtension: nil)!.appending(path: "fixtures/backup")
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-backup-fx-\(UUID().uuidString)")

  /// A phone with no shop yet, as after a fresh install.
  func phone(_ name: String) -> AppModel {
    AppModel(folder: folder.appending(path: name), defaults: UserDefaults(suiteName: "chalk-backup-fx-\(UUID().uuidString)")!,
             availability: { .deviceNotEligible }, backend: FakeBackend([], availability: .deviceNotEligible))
  }

  func fixture(_ name: String) throws -> (data: Data, file: [String: JSONValue]) {
    let data = try Data(contentsOf: Self.fixtures.appending(path: name))
    return (data, try #require(try JSONValue(data: data).objectValue))
  }

  /// Every ticket in the file is here with its fittings and versions, and the price rows and customers came too.
  func expectHolds(_ app: AppModel, _ file: [String: JSONValue], _ what: String) throws {
    let tickets = try #require(file["tickets"]?.arrayValue)
    #expect(Set(app.tickets.map(\.id)) == Set(tickets.compactMap { $0["ticket"]?["id"]?.stringValue }), "\(what): tickets")
    for x in tickets {
      let id = try #require(x["ticket"]?["id"]?.stringValue)
      #expect(app.fittings(id).count == x["fittings"]?.arrayValue?.count, "\(what): fittings of \(id)")
      #expect(app.versions(id).count == x["versions"]?.arrayValue?.count, "\(what): versions of \(id)")
    }
    #expect(app.priceRows.count == file["priceRows"]?.arrayValue?.count, "\(what): price rows")
    #expect(app.customers.count == file["customers"]?.arrayValue?.count, "\(what): customers")
  }

  func opensWholeAndComesBack(_ name: String) throws {
    let (data, file) = try fixture(name)
    let a = phone("a")
    let schema = try #require(a.guards["backup.schema.json"])
    #expect(schema.validate(try JSONValue(data: data)) == [], "\(name) fits backup.schema.json")
    guard case let .ready(preview) = a.openBackup(data) else { Issue.record("\(name) did not open"); return }
    #expect(preview.tickets == file["tickets"]?.arrayValue?.count)
    let c = try #require(a.mergeBackup(data))
    #expect(c.invalid == 0, "\(name): no record skipped")
    #expect(c.added == file["tickets"]?.arrayValue?.count)
    try expectHolds(a, file, name)

    // Round trip: what this phone now saves fits the schema and opens whole on another phone.
    let again = try #require(a.backupData(includeCustomers: true))
    #expect(schema.validate(try JSONValue(data: again)) == [], "the iPhone file made from \(name) fits backup.schema.json")
    let b = phone("b")
    let c2 = try #require(b.mergeBackup(again))
    #expect(c2.invalid == 0, "round trip of \(name): no record skipped")
    try expectHolds(b, file, "round trip of \(name)")
  }

  @Test func theWebFileOpensWholeAndComesBack() throws { try opensWholeAndComesBack("web-backup.json") }

  @Test func theAndroidFileOpensWholeAndComesBack() throws { try opensWholeAndComesBack("android-backup.json") }
}
