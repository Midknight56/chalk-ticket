import FirebaseAuth
import FirebaseFirestore
import Foundation
import HybridKitFirebase
#if DEBUG
import OSLog
#endif

/// The usage counts in Firestore, under the signed in account: `shops/{uid}` (the rules let a usage month in only under
/// a live shop) and `shops/{uid}/usage/{YYYY-MM}` with increment. Nothing is sent with no signal or no sign in; the
/// counts wait in memory.
final class FirestoreUsageWriter: UsageWriter, @unchecked Sendable {
  private let online: @Sendable () -> Bool
  private let shop: @Sendable () async -> Shop?
  private let lock = NSLock()
  private var shopSentFor: String?

  init(online: @escaping @Sendable () -> Bool, shop: @escaping @Sendable () async -> Shop?) {
    self.online = online
    self.shop = shop
  }

  struct NotNow: Error {}

  func merge(_ path: String, _ doc: [String: Any]) async throws {
    guard online(), let uid = FirebaseBase.uid, let shop = await shop() else { throw NotNow() }
    let db = Firestore.firestore()
    if lock.withLock({ shopSentFor != uid }) {
      try await db.document("shops/\(uid)").setData(Self.shopFields(shop), merge: true)
      lock.withLock { shopSentFor = uid }
    }
    var d = doc
    if let counts = doc["counts"] as? [String: Int] { d["counts"] = counts.mapValues { FieldValue.increment(Int64($0)) } }
    try await db.document("shops/\(uid)/\(path)").setData(d, merge: true)
    #if DEBUG
    // The proof run reads the month back: the counts map only, no id.
    let back = try? await db.document("shops/\(uid)/\(path)").getDocument(source: .server)
    let counts = (back?.data()?["counts"] as? [String: Any])?.mapValues { "\($0)" }.sorted { $0.key < $1.key }.map { "\($0.key)=\($0.value)" } ?? []
    Logger(subsystem: "com.midknightltd.chalkticket", category: "usage").info("usage read back: \(counts.joined(separator: " "), privacy: .public)")
    ProofNote.add("usage read back: \(counts.joined(separator: " "))")
    #endif
  }

  /// The account is already empty (`AppModel.deleteAccountCopy` deletes every collection, the usage months too): only
  /// this writer's memory of the shop it sent goes.
  func deleteAccount() async throws {
    lock.withLock { shopSentFor = nil }
  }

  /// The shop document's keys, the same as the web's sync (`web/src/data/sync.ts`, kind shop).
  static func shopFields(_ s: Shop) -> [String: Any] {
    let stamp = { (iso: String) in Timestamp(date: ISO8601DateFormatter().date(from: iso) ?? Date()) }
    return ["schemaVersion": s.schemaVersion, "shopId": s.shopId, "shopName": s.shopName, "unit": s.unit, "currency": s.currency,
            "taxPct": s.taxPct, "rushPct": s.rushPct, "deviceOnly": s.deviceOnly, "secondReader": s.secondReader,
            "shareUsage": s.shareUsage, "printName": s.printName, "deleting": s.deleting,
            "createdAt": stamp(s.createdAt), "updatedAt": stamp(s.updatedAt)]
  }
}
