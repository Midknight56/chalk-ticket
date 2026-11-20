import ChalkLogic
import Foundation
import HybridKit

/// One kept workspace file, workspace-<ms>.json beside the workspace (written by `archiveWorkspace` before Open it,
/// Use an existing shop and Use this shop here).
struct OlderShop: Equatable {
  let name: String
  let savedAt: Date
  let records: [String: JSONValue]
  var shop: Shop?
  var tickets: [Ticket]
}

/// Older shops (S15, spec line 3497; Android OlderShops.kt, web accountShop.ts `olderShops` and `useOlder`).
extension AppModel {
  private static let keptName = /^workspace-(\d+)\.json$/

  /// The kept shops on this device, newest first. A file that does not read as a workspace is left out and left in
  /// place; the R-23 owner park (owner-<uid>.json) is not a kept shop.
  func olderShops() -> [OlderShop] {
    let folder = workspace.url.deletingLastPathComponent()
    let names = (try? FileManager.default.contentsOfDirectory(atPath: folder.path)) ?? []
    return names.compactMap { name -> OlderShop? in
      guard let m = name.wholeMatch(of: Self.keptName), let ms = Double(m.1),
            let data = try? Data(contentsOf: folder.appending(path: name)),
            let records = (try? JSONValue(data: data))?.objectValue else { return nil }
      let decode = { (v: JSONValue) in (try? v.serialized()).flatMap { try? JSONDecoder().decode(Ticket.self, from: Data($0.utf8)) } }
      let shop = records.first { $0.key.hasPrefix("shop/") }.flatMap { (try? $0.value.serialized()).flatMap { try? JSONDecoder().decode(Shop.self, from: Data($0.utf8)) } }
      let tickets = records.filter { $0.key.hasPrefix("ticket/") }.values.compactMap(decode).sorted { $0.number < $1.number }
      return OlderShop(name: name, savedAt: Date(timeIntervalSince1970: ms / 1000), records: records, shop: shop, tickets: tickets)
    }
    .sorted { $0.savedAt > $1.savedAt }
  }

  /// "{date}, {n} tickets": when it was kept and how many tickets it holds.
  static func olderRow(_ o: OlderShop) -> String {
    T("s15.olderRow", ["date": o.savedAt.formatted(.dateTime.weekday(.abbreviated).day().month(.abbreviated).hour().minute()), "n": "\(o.tickets.count)"])
  }

  /// What the read only view shows: the row, the shop name, then one line per ticket (its label, or its garment).
  static func olderLines(_ o: OlderShop) -> [String] {
    var lines = [olderRow(o)]
    if let name = o.shop?.shopName, !name.trimmingCharacters(in: .whitespaces).isEmpty { lines.append(name) }
    lines += o.tickets.map { "\($0.number) \($0.label.trimmingCharacters(in: .whitespaces).isEmpty ? T("garment.\($0.garment.rawValue)") : $0.label)" }
    return lines
  }

  /// "Use this shop here": the shop in use is kept first (if that fails, nothing changes), then the kept one replaces
  /// it for the account in use. The shop record keeps the current shopId and createdAt (firestore.rules:113 refuses a
  /// change to either). Every put back record waits to go up; sync never removes a record from the account. Customers
  /// stay as they are. The kept file goes once its shop is in use. False when it did not open.
  func useOlderShop(_ name: String) -> Bool {
    guard let kept = olderShops().first(where: { $0.name == name }), archiveWorkspace() else { return false }
    let before = workspace.records
    let current = workspace.records.first { $0.key.hasPrefix("shop/") }?.value.objectValue
    var puts: [(kind: String, id: String, value: any Encodable)] = []
    for (key, value) in kept.records {
      let kind = String(key.prefix { $0 != "/" })
      guard Self.shopKinds.contains(kind) else { continue }
      let id = String(key.dropFirst(kind.count + 1))
      if kind == "shop", var shop = value.objectValue {
        if let current, let shopId = current["shopId"]?.stringValue {
          shop["shopId"] = .string(shopId)
          shop["createdAt"] = current["createdAt"]
          shop["updatedAt"] = .string(Dates.stamp())
          puts.append(("shop", shopId, RawRecord(value: .object(shop))))
        } else {
          puts.append(("shop", id, RawRecord(value: value)))
        }
      } else {
        puts.append((kind, id, RawRecord(value: value)))
      }
    }
    do {
      try workspace.replaceAll(before.filter { !Self.shopKinds.contains(String($0.key.prefix { $0 != "/" })) })
      if !puts.isEmpty { try workspace.put(puts) }
    } catch {
      try? workspace.replaceAll(before)
      lastError = String(describing: error)
      reload()
      return false
    }
    saveUnsynced(Set(puts.map { "\($0.kind)/\($0.id)" }))
    try? FileManager.default.removeItem(at: workspace.url.deletingLastPathComponent().appending(path: name))
    reload()
    revision += 1
    if account != nil, signal.isOnline { Task { await syncNow() } }
    return true
  }
}
