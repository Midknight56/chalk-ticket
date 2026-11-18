import Foundation
import HybridKit

/// The ledger kept on this device (S14): one entry per model run, the newest 200, in the defaults so they survive a
/// restart. Delete my data removes the key. A lock, not an actor, so the app can make it with its own defaults.
nonisolated final class DefaultsLedgerStore: LedgerStore, @unchecked Sendable {
  static let key = "chalk-ticket.ledger"
  static let keep = 200
  private let defaults: UserDefaults
  private let lock = NSLock()

  init(_ defaults: UserDefaults) { self.defaults = defaults }

  func append(_ entry: LedgerEntry) async {
    lock.withLock {
      let list = (read() + [entry]).suffix(Self.keep)
      if let data = try? JSONEncoder().encode(Array(list)) { defaults.set(data, forKey: Self.key) }
    }
  }

  func entries() async -> [LedgerEntry] { lock.withLock { read() } }

  func clear() async throws { lock.withLock { defaults.removeObject(forKey: Self.key) } }

  private func read() -> [LedgerEntry] {
    guard let data = defaults.data(forKey: Self.key) else { return [] }
    return (try? JSONDecoder().decode([LedgerEntry].self, from: data)) ?? []
  }
}

/// What S14 shows: the four features (Android ScreensMore.kt), the reads that wait, the last 20 calls, the bytes sent.
struct LedgerPage {
  struct Row: Equatable { var feature: String; var device: Int; var cloud: Int; var app: Int; var waiting: Int }
  struct Call: Equatable { var feature: String; var source: AnswerSource?; var ms: Int; var model: String?; var at: Date }
  struct Wait: Equatable { var ticketId: String; var fittingId: String }

  var rows: [Row]
  var last: [Call]
  var waiting: [Wait]
  var bytes: Int
  /// Jobs refused by App Check or sign in after one refresh: S14 lists them with Try now and Remove.
  struct Blocked: Equatable { var feature: String; var id: String }
  var blocked: [Blocked] = []
  var empty: Bool { rows.allSatisfy { $0.device + $0.cloud + $0.app + $0.waiting == 0 } }

  static let features = ["read", "second", "prices", "copy"]

  /// The kit feature ids under each S14 row.
  static func feature(_ id: String) -> String {
    switch id {
    case "c1_read", "c4_read_whole": "read"
    case "c5_second": "second"
    case "c7_copy": "copy"
    default: "prices"
    }
  }
}

extension AppModel {
  func ledgerPage() async -> LedgerPage {
    let entries = await ledger.store.entries()
    let waiting = read.queued.filter { $0.count >= 2 }.map { LedgerPage.Wait(ticketId: $0[0], fittingId: $0[1]) }
    let rows = LedgerPage.features.map { f in
      let mine = entries.filter { LedgerPage.feature($0.feature) == f }
      return LedgerPage.Row(feature: f, device: mine.filter { $0.source == .onDevice }.count, cloud: mine.filter { $0.source == .inCloud }.count,
                            app: mine.filter { $0.source == .byApp }.count, waiting: f == "read" ? waiting.count : f == "prices" ? prices.queued.count
                              : f == "second" ? second.queued.filter(\.approved).count : 0)
    }
    let blocked = second.queued.filter { $0.blocked == true }.map { LedgerPage.Blocked(feature: "second", id: $0.fittingId) }
      + prices.queued.filter { $0.blocked == true }.compactMap { q in q.id.map { LedgerPage.Blocked(feature: "prices", id: $0) } }
    let last = entries.suffix(20).reversed().map {
      LedgerPage.Call(feature: LedgerPage.feature($0.feature), source: $0.source, ms: $0.milliseconds, model: $0.modelName, at: $0.at)
    }
    return LedgerPage(rows: rows, last: Array(last), waiting: waiting, bytes: entries.reduce(0) { $0 + $1.bytesUp }, blocked: blocked)
  }
}
