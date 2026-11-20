import Foundation
import HybridKit
import SwiftUI
import Testing
@testable import Chalk_Ticket

/// Older shops (spec line 3497, "Open it keeps the guest workspace locally, unselected"; web older-shops.test.tsx,
/// Android OlderShopsTest): the workspace kept by Open it is listed in Settings, opens read only, and "Use this shop
/// here" brings it back for the account in use, after keeping the shop in use. The shop record keeps the account's
/// shopId and createdAt (firestore.rules:113).
@MainActor
struct OlderShopsTests {
  let link = AccountLinkTests()

  func openedTheirs() async -> AppModel {
    let app = link.rig()
    link.linker.google = .inUse(LinkHandle("other"))
    link.linker.tree = link.theirs(app)
    await app.link.link()
    await app.link.openIt()
    #expect(app.tickets.map(\.label) == ["Theirs"])
    return app
  }

  func folderFiles(_ app: AppModel) throws -> [String] {
    try FileManager.default.contentsOfDirectory(atPath: app.workspace.url.deletingLastPathComponent().path).sorted()
  }

  @Test func afterOpenItOlderShopsListsTheGuestShopWithItsTicketCount() async throws {
    let app = await openedTheirs()
    let rows = app.olderShops()
    #expect(rows.count == 1)
    let row = try #require(rows.first)
    #expect(row.tickets.map(\.label) == ["Mine"])
    #expect(AppModel.olderRow(row).hasSuffix(", 1 ticket"))
  }

  @Test func aRowOpensReadOnlyAndChangesNothing() async throws {
    let app = await openedTheirs()
    let before = app.workspace.records
    let row = try #require(app.olderShops().first)
    let mine = try #require(row.tickets.first)
    let lines = AppModel.olderLines(row)
    #expect(lines.first == AppModel.olderRow(row))
    #expect(lines.contains("\(mine.number) Mine"))
    #expect(app.workspace.records == before && app.olderShops().count == 1)
  }

  @Test func aTicketWithNoLabelShowsItsGarment() async throws {
    let app = await openedTheirs()
    var row = try #require(app.olderShops().first)
    row.tickets[0].label = ""
    #expect(AppModel.olderLines(row).contains("\(row.tickets[0].number) \(T("garment.trousers"))"))
  }

  @Test func useThisShopHereBringsTheGuestTicketsBackUnderTheAccountShop() async throws {
    let app = await openedTheirs()
    let account = try #require(app.shop)
    let row = try #require(app.olderShops().first)
    #expect(app.useOlderShop(row.name))
    #expect(app.tickets.map(\.label) == ["Mine"])
    let shop = try #require(app.shop)
    #expect(shop.shopId == account.shopId && shop.createdAt == account.createdAt)
    #expect(shop.shopName == "" && shop.updatedAt >= account.updatedAt)
    #expect(app.workspace.all("shop", as: Shop.self).count == 1)
    // The shop that was in use is now the only kept file, and it holds the account's ticket.
    let rows = app.olderShops()
    #expect(rows.count == 1 && rows.first?.name != row.name && rows.first?.tickets.map(\.label) == ["Theirs"])
    // Every put back record waits to go up to the account in use.
    let mine = try #require(app.tickets.first)
    #expect(app.unsynced.contains("ticket/\(mine.id)") && app.unsynced.contains("shop/\(shop.shopId)"))
  }

  @Test func twoKeepsInTheSameMillisecondBothStay() async throws {
    let app = link.rig()
    #expect(app.archiveWorkspace(at: 1_795_000_000_000) && app.archiveWorkspace(at: 1_795_000_000_000))
    #expect(try folderFiles(app).filter { $0.hasPrefix("workspace-") }.count == 2)
    #expect(app.olderShops().count == 2)
  }

  @Test func aFileThatDoesNotReadAndTheOwnerParkAreLeftOutAndLeftInPlace() async throws {
    let app = await openedTheirs()
    let folder = app.workspace.url.deletingLastPathComponent()
    try Data("not json".utf8).write(to: folder.appending(path: "workspace-1.json"))
    try Data("{}".utf8).write(to: folder.appending(path: "owner-abc.json"))
    #expect(app.olderShops().count == 1)
    #expect(try folderFiles(app).contains("workspace-1.json"))
  }

  @Test func noOlderShopsSaysSo() {
    let app = link.rig()
    #expect(app.olderShops().isEmpty)
    #expect(T("s15.olderNone") != "s15.olderNone")
  }

  @Test func theNotesAreInTheStrings() {
    for k in ["s21.openItNote", "s21.moveNote", "s15.useExistingNote", "s15.olderShops", "s15.olderUse", "s15.olderUseNote", "s15.olderUseFailed"] {
      #expect(T(k) != k, "\(k)")
    }
  }

  @Test func theOlderShopViewFitsA320PointScreen() async throws {
    let app = await openedTheirs()
    let row = try #require(app.olderShops().first)
    let width: CGFloat = 288
    let host = UIHostingController(rootView: OlderShopDetail(shop: row, use: {}, cancel: {}).frame(width: width))
    let size = host.sizeThatFits(in: CGSize(width: width, height: .greatestFiniteMagnitude))
    #expect(size.width <= width && size.height > 0)
  }
}
