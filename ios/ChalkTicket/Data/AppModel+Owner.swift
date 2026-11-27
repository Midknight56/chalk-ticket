import Foundation
import HybridKit

/// R-23, another person signs in on the same phone (Android `Workspace.ownerUid`, `Core.adoptOwner`): the device copy
/// belongs to the user it was made under. A different user starts empty, and the last owner's workspace, customers,
/// waiting records and queues are kept as `archive/owner-<uid>.json`; they come back when that user signs in again.
extension AppModel {
  static let ownerKey = "chalk-ticket.ownerUid"
  /// The defaults that hold one owner's waiting work.
  static let ownerDefaults = [firstRunKey, ReadService.queueKey, ReadService.lastSentKey, ReadService.cloudModelsKey,
                              PriceService.queueKey, SecondReadService.queueKey]

  func ownerArchive(_ uid: String) -> URL {
    let safe = uid.filter { $0.isLetter || $0.isNumber || $0 == "-" || $0 == "_" }
    return workspace.url.deletingLastPathComponent().appending(path: "archive/owner-\(safe).json")
  }

  /// Makes `uid` the owner of the device copy. False when the last owner's work could not be kept: nothing changes.
  @discardableResult
  func adoptOwner(_ uid: String) -> Bool {
    guard let owner = defaults.string(forKey: Self.ownerKey) else {
      defaults.set(uid, forKey: Self.ownerKey)
      return true
    }
    guard owner != uid else { return true }
    var kept: [String: JSONValue] = [:]
    for key in Self.ownerDefaults {
      guard let value = defaults.object(forKey: key),
            let data = try? PropertyListSerialization.data(fromPropertyList: value, format: .binary, options: 0) else { continue }
      kept[key] = .string(data.base64EncodedString())
    }
    let file: JSONValue = .object([
      "workspace": .object(workspace.records), "customers": .object(customerStore.records),
      "unsynced": .array(unsynced.sorted().map(JSONValue.string)), "defaults": .object(kept),
    ])
    let out = ownerArchive(owner)
    do {
      try FileManager.default.createDirectory(at: out.deletingLastPathComponent(), withIntermediateDirectories: true)
      try Data(file.serialized().utf8).write(to: out, options: [.atomic, .completeFileProtection])
    } catch {
      return false
    }
    let back = ownerArchive(uid)
    let saved = (try? Data(contentsOf: back)).flatMap { try? JSONValue(data: $0) }
    do {
      try workspace.replaceAll(saved?["workspace"]?.objectValue ?? [:])
      try customerStore.replaceAll(saved?["customers"]?.objectValue ?? [:])
    } catch {
      lastError = String(describing: error)
      return false
    }
    saveUnsynced(Set(saved?["unsynced"]?.arrayValue?.compactMap(\.stringValue) ?? []))
    for key in Self.ownerDefaults {
      if let b64 = saved?["defaults"]?[key]?.stringValue, let data = Data(base64Encoded: b64),
         let value = try? PropertyListSerialization.propertyList(from: data, format: nil) {
        defaults.set(value, forKey: key)
      } else {
        defaults.removeObject(forKey: key)
      }
    }
    try? FileManager.default.removeItem(at: back)
    defaults.set(uid, forKey: Self.ownerKey)
    syncProblems = [:]
    read.lastSent = nil
    prices.found = nil
    firstRunDone = defaults.bool(forKey: Self.firstRunKey)
    reload()
    revision += 1
    return true
  }
}
