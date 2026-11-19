import ChalkLogic
import Foundation
import HybridKit

/// What a merge did, for "{added} added, {same} the same, {conflict} conflicting, {invalid} not valid."
struct MergeCounts: Equatable {
  var added = 0, same = 0, conflict = 0, invalid = 0
}

/// "{n} tickets, {newer} newer on this device", before Merge.
struct BackupPreview: Equatable {
  var tickets: Int
  var newerHere: Int
}

enum BackupOpen: Equatable {
  case ready(BackupPreview)
  case tooBig
  /// Another app's file, an unknown schema version, or not JSON.
  case notOurs

  /// The S15 words when the file cannot be merged (spec 4g; Android backupRefusalKey). Nil when it can.
  var refusalKey: String? {
    switch self {
    case .ready: nil
    case .tooBig: "s15.backupTooBig"
    case .notOurs: "s15.backupNotOurs"
    }
  }
}

/// A record from the file, written to the store as it came after its schema check.
struct RawRecord: Encodable {
  let value: JSONValue

  func encode(to encoder: any Encoder) throws {
    var c = encoder.singleValueContainer()
    switch value {
    case .null: try c.encodeNil()
    case let .bool(b): try c.encode(b)
    case let .number(n): if n == n.rounded(), abs(n) < 1e15 { try c.encode(Int(n)) } else { try c.encode(n) }
    case let .string(s): try c.encode(s)
    case let .array(a): try c.encode(a.map(RawRecord.init))
    case let .object(o): try c.encode(o.mapValues(RawRecord.init))
    }
  }
}

/// The backup file (spec 4g, web data/backup.ts, backup.schema.json): one JSON file, customers only when the switch is
/// on. Merge matches by id: a record only in the file is added; a ticket on both sides keeps the later updatedAt, and
/// an earlier copy in the file counts as conflicting; a draft fitting or a price row is replaced only by a later one;
/// a version is never replaced; a record that fails its schema is counted and skipped; nothing is deleted.
extension AppModel {
  static let maxBackupBytes = 50 * 1024 * 1024

  private func records(_ store: LocalStore, _ prefix: String) -> [(key: String, value: JSONValue)] {
    store.records.filter { $0.key.hasPrefix(prefix) }.sorted { $0.key < $1.key }.map { ($0.key, $0.value) }
  }

  func backupData(includeCustomers: Bool) -> Data? {
    guard let shop = workspace.records.first(where: { $0.key.hasPrefix("shop/") })?.value else { return nil }
    let tickets: [JSONValue] = records(workspace, "ticket/").map { _, record in
      let id = record["id"]?.stringValue ?? ""
      // A standard backup holds no customer field or reference (spec C R-18).
      var t = record
      if !includeCustomers, case var .object(o) = t {
        o["customerRef"] = nil
        t = .object(o)
      }
      return .object(["ticket": t, "fittings": .array(records(workspace, "fitting/\(id)/").map(\.value)),
                      "versions": .array(records(workspace, "version/\(id)/").map(\.value))])
    }
    let file: JSONValue = .object([
      "schemaVersion": .number(1), "app": .string("chalk-ticket"), "exportedAt": .string(Dates.stamp()),
      "includesCustomers": .bool(includeCustomers), "shop": shop, "tickets": .array(tickets),
      "priceRows": .array(records(workspace, "price-row/").map(\.value)),
      "customers": .array(includeCustomers ? records(customerStore, "customer/").map(\.value) : []),
    ])
    return Data(file.serialized().utf8)
  }

  /// "Save a backup file": the screen writes the bytes. Counted (4h): start, then end or fail.
  @discardableResult
  func saveBackup(includeCustomers: Bool, write: (Data) throws -> Void) -> Bool {
    usage.count("backup_save_start")
    do {
      guard let data = backupData(includeCustomers: includeCustomers) else { throw CocoaError(.fileWriteUnknown) }
      try write(data)
      usage.count("backup_save_end")
      return true
    } catch {
      usage.count("backup_save_fail")
      return false
    }
  }

  private func readBackup(_ data: Data) -> [String: JSONValue]? {
    guard data.count <= Self.maxBackupBytes, let o = (try? JSONValue(data: data))?.objectValue,
          o["app"] == .string("chalk-ticket"), o["schemaVersion"] == .number(1), o["tickets"]?.arrayValue != nil
    else { return nil }
    return o
  }

  /// "Open a backup file": the summary before Merge. Counted (4h): start, and fail when it cannot be used.
  func openBackup(_ data: Data) -> BackupOpen {
    usage.count("backup_open_start")
    let result: BackupOpen
    if data.count > Self.maxBackupBytes {
      result = .tooBig
    } else if let o = readBackup(data) {
      let theirs = o["tickets"]?.arrayValue ?? []
      let newer = theirs.filter { x in
        guard let t = x["ticket"], let id = t["id"]?.stringValue, let mine = workspace.records["ticket/\(id)"] else { return false }
        return (mine["updatedAt"]?.stringValue ?? "") > (t["updatedAt"]?.stringValue ?? "")
      }.count
      result = .ready(BackupPreview(tickets: theirs.count, newerHere: newer))
    } else {
      result = .notOurs
    }
    if result == .tooBig || result == .notOurs { usage.count("backup_open_fail") }
    return result
  }

  /// "Merge", after the summary. Nil when the file is not a backup, so nothing is merged. Counted (4h): end, or fail.
  func mergeBackup(_ data: Data) -> MergeCounts? {
    guard let o = readBackup(data) else {
      usage.count("backup_open_fail")
      return nil
    }
    var c = MergeCounts()
    var puts: [(kind: String, id: String, value: any Encodable)] = []
    var customers: [(kind: String, id: String, value: any Encodable)] = []
    func valid(_ schema: String, _ v: JSONValue) -> Bool {
      if guards[schema]?.isValid(v) ?? false { return true }
      c.invalid += 1
      return false
    }
    func stamp(_ v: JSONValue?) -> String { v?["updatedAt"]?.stringValue ?? "" }
    if shop == nil, let s = o["shop"], let id = s["shopId"]?.stringValue, valid("shop.schema.json", s) { puts.append(("shop", id, RawRecord(value: s))) }
    for x in o["tickets"]?.arrayValue ?? [] {
      guard var t = x["ticket"], valid("ticket.schema.json", t), let tid = t["id"]?.stringValue else { continue }
      let mine = workspace.records["ticket/\(tid)"]
      // A standard backup holds no customer link (R-18): the device keeps its own.
      if o["includesCustomers"] != .bool(true), t["customerRef"] == nil, let ref = mine?["customerRef"], case var .object(fields) = t {
        fields["customerRef"] = ref
        t = .object(fields)
      }
      if mine == nil || stamp(t) > stamp(mine) {
        puts.append(("ticket", tid, RawRecord(value: t)))
        c.added += 1
      } else if mine == t {
        c.same += 1
      } else {
        c.conflict += 1
      }
      for f in x["fittings"]?.arrayValue ?? [] {
        guard valid("fitting.schema.json", f), let fid = f["id"]?.stringValue else { continue }
        let old = workspace.records["fitting/\(tid)/\(fid)"]
        if old == nil || (old?["status"]?.stringValue == "draft" && stamp(f) > stamp(old)) { puts.append(("fitting", "\(tid)/\(fid)", RawRecord(value: f))) }
      }
      for v in x["versions"]?.arrayValue ?? [] {
        guard valid("version.schema.json", v), let vid = v["id"]?.stringValue else { continue }
        if workspace.records["version/\(tid)/\(vid)"] == nil { puts.append(("version", "\(tid)/\(vid)", RawRecord(value: v))) }
      }
    }
    for p in o["priceRows"]?.arrayValue ?? [] {
      guard valid("price-row.schema.json", p), let id = p["id"]?.stringValue else { continue }
      let old = workspace.records["price-row/\(id)"]
      if old == nil || stamp(p) > stamp(old) { puts.append(("price-row", id, RawRecord(value: p))) }
    }
    if o["includesCustomers"] == .bool(true) {
      for cu in o["customers"]?.arrayValue ?? [] {
        guard valid("customer.schema.json", cu), let id = cu["id"]?.stringValue else { continue }
        let old = customerStore.records["customer/\(id)"]
        if old == nil || stamp(cu) > stamp(old) { customers.append(("customer", id, RawRecord(value: cu))) }
      }
    }
    do {
      if !puts.isEmpty { try workspace.put(puts) }
      if !customers.isEmpty { try customerStore.put(customers) }
    } catch {
      lastError = String(describing: error)
      usage.count("backup_open_fail")
      return nil
    }
    reload()
    revision += 1
    usage.count("backup_open_end")
    return c
  }

  /// The iPhone keeps every record on this device only (no account copy yet), so any record here would be lost:
  /// Clear this device asks with s15.clearAsk then, as Android does for unsynced work.
  var clearAsk: Bool { !tickets.isEmpty || !customers.isEmpty || !priceRows.isEmpty }

  /// "Clear this device": removes the device copy and its waiting work, and goes back to the first run.
  func clearDevice() {
    wipeDevice()
  }
}

/// The last text that went to the cloud, with the time of its Send.
struct LastSent: Codable, Equatable {
  var text: String
  var at: String
}
