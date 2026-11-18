import ChalkLogic
import Foundation
import HybridKit

/// S2's list (spec 16.A15 S2, web S02Queue.tsx, Android QueueScreen): 50 at a time in due date then id order, with
/// "Load 50 more" while more remain. A search looks only in the loaded tickets; "Search all tickets" looks in every
/// ticket on this device.
struct QueuePage {
  static let size = 50
  let list: [Ticket]
  /// More tickets than are loaded, with no search typed: "Load 50 more" shows.
  let more: Bool

  init(tickets: [Ticket], holds: (TicketState) -> Bool, search: String, shown: Int, all: Bool) {
    let every = tickets.filter { holds($0.state) }.sorted { ($0.dueDate, $0.id) < ($1.dueDate, $1.id) }
    let q = search.trimmingCharacters(in: .whitespaces)
    if q.isEmpty {
      list = Array(every.prefix(shown))
    } else {
      let loaded = Set(every.prefix(shown).map(\.id))
      list = every.filter { AppModel.ticketMatches($0, q) && (all || loaded.contains($0.id)) }
    }
    more = q.isEmpty && every.count > shown
  }
}

extension AppModel {
  /// Number, label or garment holds the search, any case (Android `ticketMatches`).
  nonisolated static func ticketMatches(number: String, label: String, garment: String, _ search: String) -> Bool {
    let q = search.trimmingCharacters(in: .whitespaces)
    guard !q.isEmpty else { return false }
    return number.localizedCaseInsensitiveContains(q) || label.localizedCaseInsensitiveContains(q) || garment.contains(q.lowercased())
  }

  static func ticketMatches(_ t: Ticket, _ search: String) -> Bool {
    ticketMatches(number: t.number, label: t.label, garment: t.garment.rawValue, search)
  }

  /// "Search all tickets" with signal (Android `searchAccount`): the account's matching tickets this device lacks come
  /// down as they are, with their fittings and versions. They came from the account, so they do not wait to go up.
  func searchAccount(_ search: String) async {
    guard signal.isOnline, let account, !search.trimmingCharacters(in: .whitespaces).isEmpty,
          let found = await account.searchTickets(search.trimmingCharacters(in: .whitespaces)) else { return }
    var puts: [(kind: String, id: String, value: any Encodable)] = []
    for t in found.tickets {
      guard let tid = t["id"]?.stringValue, workspace.records["ticket/\(tid)"] == nil else { continue }
      puts.append(("ticket", tid, RawRecord(value: t)))
      for f in found.fittings[tid] ?? [] { if let id = f["id"]?.stringValue { puts.append(("fitting", "\(tid)/\(id)", RawRecord(value: f))) } }
      for v in found.versions[tid] ?? [] { if let id = v["id"]?.stringValue { puts.append(("version", "\(tid)/\(id)", RawRecord(value: v))) } }
    }
    guard !puts.isEmpty else { return }
    do {
      try workspace.put(puts)
    } catch {
      lastError = String(describing: error)
      return
    }
    saveUnsynced(unsynced.subtracting(puts.map { "\($0.kind)/\($0.id)" }))
    reload()
    revision += 1
  }
}
