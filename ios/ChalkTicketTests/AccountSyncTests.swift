import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// An account in memory, as Android's test account: every write in `log`, in order. `failWrites` fails every write the
/// way a lost connection does; `failAfter` lets that many writes through, then fails the rest.
nonisolated final class MemoryChalkAccount: ChalkAccount, @unchecked Sendable {
  struct Op: Equatable { var path: String; var op: String; var data: JSONValue? }
  private let lock = NSLock()
  private var docsValue: [String: JSONValue] = [:]
  private var logValue: [Op] = []
  private var userGone = false
  var failWrites = false
  var failAfter: Int?
  /// Every write is refused as Firestore's resource exhausted (the service quota).
  var quotaBusy = false
  var docs: [String: JSONValue] { lock.withLock { docsValue } }
  var log: [Op] { lock.withLock { logValue } }
  var userDeleted: Bool { lock.withLock { userGone } }

  func signIn() async -> String? { "uid-test" }

  private func allowed() -> Bool {
    if failWrites { return false }
    if let n = failAfter {
      if n <= 0 { return false }
      failAfter = n - 1
    }
    return true
  }

  func write(_ path: String, _ data: JSONValue) async -> Bool {
    lock.withLock {
      guard allowed() else { return false }
      docsValue[path] = data
      logValue.append(Op(path: path, op: "set", data: data))
      return true
    }
  }

  func send(_ path: String, _ data: JSONValue) async -> SyncWrite {
    if lock.withLock({ quotaBusy }) { return .busy }
    return await write(path, data) ? .sent : .failed
  }

  func delete(_ path: String) async -> Bool {
    lock.withLock {
      guard allowed() else { return false }
      docsValue[path] = nil
      logValue.append(Op(path: path, op: "delete", data: nil))
      return true
    }
  }

  func listIds(_ collection: String) async -> [String]? {
    lock.withLock {
      let depth = collection.split(separator: "/").count + 1
      return docsValue.keys.filter { $0.hasPrefix(collection + "/") && $0.split(separator: "/").count == depth }
        .map { String($0.split(separator: "/").last!) }.sorted()
    }
  }

  func deleteUser() async -> Bool { lock.withLock { userGone = true; return true } }
}

/// CH-IOS-GAPS 1 (sync) and 2 (Delete my data), as Android `SyncTest`, `DeleteMyDataTest` and `SyncPayloadsTest`.
@MainActor
struct AccountSyncTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-sync-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-sync-\(UUID().uuidString)")!

  func app(_ account: MemoryChalkAccount) -> AppModel {
    let a = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible },
                     backend: FakeBackend([], availability: .deviceNotEligible), account: account)
    a.signal.forcedOffline = false
    return a
  }

  /// A shop, one ticket with a confirmed fitting and an approved version, and one price row.
  @discardableResult
  func fill(_ a: AppModel) -> Ticket {
    a.startShop(unit: .cm, currency: "USD")
    var s = a.shop!
    s.shopName = "Seam Room"
    s.taxPct = 8
    s.rushPct = 25
    a.saveShop(s)
    let t = a.makeTicket(number: "K7M2", garment: .trousers, label: "Navy suit", due: "2026-11-24", rush: true, customerRef: nil)
    #expect(a.saveTicket(t))
    var f = a.newFitting(a.ticket(t.id)!, note: "Shorten left leg 2 cm.")
    f.status = "confirmed"
    #expect(a.saveFitting(a.ticket(t.id)!, f))
    #expect(a.savePriceRow(PriceRow(id: ULID.make(), label: "Hem", garment: "trousers", part: "leg_hem", op: "shorten", priceMinor: 2000,
                                    currency: "USD", chargeScope: "each_side", origin: "manual")))
    #expect(a.approve(a.ticket(t.id)!, lines: [], totals: a.totals(a.ticket(t.id)!, subtotal: 0), agreedAt: nil) != nil)
    return a.ticket(t.id)!
  }

  func kind(_ path: String) -> String {
    if path.hasPrefix("accountDeletions/") { return "account-deletion" }
    let p = path.split(separator: "/").map(String.init)
    if p.count == 2 { return "shop" }
    if p[2] == "tickets" { return p.count == 4 ? "ticket" : (p[4] == "fittings" ? "fitting" : "version") }
    if p[2] == "priceRows" { return "price" }
    return p[2]
  }

  /// firestore.rules fitting create: status draft, or confirmedAt a timestamp. The rules replay refused an iPhone fitting
  /// that said confirmed with no confirmedAt; every confirmed fitting the sync sends carries it as a time key.
  @Test func aConfirmedFittingGoesUpWithConfirmedAtAsATime() async throws {
    let acc = MemoryChalkAccount()
    let a = app(acc)
    fill(a)
    await a.syncNow()
    let fittings = acc.log.filter { kind($0.path) == "fitting" && $0.op != "delete" }
    #expect(!fittings.isEmpty)
    for op in fittings {
      let p = try #require(Self.payload(op.data) as? [String: Any])
      if p["status"] as? String == "draft" { continue }
      let at = p["confirmedAt"] as? [String: String]
      #expect(at?["$timestamp"]?.isEmpty == false, "\(op.path): confirmed with no confirmedAt time")
    }
  }

  @Test func everyRecordGoesUpParentsFirstCutToItsSchema() async throws {
    let acc = MemoryChalkAccount()
    let a = app(acc)
    let t = fill(a)
    await a.syncNow()
    #expect(a.unsynced.isEmpty, "the account took every record: \(a.unsynced) \(a.syncProblems)")
    #expect(a.syncProblems.isEmpty)
    let kinds = acc.log.map { kind($0.path) }
    #expect(Set(kinds) == ["shop", "ticket", "fitting", "version", "price"])
    // Parents first in each run: no child before its ticket.
    let firstTicket = try #require(kinds.firstIndex(of: "ticket"))
    #expect(kinds.firstIndex(of: "fitting")! > firstTicket && kinds.firstIndex(of: "version")! > firstTicket)
    #expect(kinds.first == "shop")
    let ticket = try #require(acc.docs["shops/uid-test/tickets/\(t.id)"])
    let schema = try #require(a.guards["ticket.schema.json"]?.schema["properties"]?.objectValue)
    #expect(Set(ticket.objectValue!.keys).isSubset(of: Set(schema.keys)), "only the schema's keys go up")
    let fitting = try #require(acc.docs.first { $0.key.contains("/fittings/") }?.value)
    #expect(fitting["secondReader"] != nil, "a fitting always says its second reader")
  }

  @Test func withNoSignalNothingGoesUpAndItWaits() async {
    let acc = MemoryChalkAccount()
    let a = app(acc)
    a.signal.forcedOffline = true
    fill(a)
    await a.syncNow()
    #expect(acc.log.isEmpty)
    #expect(a.unsynced.count >= 5)
    a.signal.forcedOffline = false
    await a.syncNow()
    #expect(a.unsynced.isEmpty)
  }

  @Test func aFailedWriteStaysUnsyncedAndGoesUpLater() async {
    let acc = MemoryChalkAccount()
    acc.failWrites = true
    let a = app(acc)
    fill(a)
    await a.syncNow()
    #expect(!a.unsynced.isEmpty)
    acc.failWrites = false
    await a.syncNow()
    #expect(a.unsynced.isEmpty)
  }

  @Test func theUnsyncedListSurvivesARestart() {
    let acc = MemoryChalkAccount()
    let a = app(acc)
    a.signal.forcedOffline = true
    fill(a)
    let waiting = a.unsynced
    #expect(!waiting.isEmpty)
    let again = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible },
                         backend: FakeBackend([], availability: .deviceNotEligible), account: acc)
    #expect(again.unsynced == waiting)
  }

  // MARK: Delete my data (CH-IOS-GAPS 2)

  @Test func deleteMarksTheShopThenTheRecordThenEmptiesTheAccountThenTheDevice() async {
    let acc = MemoryChalkAccount()
    let a = app(acc)
    fill(a)
    await a.syncNow()
    let before = acc.log.count
    #expect(await a.deleteMyData())
    let steps = acc.log.dropFirst(before).map { "\(kind($0.path)) \($0.op)" }
    #expect(steps.first == "shop set", "the shop is marked deleting first: \(steps)")
    #expect(acc.log[before].data?["deleting"] == .bool(true))
    #expect(steps.dropFirst().first == "account-deletion set")
    #expect(steps.last == "account-deletion set")
    #expect(acc.log.last?.data?["state"] == .string("deleted"))
    #expect(acc.log.last?.data?["startedAt"] == acc.log[before + 1].data?["startedAt"], "the same start time")
    #expect(Set(acc.docs.keys) == ["accountDeletions/uid-test"], "only the deletion record is left")
    #expect(acc.userDeleted)
    #expect(a.shop == nil && a.tickets.isEmpty && a.unsynced.isEmpty)
  }

  @Test func aStoppedDeleteKeepsTheDeviceAndTheRetryDoesNotMakeTheRecordAgain() async {
    let acc = MemoryChalkAccount()
    let a = app(acc)
    fill(a)
    await a.syncNow()
    let before = acc.log.count
    acc.failAfter = 3
    #expect(await !a.deleteMyData())
    #expect(a.shop != nil, "the device copy stays")
    #expect(!acc.userDeleted)
    acc.failAfter = nil
    #expect(await a.deleteMyData(), "Try again finishes")
    let records = acc.log.dropFirst(before).filter { kind($0.path) == "account-deletion" }
    #expect(records.map { $0.data?["state"] } == [.string("deleting"), .string("deleted")], "made once, then deleted once")
    #expect(a.shop == nil)
  }

  @Test func withNoSignalDeleteDoesNothing() async {
    let acc = MemoryChalkAccount()
    let a = app(acc)
    fill(a)
    await a.syncNow()
    let before = acc.log.count
    a.signal.forcedOffline = true
    #expect(await !a.deleteMyData())
    #expect(acc.log.count == before)
    #expect(a.shop != nil)
  }

  // MARK: shared/fixtures/sync-payloads/ios.json (CH-IOS-GAPS 1.4)

  static let payloadsFile = URL(filePath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
    .deletingLastPathComponent().appending(path: "shared/fixtures/sync-payloads/ios.json")

  /// Ids and times are new each run: each id becomes 0000...NN in the order it first shows, each time a fixed one in the
  /// same order, so the file only changes when the writes do.
  static func steady(_ text: String) -> String {
    var out = text
    func swap(_ pattern: String, make: (Int) -> String) {
      let re = try! NSRegularExpression(pattern: pattern)
      var map: [String: String] = [:]
      for m in re.matches(in: out, range: NSRange(out.startIndex..., in: out)) {
        let s = String(out[Range(m.range, in: out)!])
        if map[s] == nil { map[s] = make(map.count) }
      }
      for (a, b) in map { out = out.replacingOccurrences(of: a, with: b) }
    }
    swap("[0-9A-HJKMNP-TV-Z]{26}") { String(format: "%026ld", $0 + 1) }
    // Times a few seconds apart are one moment: the stamps have whole seconds, so a run that crosses a second boundary
    // between two writes must not tell them apart. Each moment becomes a fixed time, in order of first appearance.
    let re = try! NSRegularExpression(pattern: "[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\\.[0-9]{3})?Z")
    let found = re.matches(in: out, range: NSRange(out.startIndex..., in: out)).map { String(out[Range($0.range, in: out)!]) }
    var first: [String] = []
    for t in found where !first.contains(t) { first.append(t) }
    let whole = ISO8601DateFormatter()
    let fraction = ISO8601DateFormatter()
    fraction.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
    func instant(_ t: String) -> Double { (fraction.date(from: t) ?? whole.date(from: t) ?? .distantPast).timeIntervalSince1970 }
    var moment: [String: Int] = [:]
    var last: Double?
    var moments = -1
    for t in first.sorted(by: { instant($0) < instant($1) }) {
      if let l = last, instant(t) - l <= 5 {} else { moments += 1 }
      last = instant(t)
      moment[t] = moments
    }
    var number: [Int: Int] = [:]
    var fixed: [String: String] = [:]
    for t in first {
      let m = moment[t]!
      if number[m] == nil { number[m] = number.count }
      let n = number[m]!
      fixed[t] = String(format: "2026-11-17T20:00:%02ld.%03ldZ", (n / 1000) % 60, n % 1000)
    }
    for m in re.matches(in: out, range: NSRange(out.startIndex..., in: out)).reversed() {
      let r = Range(m.range, in: out)!
      out.replaceSubrange(r, with: fixed[String(out[r])]!)
    }
    return out
  }

  /// The app's time stamps have whole seconds, so a run that crosses a second boundary between two writes would give
  /// two times where the saved file has one. Times a few seconds apart are one moment here (flake of 18 and 24 Nov).
  @Test func aSecondBoundaryInsideOneRunKeepsTheTimesEqual() {
    let raw = "{\"a\":\"2026-11-24T10:00:59Z\",\"b\":\"2026-11-24T10:01:00Z\",\"c\":\"2026-11-24T10:00:59Z\"}"
    let out = Self.steady(raw)
    #expect(out == "{\"a\":\"2026-11-17T20:00:00.000Z\",\"b\":\"2026-11-17T20:00:00.000Z\",\"c\":\"2026-11-17T20:00:00.000Z\"}", "\(out)")
  }

  @Test func timesFarApartStayApart() {
    let raw = "{\"a\":\"2026-11-24T10:00:00Z\",\"b\":\"2026-11-24T10:05:00Z\"}"
    #expect(Self.steady(raw) == "{\"a\":\"2026-11-17T20:00:00.000Z\",\"b\":\"2026-11-17T20:00:00.001Z\"}")
  }

  /// A value as the rules replay reads it: a top level time key is a timestamp.
  static func payload(_ data: JSONValue?) -> Any {
    guard case let .object(o) = data else { return NSNull() }
    var out: [String: Any] = [:]
    for (k, v) in o {
      if chalkTimeKeys.contains(k), case let .string(s) = v {
        out[k] = ["$timestamp": s]
      } else {
        out[k] = FirestoreChalkAccount.plain(v)
      }
    }
    return out
  }

  /// What the iPhone sends, one record of every kind, then every write of Delete my data, in order.
  /// web/tests/rules/sync-payloads.test.ts replays it on the emulator with the real rules.
  /// After a change to what the sync writes: run with UPDATE_SYNC_PAYLOADS=1, then the rules tests, then commit.
  @Test func theSavedPayloadsAreWhatTheSyncWritesNow() async throws {
    let acc = MemoryChalkAccount()
    let a = app(acc)
    fill(a)
    await a.syncNow()
    #expect(a.unsynced.isEmpty)
    #expect(await a.deleteMyData())
    let writes: [[String: Any]] = acc.log.map { op in
      var w: [String: Any] = ["kind": kind(op.path), "path": op.path.replacingOccurrences(of: "uid-test", with: "{uid}"), "op": op.op]
      if op.op != "delete" { w["data"] = Self.payload(op.data) }
      return w
    }
    #expect(Set(writes.map { $0["kind"] as! String }) == ["shop", "ticket", "fitting", "version", "price", "account-deletion"])
    let file: [String: Any] = ["format": "hybrid-sync-payloads/1", "app": "chalk-ticket", "platform": "ios", "writes": writes]
    let raw = String(decoding: try JSONSerialization.data(withJSONObject: file, options: [.prettyPrinted, .sortedKeys]), as: UTF8.self)
    let text = Self.steady(raw) + "\n"
    if ProcessInfo.processInfo.environment["UPDATE_SYNC_PAYLOADS"] == "1" {
      try text.write(to: Self.payloadsFile, atomically: true, encoding: .utf8)
      return
    }
    let saved = try String(contentsOf: Self.payloadsFile, encoding: .utf8)
    #expect(try JSONValue(data: Data(saved.utf8)) == JSONValue(data: Data(text.utf8)),
            "ios.json is not what the sync writes now: run with UPDATE_SYNC_PAYLOADS=1, then the rules tests")
  }
}
