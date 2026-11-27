import ChalkLogic
import Foundation
import HybridKitTesting
import XCTest
@testable import Chalk_Ticket

final class PhoneReplayBankTests: XCTestCase {
  @MainActor
  func testReplaysRecordedDeviceAnswers() async throws {
    let shared = try XCTUnwrap(Bundle.main.url(forResource: "shared", withExtension: nil))
    let fixture = shared.appending(path: "fixtures/phone-replay-bank.json")
    let data: Data
    do {
      data = try Data(contentsOf: fixture)
    } catch let error as CocoaError where error.code == .fileReadNoSuchFile {
      throw XCTSkip("The shared phone replay bank is absent")
    }
    let entries = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [[String: Any]])
    XCTAssertFalse(entries.isEmpty)
    for entry in entries {
      let id = try XCTUnwrap(entry["id"] as? String)
      do {
        try await replay(entry, id: id)
      } catch {
        XCTFail("\(id): \(error)")
      }
    }
  }

  @MainActor
  private func replay(_ entry: [String: Any], id: String) async throws {
    let name = "chalk-phone-replay-\(UUID().uuidString)"
    let folder = FileManager.default.temporaryDirectory.appending(path: name)
    let defaults = try XCTUnwrap(UserDefaults(suiteName: name))
    defer {
      defaults.removePersistentDomain(forName: name)
      try? FileManager.default.removeItem(at: folder)
    }
    let replies = try XCTUnwrap(entry["raw"] as? [Any])
    let fake = FakeBackend([], availability: .available)
    for reply in replies {
      let text: String
      if let recordedText = reply as? String {
        text = recordedText
      } else {
        let data = try JSONSerialization.data(withJSONObject: reply)
        text = String(decoding: data, as: UTF8.self)
      }
      fake.push(.answer(text, source: .onDevice))
    }
    let app = AppModel(folder: folder, defaults: defaults, availability: { .available }, backend: fake)
    let unit = try XCTUnwrap((entry["unit"] as? String).flatMap(ChalkLogic.Unit.init(rawValue:)))
    XCTAssertTrue(app.startShop(unit: unit, currency: "USD"), id)
    let shop = try XCTUnwrap(app.shop)
    var localShop = shop
    localShop.deviceOnly = true
    app.saveShop(localShop)
    await app.refreshGate()

    let garment = try XCTUnwrap((entry["garment"] as? String).flatMap(Garment.init(rawValue:)))
    let ticket = app.makeTicket(number: app.newNumber(), garment: garment, label: "", due: "2026-11-20",
                                rush: false, customerRef: nil)
    XCTAssertTrue(app.saveTicket(ticket), id)

    let shown = try XCTUnwrap(entry["shown"] as? [String: [String: Any]])
    let expected = try XCTUnwrap(shown["web"])
    XCTAssertEqual(NSDictionary(dictionary: expected), NSDictionary(dictionary: try XCTUnwrap(shown["android"])), id)
    let actual: [String: Any]
    switch entry["read"] as? String {
    case "c1_read":
      actual = try await replayNote(entry, app: app, ticket: ticket)
    case "c7_copy":
      actual = try await replayCopy(entry, app: app, ticket: ticket)
    default:
      XCTFail("\(id): unknown read feature")
      return
    }
    for field in Set(expected.keys).union(actual.keys).sorted() {
      XCTAssertEqual(actual[field] as? NSObject, expected[field] as? NSObject, "\(id), \(field)")
    }
    // The emoji quote now grounds on the first answer, so no repair call is needed.
    let expectedCalls = id == "s3-note-emoji" ? 1 : replies.count
    XCTAssertEqual(fake.requests.map(\.route), Array(repeating: .device, count: expectedCalls), id)
  }

  @MainActor
  private func replayNote(_ entry: [String: Any], app: AppModel, ticket: Ticket) async throws -> [String: Any] {
    let input = try XCTUnwrap(entry["input"] as? String)
    let draft = app.newFitting(ticket, note: input)
    XCTAssertTrue(app.saveFitting(ticket, draft))
    app.read.start(ticket.id, draft.id)
    await app.read.wait(draft.id)
    let fitting = try XCTUnwrap(app.fittings(ticket.id).first { $0.id == draft.id })

    let lines = try fitting.lines.map { line in
      let data = try JSONEncoder().encode(line)
      var json = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
      json.removeValue(forKey: "id")
      json.removeValue(forKey: "sourceClauseIds")
      return json
    }
    let dropped = try JSONSerialization.jsonObject(with: JSONEncoder().encode(fitting.dropped ?? []))
    let readBy = fitting.readBy ?? "none"
    let message = app.read.errors[draft.id].map { T($0) }
      ?? (lines.isEmpty && !["none", "manual"].contains(readBy) ? T("s6.empty") : "")
    return ["lines": lines, "dropped": dropped, "readBy": readBy, "message": message]
  }

  @MainActor
  private func replayCopy(_ entry: [String: Any], app: AppModel, ticket: Ticket) async throws -> [String: Any] {
    var fitting = app.newFitting(ticket, note: "")
    let specs = try XCTUnwrap(entry["lines"] as? [[String: String]])
    for spec in specs {
      let unit = spec["unit"] ?? "none"
      var line = Line(id: ULID.make(), part: try XCTUnwrap(spec["part"]), op: try XCTUnwrap(spec["op"]),
                      side: try XCTUnwrap(spec["side"].flatMap(Side.init(rawValue:))), unit: unit,
                      basis: spec["basis"] ?? "unstated", status: "confirmed")
      if let text = spec["amount"] {
        let units = Units(app.rules)
        let lengthUnit = try XCTUnwrap(ChalkLogic.Unit(rawValue: unit))
        if case .ok(let amount) = units.parseAmountField(text) {
          line.amount = amount.value
          line.inputText = text
          line.nm = Units.nmOf(amount, lengthUnit).nm
        } else {
          XCTFail("Invalid copy amount: \(text)")
        }
      }
      fitting.lines.append(line)
    }
    XCTAssertTrue(app.confirmFitting(ticket, fitting))
    let language = try XCTUnwrap((entry["language"] as? String).flatMap(CopyLang.init(rawValue:)))
    let (_, source) = app.copyLines(ticket, nil)
    let result = await app.copy.makeCopy(source, language)
    if case .ok(let sentences, device: true) = result {
      return ["source": source, "sentences": sentences]
    }
    return ["source": source, "sentences": String(describing: result)]
  }
}
