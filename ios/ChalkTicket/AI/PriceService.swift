import ChalkLogic
import Foundation
import FoundationModels
import HybridKit
import Observation

/// The cloud's price list shape (`schemas/ai/prices.wire.json`). No enums or limits here: the cloud refuses a guide
/// schema with limits, so code checks every row after the answer (`PriceList.check`).
@Generable
nonisolated struct PricesAnswer: Sendable {
  var rows: [PriceWire]
}

@Generable
nonisolated struct PriceWire: Sendable {
  var label: String
  var garment: String
  var part: String
  var op: String
  var price: Double
  var quote: String
}

/// A list read with no signal, after Send. `approved`: the person said Send for this text.
struct QueuedList: Codable, Equatable {
  var text: String
  var approved: Bool
  var id: String? = nil
  /// App Check or sign in refused after one refresh (spec B V48): waits for Try now, not for signal.
  var blocked: Bool? = nil
}

/// One found row on S13, with its Keep switch.
struct FoundRow: Equatable {
  var row: PriceCandidate
  var keep: Bool
  var label: String { row.label }

  /// 16.A6: a row whose price needs the tailor's pick starts with Keep off.
  init(row: PriceCandidate, keep: Bool? = nil) {
    self.row = row
    self.keep = keep ?? !row.pins.contains(.check)
  }
}

enum PriceImport: Equatable {
  /// `lines`: every nonempty line of the list as it went up, for the review (16.A6).
  case rows([FoundRow], dropped: Int, lines: [ImportLine])
  case queued
  case notSent
  case failed
}

/// C6 price list import (spec 5f, web ai/prices.ts, Android CoreActs.kt importPrices): the masked list goes to the
/// cloud in blocks of at most 4000 characters, one call per block, after the What goes up sheet. Code keeps only rows
/// grounded in the block. With no signal the list waits with its own yes and is read when signal returns.
@MainActor @Observable
final class PriceService {
  static let queueKey = "chalk-ticket.priceQueue"
  static let maxText = 20000
  /// Rows kept from one answer: `rows` maxItems in prices.wire.json (Android MAX_PRICE_ROWS). The cloud refuses
  /// `.maximumCount`, so the cap is applied after the answer.
  static let maxRows = 60
  /// The cloud is out of reach or busy: the rest of the list waits (web WAIT).
  static let wait: Set<FailureKind> = [.rateLimited, .serverBusy, .offline, .timeout, .declined, .cloudOff]
  /// App Check or sign in refused after the router's one refresh: a waiting list waits for Try now (spec B V48).
  static let blockedBy: Set<FailureKind> = [.appCheck, .unauthenticated]

  @ObservationIgnored unowned let app: AppModel
  @ObservationIgnored let template: String
  @ObservationIgnored let enums: [String: Set<String>]

  /// This service's question on the What goes up sheet, when one waits.
  var ask: Ask? { app.asks.pending.first { $0.owner == "prices" } }
  /// Rows of a list that waited for signal and has now been read: S13 shows them for review.
  var found: [FoundRow]?
  /// The lines of those lists, for the review (16.A6).
  var foundLines: [ImportLine] = []
  /// The line under the rows: part of the list failed, or the rest waits for the cloud.
  var note: String?
  private var queuedCredentialWaits: [String: CredentialWait] = [:]
  var queuedCredentialWait: String? { queuedCredentialWaits.values.lazy.compactMap(\.text).first }

  func queuedCredentialWait(for id: String) -> String? { queuedCredentialWaits[id]?.text }

  init(app: AppModel) {
    self.app = app
    template = (try? String(contentsOf: app.sharedURL.appending(path: "prompts/prices.txt"), encoding: .utf8)) ?? ""
    enums = Self.wireEnums(app.sharedURL.appending(path: "schemas/ai/prices.wire.json"))
  }

  /// garment, part and op as the wire schema lists them; a value outside the list becomes any, any or other.
  static func wireEnums(_ url: URL) -> [String: Set<String>] {
    guard let root = (try? JSONSerialization.jsonObject(with: Data(contentsOf: url))) as? [String: Any],
          let props = (((root["properties"] as? [String: Any])?["rows"] as? [String: Any])?["items"] as? [String: Any])?["properties"] as? [String: Any]
    else { return [:] }
    var out: [String: Set<String>] = [:]
    for key in ["garment", "part", "op"] { out[key] = Set(((props[key] as? [String: Any])?["enum"] as? [String]) ?? []) }
    return out
  }

  func spec(_ id: String) -> FeatureSpec {
    FeatureSpec(id: id, mode: .onlyInCloud, cloudModels: app.config.modelList("model_long"), cloudTimeout: .seconds(90))
  }

  func prompt(_ block: String) -> String { template.replacingOccurrences(of: "{TEXT}", with: block) }

  func blocks(_ text: String) -> [String] {
    PriceList.blocks(Mask.mask(String(text.prefix(Self.maxText)))).filter { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
  }

  private var cloudOpen: Bool { app.shop?.deviceOnly != true && app.config.isCloudOn }

  /// "Read the list": counted prices_import_start, then end or fail when it was read.
  func importList(_ text: String, credentialWait: CredentialWait? = nil) async -> PriceImport {
    app.usage.count("prices_import_start")
    note = nil
    guard cloudOpen else { return .notSent }
    guard await askBeforeCloud(blocks(text).map(prompt).joined(separator: "\n\n")) else { return .notSent }
    if !app.signal.isOnline {
      queued.append(QueuedList(text: text, approved: true, id: ULID.make()))
      return .queued
    }
    return await readBlocks(text, credentialWait: credentialWait).result
  }

  /// The What goes up sheet with every block's prompt, before anything is sent or queued. True means Send.
  private func askBeforeCloud(_ payload: String) async -> Bool {
    app.usage.count("preview_shown")
    switch await app.asks.ask(payload, from: "prices") {
    case .send:
      app.read.lastPayload = payload
      return true
    case .notNow:
      app.usage.count("preview_refused")
      return false
    case .keepPrivate:
      if var shop = app.shop {
        shop.deviceOnly = true
        app.saveShop(shop)
      }
      return false
    }
  }

  /// Reads each block in order. A failed block is counted; a busy cloud stops the rest (it waits for later).
  private func readBlocks(_ text: String, credentialWait: CredentialWait?) async -> (result: PriceImport, blocked: Bool) {
    let digits = Price.currencyDigits(app.shop?.currency ?? "CAD")
    var rows: [PriceCandidate] = []
    var dropped = 0
    var failedBlocks = 0
    var waiting = false
    var blocked = false
    for block in blocks(text) {
      let r = await app.runModel(spec("c6_prices"), prompt: prompt(block), generating: PricesAnswer.self,
                                 credentialWait: credentialWait)
      if let a = r.answer {
        let wire = a.value.rows.prefix(Self.maxRows).map { w in
          WirePrice(label: w.label, garment: fit("garment", w.garment, "any"), part: fit("part", w.part, "any"), op: fit("op", w.op, "other"),
                    price: w.price, quote: w.quote)
        }
        let c = PriceList.check(wire, block: block, digits: digits, newId: { ULID.make() })
        rows += c.rows
        dropped += c.dropped
      } else if Self.blockedBy.contains(r.failure ?? .other) {
        blocked = true
        break
      } else if Self.wait.contains(r.failure ?? .other) {
        if r.failure == .rateLimited { app.usage.count("cloud_429") }
        waiting = true
        break
      } else {
        failedBlocks += 1
      }
    }
    rows = PriceList.pinTwoPrices(rows)
    if waiting { note = T("s13.waiting") } else if failedBlocks > 0 { note = T("s13.partFailed") }
    if rows.isEmpty && (waiting || failedBlocks > 0 || blocked) {
      app.usage.count("prices_import_fail")
      return (.failed, blocked)
    }
    app.usage.count("prices_import_end")
    // 16.A6: the review shows every nonempty line of what went up.
    let lines = PriceList.importLines(Mask.mask(String(text.prefix(Self.maxText))), rows: rows.map { (id: $0.id, quote: $0.quote) })
    return (.rows(rows.map { FoundRow(row: $0) }, dropped: dropped, lines: lines), blocked)
  }

  private func fit(_ key: String, _ value: String, _ fallback: String) -> String {
    (enums[key] ?? []).contains(value) ? value : fallback
  }

  /// "Save rows": the kept rows go into the price list as cloud rows of one import. Returns how many were saved.
  @discardableResult
  func save(_ rows: [FoundRow]) -> Int {
    let importId = ULID.make()
    var n = 0
    // R-35: a review saved again (a resumed import, a second tap) adds no row twice: a row already in the list counts
    // as saved and is not written again.
    let have = Set(app.priceRows.map(\.id))
    var seen: Set<String> = []
    for f in rows where f.keep && seen.insert(f.row.id).inserted {
      guard !have.contains(f.row.id) else { n += 1; continue }
      var r = PriceRow(id: f.row.id, label: f.row.label, garment: f.row.garment, part: f.row.part, op: f.row.op, priceMinor: f.row.priceMinor,
                       currency: app.shop?.currency, chargeScope: "each_side", origin: "cloud")
      r.quote = f.row.quote
      r.importId = importId
      if app.savePriceRow(r) { n += 1 }
    }
    return n
  }

  // MARK: Lists that wait for signal

  var queued: [QueuedList] {
    get { (app.defaults.data(forKey: Self.queueKey)).flatMap { try? JSONDecoder().decode([QueuedList].self, from: $0) } ?? [] }
    set {
      if newValue.isEmpty { app.defaults.removeObject(forKey: Self.queueKey) }
      else if let data = try? JSONEncoder().encode(newValue) { app.defaults.set(data, forKey: Self.queueKey) }
    }
  }

  /// S14 Try now on a blocked list: it is read now, with its Send.
  func tryNow(_ id: String) async {
    guard cloudOpen, app.signal.isOnline, var list = queued.first(where: { $0.id == id }) else { return }
    queued = queued.filter { $0.id != id }
    list.blocked = nil
    await run(list)
  }

  /// S14 Remove: the list stops waiting and nothing is sent.
  func remove(_ id: String) { queued = queued.filter { $0.id != id } }

  /// One waiting list, with its Send: the sheet again when its rebuilt text has no receipt (18.9); refused sign in
  /// puts it back as blocked; its rows wait on S13 for review.
  private func run(_ list: QueuedList) async {
    let payload = blocks(list.text).map(prompt).joined(separator: "\n\n")
    if await app.asks.needsSheet(payload, from: "prices") {
      guard await askBeforeCloud(payload) else { return }
    }
    let id = list.id ?? ULID.make()
    let credentialWait = CredentialWait()
    queuedCredentialWaits[id] = credentialWait
    defer {
      if queuedCredentialWaits[id] === credentialWait { queuedCredentialWaits[id] = nil }
    }
    let r = await readBlocks(list.text, credentialWait: credentialWait)
    if r.blocked {
      var again = list
      again.blocked = true
      again.id = id
      queued.append(again)
    }
    if case let .rows(rows, _, lines) = r.result {
      found = (found ?? []) + rows
      foundLines += lines
    }
  }

  /// A waiting list is read when signal returns, while the app is open, only with its own Send and an open cloud.
  /// Its rows wait on S13 for review.
  func signalChanged(_ online: Bool) async {
    guard online, cloudOpen else { return }
    let waiting = queued
    // A list with no Send stays and is never sent; a blocked one waits for Try now.
    queued = waiting.filter { !$0.approved || $0.blocked == true }
    for list in waiting where list.approved && list.blocked != true { await run(list) }
  }
}
