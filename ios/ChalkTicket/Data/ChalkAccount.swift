import FirebaseAuth
import FirebaseFirestore
import Foundation
import HybridKit
import HybridKitFirebase

/// The account under `shops/{uid}` (Android `data/Account.kt`): the quiet sign in and the writes that copy device
/// records into it. Paths are full. Lists read the server, never the cache.
/// Nonisolated, so a test account outside the app target can stand in for it.
/// How one sync write ended.
nonisolated enum SyncWrite: Equatable, Sendable { case sent, failed, busy }

nonisolated protocol ChalkAccount: Sendable {
  /// The user id after a quiet sign in, or nil (no signal, sign in refused).
  func signIn() async -> String?
  func write(_ path: String, _ data: JSONValue) async -> Bool
  /// A sync write that says when the service quota refused it (spec C line 4053).
  func send(_ path: String, _ data: JSONValue) async -> SyncWrite
  func delete(_ path: String) async -> Bool
  func listIds(_ collection: String) async -> [String]?
  func deleteUser() async -> Bool
  /// "Search all tickets" with signal: the account's tickets that match, with their fittings and versions (Android
  /// `searchTickets`). Nil when the read fails.
  func searchTickets(_ search: String) async -> ShopFound?
}

nonisolated extension ChalkAccount {
  func searchTickets(_ search: String) async -> ShopFound? { nil }
  func send(_ path: String, _ data: JSONValue) async -> SyncWrite { await write(path, data) ? .sent : .failed }
}

/// Matching tickets from the account, each with its fittings and versions by ticket id.
nonisolated struct ShopFound: Sendable {
  var tickets: [JSONValue]
  var fittings: [String: [JSONValue]]
  var versions: [String: [JSONValue]]
}

/// Top level keys the rules want as a Firestore timestamp, not as text (Android `CloudShape.TIME_KEYS`).
nonisolated let chalkTimeKeys: Set<String> = ["createdAt", "updatedAt", "pickedUpAt", "readAt", "confirmedAt", "approvedAt",
                                              "customerAgreedAt", "startedAt", "finishedAt"]

nonisolated final class FirestoreChalkAccount: ChalkAccount, @unchecked Sendable {
  func signIn() async -> String? {
    if let uid = FirebaseBase.uid { return uid }
    guard await FirebaseBase.signInQuietly() == .signedIn else { return nil }
    return FirebaseBase.uid
  }

  func write(_ path: String, _ data: JSONValue) async -> Bool {
    do {
      try await Firestore.firestore().document(path).setData(Self.fields(data))
      return true
    } catch {
      return false
    }
  }

  func send(_ path: String, _ data: JSONValue) async -> SyncWrite {
    do {
      try await Firestore.firestore().document(path).setData(Self.fields(data))
      return .sent
    } catch {
      let ns = error as NSError
      return ns.domain == FirestoreErrorDomain && ns.code == FirestoreErrorCode.resourceExhausted.rawValue ? .busy : .failed
    }
  }

  func delete(_ path: String) async -> Bool {
    do {
      try await Firestore.firestore().document(path).delete()
      return true
    } catch {
      return false
    }
  }

  func listIds(_ collection: String) async -> [String]? {
    do {
      return try await Firestore.firestore().collection(collection).getDocuments(source: .server).documents.map(\.documentID)
    } catch {
      return nil
    }
  }

  func deleteUser() async -> Bool {
    do {
      try await Auth.auth().currentUser?.delete()
      return true
    } catch {
      return false
    }
  }

  func searchTickets(_ search: String) async -> ShopFound? {
    guard let uid = FirebaseBase.uid else { return nil }
    let db = Firestore.firestore()
    let base = "shops/\(uid)/tickets"
    do {
      func docs(_ path: String) async throws -> [JSONValue] {
        try await db.collection(path).getDocuments(source: .server).documents.map { Self.fromCloud($0.data()) }
      }
      let tickets = try await docs(base).filter { t in
        guard case let .object(o) = t else { return false }
        return AppModel.ticketMatches(number: o["number"]?.stringValue ?? "", label: o["label"]?.stringValue ?? "",
                                      garment: o["garment"]?.stringValue ?? "", search)
      }
      var found = ShopFound(tickets: tickets, fittings: [:], versions: [:])
      for t in tickets {
        guard let id = t["id"]?.stringValue else { continue }
        found.fittings[id] = try await docs("\(base)/\(id)/fittings")
        found.versions[id] = try await docs("\(base)/\(id)/versions")
      }
      return found
    } catch {
      return nil
    }
  }

  /// A Firestore value as the app stores it: a Timestamp becomes the app's time text.
  static func fromCloud(_ v: Any) -> JSONValue {
    switch v {
    case let t as Timestamp:
      let f = ISO8601DateFormatter()
      f.formatOptions = [.withInternetDateTime]
      return .string(f.string(from: t.dateValue()))
    case let s as String: return .string(s)
    case let n as NSNumber: return CFGetTypeID(n) == CFBooleanGetTypeID() ? .bool(n.boolValue) : .number(n.doubleValue)
    case let a as [Any]: return .array(a.map(fromCloud))
    case let o as [String: Any]: return .object(o.mapValues(fromCloud))
    default: return .null
    }
  }

  /// The record as Firestore fields: top level time keys as Timestamps, the rest plain.
  static func fields(_ data: JSONValue) -> [String: Any] {
    guard case let .object(o) = data else { return [:] }
    var out: [String: Any] = [:]
    for (k, v) in o {
      if chalkTimeKeys.contains(k), case let .string(s) = v, let date = date(s) {
        out[k] = Timestamp(date: date)
      } else {
        out[k] = plain(v)
      }
    }
    return out
  }

  static func date(_ s: String) -> Date? {
    let f = ISO8601DateFormatter()
    f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
    if let d = f.date(from: s) { return d }
    f.formatOptions = [.withInternetDateTime]
    return f.date(from: s)
  }

  static func plain(_ v: JSONValue) -> Any {
    switch v {
    case .null: return NSNull()
    case let .bool(b): return b
    case let .number(n): return n.rounded() == n && abs(n) < 9e15 ? Int64(n) as Any : n as Any
    case let .string(s): return s
    case let .array(a): return a.map { plain($0) }
    case let .object(o): return o.mapValues { plain($0) }
    }
  }
}
