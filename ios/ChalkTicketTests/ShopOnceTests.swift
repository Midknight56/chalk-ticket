import ChalkLogic
import Foundation
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// A shop is started once (web shop-once.test.ts): startShop reads the store again and is refused when a shop is
/// saved, so the first run screen shown again opens the saved shop instead of writing a new one over it.
@MainActor
struct ShopOnceTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-once-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-once-\(UUID().uuidString)")!

  func rig() -> AppModel {
    AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible }, backend: FakeBackend([], availability: .deviceNotEligible))
  }

  @Test func aSecondStartKeepsTheSavedShop() throws {
    let app = rig()
    #expect(app.startShop(unit: .cm, currency: "CAD"))
    let first = try #require(app.shop)
    #expect(!app.startShop(unit: .in, currency: "USD"))
    #expect(app.shop == first)
    #expect(app.workspace.all("shop", as: Shop.self).map(\.shopId) == [first.shopId])
  }

  @Test func aShopSavedOutsideThisModelIsOpenedNotReplaced() throws {
    let app = rig()
    #expect(app.startShop(unit: .cm, currency: "CAD"))
    let saved = try #require(app.shop)
    app.shop = nil
    app.firstRunDone = false
    #expect(!app.startShop(unit: .in, currency: "USD"))
    #expect(app.shop?.shopId == saved.shopId && app.firstRunDone)
    #expect(app.workspace.all("shop", as: Shop.self).count == 1)
  }
}
