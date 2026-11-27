import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// C7 customer copy on the kit's scripted model (the cases of web/tests/unit/copy.test.ts), the usage counts
/// (web/src/data/usage.ts, PRIVACY.md) and Delete my data.
@MainActor
struct CopyUsageTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-copy-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-copy-\(UUID().uuidString)")!

  func rig(device: Bool, cloud: Bool = true) -> (AppModel, FakeBackend) {
    let fake = FakeBackend([], availability: device ? .available : .deviceNotEligible)
    let app = AppModel(folder: folder, defaults: defaults, availability: { device ? .available : .deviceNotEligible }, backend: fake)
    if cloud {
      app.remote.set(KitConfig.cloudEnabledKey, "true")
      app.config.markFetched()
    }
    app.startShop(unit: .cm, currency: "CAD")
    return (app, fake)
  }

  static let en = (1...8).map { "Shorten the left leg hem by \($0) cm." }
  static func es(_ xs: [String]) -> [String] { xs.map { $0.replacingOccurrences(of: "Shorten the left leg hem by", with: "Acortar el bajo izquierdo") } }
  static func say(_ xs: [String]) -> String { String(decoding: try! JSONSerialization.data(withJSONObject: ["sentences": xs]), as: UTF8.self) }

  /// Makes a copy, saying Send on every What goes up sheet.
  func make(_ app: AppModel, _ sentences: [String], _ lang: CopyLang = .es) async -> CopyResult {
    let answering = Task { @MainActor in
      while !Task.isCancelled {
        app.copy.ask?.answer(.send)
        try? await Task.sleep(for: .milliseconds(5))
      }
    }
    defer { answering.cancel() }
    return await app.copy.makeCopy(sentences, lang)
  }

  // MARK: C7

  @Test func numbersTheSentencesAndNamesTheLanguage() {
    let (app, _) = rig(device: false)
    let p = app.copy.prompt(["A 2 cm.", "B $5."], .es)
    #expect(p.contains("Translate each sentence into Spanish."))
    #expect(p.contains("1. A 2 cm.\n2. B $5."))
  }

  @Test func sevenSentencesMakeTwoCloudCallsOfSixAndOne() async {
    let (app, fake) = rig(device: false)
    let seven = Array(Self.en.prefix(7))
    fake.push(.answer(Self.say(Self.es(Array(seven.prefix(6)))), source: .inCloud), .answer(Self.say(Self.es([seven[6]])), source: .inCloud))
    let r = await make(app, seven)
    #expect(fake.requests.count == 2)
    #expect(fake.requests.allSatisfy { !$0.route.startsOnDevice })
    #expect(fake.requests[0].prompt.contains("6. Shorten the left leg hem by 6 cm."))
    #expect(!fake.requests[0].prompt.contains("7. "))
    #expect(fake.requests[1].prompt.contains("1. Shorten the left leg hem by 7 cm."))
    #expect(r == .ok(Self.es(seven), device: false))
  }

  @Test func theWhatGoesUpSheetComesBeforeEachCloudCall() async {
    let (app, fake) = rig(device: false)
    fake.push(.answer(Self.say(["Raccourcir l'ourlet gauche de 1 cm."]), source: .inCloud))
    let run = Task { await app.copy.makeCopy([Self.en[0]], .fr) }
    for _ in 0..<200 where app.copy.ask == nil { try? await Task.sleep(for: .milliseconds(5)) }
    #expect(fake.requests.isEmpty)
    #expect(app.copy.ask?.text.contains("Translate each sentence into French.") == true)
    app.copy.ask?.answer(.send)
    _ = await run.value
    #expect(fake.requests.count == 1)
  }

  @Test func aCloudQuotaFallsToTheDeviceOneSentenceACall() async {
    let (app, fake) = rig(device: true)
    let two = Array(Self.en.prefix(2))
    fake.push(.http(429, "Resource exhausted"), .answer(Self.say(Self.es([two[0]])), source: .onDevice),
              .answer(Self.say(Self.es([two[1]])), source: .onDevice))
    let r = await make(app, two)
    #expect(fake.requests.map(\.route.startsOnDevice) == [false, true, true])
    #expect(fake.requests[1].deviceAnswerTokens == CopyService.deviceAnswerTokens)
    #expect(r == .ok(Self.es(two), device: true))
  }

  @Test func aChangedNumberIsRetriedOnceThenTheEnglishCopyStays() async {
    let (app, fake) = rig(device: false)
    let six = Array(Self.en.prefix(6))
    let bad = Self.say(Self.es(six).map { $0.replacingOccurrences(of: "1 cm", with: "9 cm") })
    fake.push(.answer(bad, source: .inCloud), .answer(bad, source: .inCloud))
    let r = await make(app, six)
    #expect(r == .failed)
    #expect(fake.requests.count == 2)
  }

  @Test func deviceModelOnlyAsksTheDeviceOneSentenceACallAndNoSheet() async {
    let (app, fake) = rig(device: true)
    app.shop?.deviceOnly = true
    app.saveShop(app.shop!)
    let two = Array(Self.en.prefix(2))
    fake.push(.answer(Self.say(Self.es([two[0]])), source: .onDevice), .answer(Self.say(Self.es([two[1]])), source: .onDevice))
    let r = await app.copy.makeCopy(two, .es)
    #expect(fake.requests.map(\.route.startsOnDevice) == [true, true])
    #expect(r == .ok(Self.es(two), device: true))
  }

  @Test func aQuotaWithNoDeviceModelNeedsSignalAndCountsTheFail() async {
    let (app, fake) = rig(device: false)
    fake.push(.http(429, "quota"), .http(429, "quota"))
    let r = await make(app, Array(Self.en.prefix(2)))
    #expect(r == .needsSignal)
    #expect(app.usage.pending["copy_start"] == 1 && app.usage.pending["copy_fail"] == 1 && app.usage.pending["copy_end"] == nil)
  }

  // MARK: Usage counts

  final class Writer: UsageWriter, @unchecked Sendable {
    var docs: [(path: String, doc: [String: Any])] = []
    var deleted = 0
    func merge(_ path: String, _ doc: [String: Any]) async throws { docs.append((path, doc)) }
    func deleteAccount() async throws { deleted += 1 }
  }

  @Test func theNamesAreTheFortyEightOfEventsJson() {
    let (app, _) = rig(device: false)
    #expect(app.usage.names.count == 48)
    #expect(app.usage.names.first == "tour_start" && app.usage.names.last == "preview_refused")
    #expect(Set(app.usage.displayNames).count == app.usage.names.count)
  }

  @Test func aNameNotInTheTableOrAParameterIsRefused() {
    let (app, _) = rig(device: false)
    #expect(!app.usage.count("ticket_opened"))
    #expect(!app.usage.count("copy_start", params: ["lang": "es"]))
    #expect(app.usage.pending.isEmpty)
    #expect(app.usage.count("copy_start"))
    #expect(app.usage.pending == ["copy_start": 1])
  }

  @Test func nothingIsCountedOrWrittenWhileShareUsageCountsIsOff() async {
    let (app, _) = rig(device: false)
    let w = Writer()
    app.usage.writer = w
    app.usage.count("print_start")
    app.shop?.shareUsage = false
    app.saveShop(app.shop!)
    #expect(!app.usage.count("print_end"))
    await app.usage.flush()
    #expect(w.docs.isEmpty && app.usage.pending.isEmpty)
  }

  @Test func twelveHundredCountsWrite999AndOnlyTheFourAllowedKeys() async {
    let (app, _) = rig(device: false)
    let w = Writer()
    app.usage.writer = w
    for _ in 0..<1200 { app.usage.count("pin_shown") }
    await app.usage.flush()
    #expect(w.docs.count == 1)
    let d = w.docs[0]
    let month = Usage.month(Date())
    #expect(d.path == "usage/\(month)")
    #expect(Set(d.doc.keys) == ["schemaVersion", "month", "platform", "counts"])
    #expect(d.doc["schemaVersion"] as? Int == 1 && d.doc["month"] as? String == month && d.doc["platform"] as? String == "ios")
    #expect(d.doc["counts"] as? [String: Int] == ["pin_shown": 999])
    #expect(app.usage.pending.isEmpty)
  }

  @Test func aFailedWriteKeepsTheCountsForTheNextFlush() async {
    final class Down: UsageWriter, @unchecked Sendable {
      func merge(_ path: String, _ doc: [String: Any]) async throws { throw URLError(.notConnectedToInternet) }
      func deleteAccount() async throws {}
    }
    let (app, _) = rig(device: false)
    app.usage.writer = Down()
    app.usage.count("pickup_start")
    await app.usage.flush()
    #expect(app.usage.pending == ["pickup_start": 1])
  }

  // MARK: Delete my data

  @Test func deleteMyDataEmptiesTheDeviceAndDeletesTheAccountDocuments() async {
    let (app, _) = rig(device: false)
    let w = Writer()
    app.usage.writer = w
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-11-20", rush: false, customerRef: nil)
    app.saveTicket(t)
    let now = Dates.stamp()
    app.saveCustomer(Customer(id: ULID.make(), name: "Avery Stone", phone: nil, email: nil, createdAt: now, updatedAt: now))
    #expect(await app.deleteMyData())
    #expect(w.deleted == 1)
    #expect(app.shop == nil && app.tickets.isEmpty && app.customers.isEmpty && !app.firstRunDone)
    #expect(app.workspace.records.isEmpty && app.customerStore.records.isEmpty)
    // The counts from before the delete go with it (8.2), delete_start too; only delete_end waits.
    #expect(app.usage.pending["delete_start"] == nil && app.usage.pending["delete_end"] == 1)
  }

  @Test func aFailedAccountDeleteKeepsTheDeviceAndCountsTheFail() async {
    final class Broken: UsageWriter, @unchecked Sendable {
      func merge(_ path: String, _ doc: [String: Any]) async throws {}
      func deleteAccount() async throws { throw URLError(.notConnectedToInternet) }
    }
    let (app, _) = rig(device: false)
    app.usage.writer = Broken()
    #expect(await !app.deleteMyData())
    #expect(app.shop != nil)
    #expect(app.usage.pending["delete_start"] == 1 && app.usage.pending["delete_fail"] == 1)
  }
}
