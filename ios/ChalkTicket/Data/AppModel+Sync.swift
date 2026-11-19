import ChalkLogic
import Foundation
import HybridKit

/// Account sync (CH-IOS-GAPS 1, Android `data/Core.kt` `syncNow` and `cloudRecord`): every saved shop, ticket, fitting,
/// version and price row is marked unsynced in the same step as the device save, and goes up to `shops/{uid}/...`
/// after a quiet sign in when the phone is online, parents first. Each record is cut to its schema's keys and checked
/// by that schema before it leaves; one that fails is not sent, and its problems are kept for the screen.
extension AppModel {
  /// The record kinds that go up, parents first.
  static let syncOrder = ["shop", "ticket", "fitting", "version", "price-row"]

  /// The unsynced list beside the workspace file, so it survives a restart.
  var unsyncedURL: URL { workspace.url.deletingLastPathComponent().appending(path: "unsynced.json") }

  func loadUnsynced() -> Set<String> {
    guard let data = try? Data(contentsOf: unsyncedURL), let list = try? JSONDecoder().decode([String].self, from: data) else { return [] }
    return Set(list)
  }

  func saveUnsynced(_ keys: Set<String>) {
    if keys.isEmpty {
      try? FileManager.default.removeItem(at: unsyncedURL)
    } else if let data = try? JSONEncoder().encode(keys.sorted()) {
      try? data.write(to: unsyncedURL, options: [.atomic, .completeFileProtection])
    }
    unsynced = keys
  }

  /// Called by the workspace after each save: the synced kinds among the keys are marked unsynced, then sent.
  func markUnsynced(_ keys: [String]) {
    let mine = keys.filter { Self.syncOrder.contains(String($0.prefix { $0 != "/" })) }
    guard !mine.isEmpty else { return }
    saveUnsynced(unsynced.union(mine))
    if account != nil, signal.isOnline { Task { await syncNow() } }
  }

  /// The account path of one workspace key, under `shops/{uid}` (the same paths as Android).
  static func cloudPath(uid: String, key: String) -> String? {
    let p = key.split(separator: "/").map(String.init)
    let base = "shops/\(uid)"
    switch p.first {
    case "shop": return base
    case "ticket": return p.count >= 2 ? "\(base)/tickets/\(p[1])" : nil
    case "fitting": return p.count >= 3 ? "\(base)/tickets/\(p[1])/fittings/\(p[2])" : nil
    case "version": return p.count >= 3 ? "\(base)/tickets/\(p[1])/versions/\(p[2])" : nil
    case "price-row": return p.count >= 2 ? "\(base)/priceRows/\(p[1])" : nil
    default: return nil
    }
  }

  enum CloudRecord { case ok(path: String, data: JSONValue), bad([String]) }

  /// Only the keys the record's schema names (Android `CloudShape.shape`; a fitting with no second reader says "off"),
  /// checked by that schema. Nil when the record is gone from the device.
  func cloudRecord(uid: String, key: String, record: JSONValue? = nil) -> CloudRecord? {
    guard let raw = record ?? workspace.records[key], let path = Self.cloudPath(uid: uid, key: key), case let .object(o) = raw else { return nil }
    let kind = String(key.prefix { $0 != "/" })
    guard let g = guards["\(kind).schema.json"] else { return .bad(["no schema for \(kind)"]) }
    let props = Set(g.schema["properties"]?.objectValue?.keys.map { $0 } ?? o.keys.map { $0 })
    var shaped = o.filter { props.contains($0.key) }
    if kind == "fitting", shaped["secondReader"] == nil {
      shaped["secondReader"] = .object(["status": .string("off"), "diffs": .array([])])
    }
    let issues = g.validate(.object(shaped))
    return issues.isEmpty ? .ok(path: path, data: .object(shaped)) : .bad(issues.map(\.description))
  }

  /// Sends every unsynced record, parents first. Runs one at a time: a run waits for the one before it.
  func syncNow() async {
    let before = syncTask
    let run = Task {
      await before?.value
      await syncOnce()
    }
    syncTask = run
    await run.value
  }

  private func syncOnce() async {
    guard let account, signal.isOnline, !deleting else { return }
    guard let uid = await account.signIn() else { return }
    // Another person signed in on this phone: the last owner's work is kept aside first (R-23).
    guard adoptOwner(uid) else { return }
    signedIn = true
    var done = Set<String>()
    var problems: [String: [String]] = [:]
    func rank(_ key: String) -> Int { Self.syncOrder.firstIndex(of: String(key.prefix { $0 != "/" })) ?? 99 }
    for key in unsynced.sorted(by: { (rank($0), $0) < (rank($1), $1) }) {
      switch cloudRecord(uid: uid, key: key) {
      case .none: done.insert(key)
      case let .bad(p): problems[key] = p
      case let .ok(path, data):
        switch await account.send(path, data) {
        case .sent:
          done.insert(key)
          syncBusy = false
        case .busy: syncBusy = true
        case .failed: break
        }
      }
    }
    syncProblems = problems
    if !done.isEmpty { saveUnsynced(unsynced.subtracting(done)) }
  }

  /// The account part of Delete my data (CH-IOS-GAPS 2, Android `CoreActs.deleteMyDataRaw`): the shop marked deleting,
  /// the deletion record made once (the step is saved, so a retry skips it), every ticket with its fittings and
  /// versions, the other collections, the shop, a server read that nothing is left, the record set to deleted (checked),
  /// then the sign in. False on any stop: the device copy stays and Try again resumes.
  func deleteAccountCopy() async -> Bool {
    guard let account else { return true }
    guard signal.isOnline else { return false }
    guard let uid = await account.signIn() else { return false }
    let base = "shops/\(uid)"
    let phaseKey = "chalk.delete.\(uid)"
    let t = Dates.stamp()
    if defaults.string(forKey: phaseKey) == nil {
      // The shop is marked first, so the rules refuse new business writes from any device. It must go before the
      // deletion record: once that exists the rules refuse every shop write, this one too.
      if var s = shop {
        s.deleting = true
        if let key = workspace.records.keys.first(where: { $0.hasPrefix("shop/") }),
           let value = try? JSONValue(data: JSONEncoder().encode(s)),
           case let .ok(path, data) = cloudRecord(uid: uid, key: key, record: value) {
          guard await account.write(path, data) else { return false }
        }
      }
      let marker: JSONValue = .object(["schemaVersion": .number(1), "state": .string("deleting"), "startedAt": .string(t)])
      guard await account.write("accountDeletions/\(uid)", marker) else { return false }
      defaults.set("marked:\(t)", forKey: phaseKey)
    }
    let phase = defaults.string(forKey: phaseKey) ?? "marked:\(t)"
    let finished = phase.hasPrefix("finished:")
    let startedAt = String(phase.drop { $0 != ":" }.dropFirst())
    func deleteAll(_ collection: String) async -> Bool {
      guard let ids = await account.listIds(collection) else { return false }
      for id in ids {
        if !(await account.delete("\(collection)/\(id)")) { return false }
      }
      return true
    }
    guard let tickets = await account.listIds("\(base)/tickets") else { return false }
    for tid in tickets {
      for sub in ["fittings", "versions"] {
        guard await deleteAll("\(base)/tickets/\(tid)/\(sub)") else { return false }
      }
      guard await account.delete("\(base)/tickets/\(tid)") else { return false }
    }
    for col in ["priceRows", "jobs", "aiRuns", "meta", "usage"] {
      guard await deleteAll("\(base)/\(col)") else { return false }
    }
    guard await account.delete(base) else { return false }
    // A read from the server: nothing is left under the shop. A record the listing did not see stops it here.
    for col in ["tickets", "priceRows", "jobs", "aiRuns", "meta", "usage"] {
      guard await account.listIds("\(base)/\(col)")?.isEmpty == true else { return false }
    }
    if !finished {
      let done: JSONValue = .object(["schemaVersion": .number(1), "state": .string("deleted"), "startedAt": .string(startedAt),
                                     "finishedAt": .string(Dates.stamp())])
      guard await account.write("accountDeletions/\(uid)", done) else { return false }
      defaults.set("finished:\(startedAt)", forKey: phaseKey)
    }
    guard await account.deleteUser() else { return false }
    defaults.removeObject(forKey: phaseKey)
    signedIn = false
    return true
  }
}
