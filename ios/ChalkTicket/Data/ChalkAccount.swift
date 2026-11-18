import FirebaseAuth
import FirebaseFirestore
import Foundation
import HybridKit
import HybridKitFirebase

/// The account under `shops/{uid}` (Android `data/Account.kt`): the quiet sign in and the writes that copy device
/// records into it. Paths are full. Lists read the server, never the cache.
/// Nonisolated, so a test account outside the app target can stand in for it.
nonisolated protocol ChalkAccount: Sendable {
  /// The user id after a quiet sign in, or nil (no signal, sign in refused).
  func signIn() async -> String?
  func write(_ path: String, _ data: JSONValue) async -> Bool
  func delete(_ path: String) async -> Bool
  func listIds(_ collection: String) async -> [String]?
  func deleteUser() async -> Bool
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
