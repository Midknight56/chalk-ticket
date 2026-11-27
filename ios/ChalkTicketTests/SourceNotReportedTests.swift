import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 27.1, R40 (web source-not-reported.test.tsx, Android SourceNotReportedTest): a read answer with no
/// reported side saves its lines with origin unknown and the fitting with readBy unknown when it is the only side; the
/// chip says "Source not reported", never cloud or device. A row that web or Android wrote with unknown reads here.
@MainActor
struct SourceNotReportedTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-unknown-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-unknown-\(UUID().uuidString)")!

  @Test func aBackupRowWithUnknownFromWebOrAndroidReads() throws {
    let merge = BackupMergeTests()
    let from = merge.rig("from")
    _ = try merge.approved(from)
    let data = try merge.edited(from) { entry in
      var f = entry["fittings"]!.arrayValue!.first!.objectValue!
      f["readBy"] = .string("unknown")
      entry["fittings"] = .array([.object(f)])
    }
    let to = merge.rig("to")
    let c = try #require(to.mergeBackup(data))
    #expect(c.invalid == 0)
    let t = try #require(to.tickets.first)
    #expect(to.fittings(t.id).first?.readBy == "unknown")
  }

  @Test func aLineWrittenWithOriginUnknownDecodes() throws {
    let wire = #"{"id":"l1","part":"waist","side":"none","op":"take_in","unit":"cm","basis":"unstated","status":"proposed","origin":"unknown"}"#
    let line = try JSONDecoder().decode(Line.self, from: Data(wire.utf8))
    #expect(line.origin == "unknown")
    #expect(SourceChip.side(origin: line.origin) == .unknown)
  }

  @Test func theChipSaysSourceNotReported() {
    #expect(SourceChip.text(.unknown) == "Source not reported")
    #expect(SourceChip.side(origin: "cloud") == .cloud && SourceChip.side(origin: "device") == .device)
    #expect(SourceChip.side(origin: nil) == .hand)
  }

  @Test func readByIsUnknownOnlyWhenItIsTheOnlySide() {
    #expect(ModelRead.readBy(["unknown"]) == "unknown")
    #expect(ModelRead.readBy(["unknown", "device"]) == "mixed")
    #expect(ModelRead.readBy(["cloud"]) == "cloud")
    #expect(ReadService.side(.inCloud, false) == "unknown")
    #expect(ReadService.side(.inCloud, true) == "cloud")
  }

  @Test func aCloudReadWithNoReportedSideSavesUnknown() async {
    let fake = FakeBackend([], availability: .deviceNotEligible)
    let app = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible }, backend: fake)
    app.remote.set(KitConfig.cloudEnabledKey, "true")
    app.config.markFetched()
    app.startShop(unit: .cm, currency: "CAD")
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-11-20", rush: false, customerRef: nil)
    app.saveTicket(t)
    let f = app.newFitting(t, note: "Take in waist 2 cm.")
    app.saveFitting(t, f)
    // No modelVersion in the reply: the kit says cloud with sourceReported false.
    fake.push(.answer(ReadServiceTests.wire([ReadServiceTests.waist]), source: .inCloud, model: ""))
    app.read.start(t.id, f.id)
    for _ in 0..<200 {
      if let ask = app.read.ask { ask.answer(.send); break }
      try? await Task.sleep(for: .milliseconds(10))
    }
    await app.read.wait(f.id)
    let saved = app.fittings(t.id).first { $0.id == f.id }!
    #expect(saved.lines.count == 1)
    #expect(saved.lines.map(\.origin) == ["unknown"])
    #expect(saved.readBy == "unknown")
    #expect(app.read.cloudModels(f.id).isEmpty)
  }
}
