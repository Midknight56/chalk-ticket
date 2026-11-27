import Foundation

/// Writes this account's usage documents. Paths are under `shops/{uid}/`; the Firestore writer adds the counts with
/// increment. Tests pass a fake.
protocol UsageWriter: Sendable {
  /// Merges `doc` into the document at `path` (for example `usage/2026-11`).
  func merge(_ path: String, _ doc: [String: Any]) async throws
  /// Deletes every document this app wrote for the account: the usage months and the shop.
  func deleteAccount() async throws
}

/// Usage counts (spec 4h, the same as web/src/data/usage.ts): the app counts its own acts. Only the names in
/// `shared/rules/events.json` get through; any other name and every parameter is refused. Counts wait in memory, at
/// most 999 a name, and go to `shops/{uid}/usage/{YYYY-MM}` at most once a minute and when the app goes to the
/// background. Nothing is counted or written while Share usage counts is off.
@MainActor
final class Usage {
  static let cap = 999
  static let every: Duration = .seconds(60)
  static let labels = [
    "tour_start": "Started the tour",
    "tour_end": "Finished the tour",
    "model_get_start": "Started getting the device model",
    "model_get_end": "Got the device model",
    "model_get_fail": "Could not get the device model",
    "ticket_new_start": "Started a new ticket",
    "ticket_new_end": "Saved a new ticket",
    "note_read_start": "Started reading a note",
    "note_read_end": "Finished reading a note",
    "note_read_fail": "Could not read a note",
    "lines_confirm_start": "Started confirming lines",
    "lines_confirm_end": "Confirmed lines",
    "approve_start": "Started approving a ticket",
    "approve_end": "Approved a ticket",
    "approve_fail": "Could not approve a ticket",
    "print_start": "Started printing",
    "print_end": "Sent a ticket to print",
    "print_fail": "Could not print",
    "second_read_start": "Started the second reading",
    "second_read_end": "Finished the second reading",
    "second_read_fail": "Could not finish the second reading",
    "prices_import_start": "Started importing a price list",
    "prices_import_end": "Imported a price list",
    "prices_import_fail": "Could not import a price list",
    "copy_start": "Started making a customer copy",
    "copy_end": "Made a customer copy",
    "copy_fail": "Could not make a customer copy",
    "pickup_start": "Started recording pickup",
    "pickup_end": "Recorded pickup",
    "backup_save_start": "Started saving a backup",
    "backup_save_end": "Saved a backup",
    "backup_save_fail": "Could not save a backup",
    "backup_open_start": "Started opening a backup",
    "backup_open_end": "Opened a backup",
    "backup_open_fail": "Could not open a backup",
    "link_start": "Started linking an account",
    "link_end": "Linked an account",
    "link_fail": "Could not link an account",
    "delete_start": "Started deleting app data",
    "delete_end": "Deleted app data",
    "delete_fail": "Could not delete app data",
    "pin_shown": "Showed a check on a line",
    "pin_answered": "Answered a check on a line",
    "cloud_429": "Reached a cloud limit",
    "private_on": "Turned on Device model only",
    "private_off": "Turned off Device model only",
    "preview_shown": "Showed a cloud request before sending",
    "preview_refused": "Declined to send a cloud request",
  ]

  let names: [String]
  var displayNames: [String] { names.compactMap { Self.labels[$0] } }
  private let allowed: Set<String>
  private let enabled: () -> Bool
  private(set) var pending: [String: Int] = [:]
  var writer: (any UsageWriter)?
  private var timer: Task<Void, Never>?

  init(shared: URL, enabled: @escaping () -> Bool) {
    let file = (try? JSONSerialization.jsonObject(with: Data(contentsOf: shared.appending(path: "rules/events.json")))) as? [String: Any] ?? [:]
    // The file keeps its own order; the names come out in that order for the About page.
    let text = (try? String(contentsOf: shared.appending(path: "rules/events.json"), encoding: .utf8)) ?? ""
    let keys = file.keys.filter { !$0.hasPrefix("$") }
    names = keys.sorted { (text.range(of: "\"\($0)\"")?.lowerBound ?? text.endIndex) < (text.range(of: "\"\($1)\"")?.lowerBound ?? text.endIndex) }
    allowed = Set(names)
    self.enabled = enabled
  }

  /// The month id, the only date the counts carry.
  nonisolated static func month(_ date: Date) -> String {
    let c = Calendar(identifier: .gregorian).dateComponents([.year, .month], from: date)
    return String(format: "%04d-%02d", c.year ?? 0, c.month ?? 0)
  }

  /// Counts one act. False when the name is not in the table, a parameter is given, or counts are off.
  @discardableResult
  func count(_ name: String, params: [String: String] = [:]) -> Bool {
    guard allowed.contains(name), params.isEmpty, enabled() else { return false }
    pending[name] = min(Self.cap, (pending[name] ?? 0) + 1)
    return true
  }

  /// Delete my data: the counts waiting from before go with the rest (8.2).
  func clear() { pending = [:] }

  func flush() async {
    guard enabled() else {
      pending = [:]
      return
    }
    guard let writer, !pending.isEmpty else { return }
    let take = pending
    pending = [:]
    let month = Self.month(Date())
    do {
      try await writer.merge("usage/\(month)", ["schemaVersion": 1, "month": month, "platform": "ios", "counts": take])
    } catch {
      for (k, n) in take { pending[k] = min(Self.cap, (pending[k] ?? 0) + n) }
    }
  }

  /// Flushes once a minute while the app runs.
  func start() {
    guard timer == nil else { return }
    timer = Task { [weak self] in
      while !Task.isCancelled {
        try? await Task.sleep(for: Self.every)
        await self?.flush()
      }
    }
  }
}
