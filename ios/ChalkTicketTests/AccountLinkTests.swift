import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// A Google and Apple link with scripted answers, and the other account's shop.
final class FakeLinker: AccountLinker {
  var google: LinkAnswer = .linked(email: "avery@example.com")
  var apple: LinkAnswer = .linked(email: nil)
  var tree: ShopTree?
  var switchWorks = true
  private(set) var appleTokens: [AppleToken] = []
  private(set) var switched = false
  private(set) var signedOut = false
  func linkGoogle() async -> LinkAnswer { google }
  func linkApple(_ token: AppleToken) async -> LinkAnswer {
    appleTokens.append(token)
    return apple
  }
  func peekShop(_ handle: LinkHandle) async -> ShopTree? { tree }
  func signInWith(_ handle: LinkHandle) async -> Bool {
    switched = switchWorks
    return switchWorks
  }
  func signOut() async { signedOut = true }
}

/// CH-IOS-GAPS 23 (spec C 16.A8, 16.A13, S15 line 3497; web accountShop.ts, Android AccountShop.kt and
/// LinkAndUsageFlowTest): Link this shop with Google or Apple; when that account has a shop, Open it (this device's
/// tickets are kept as a file first) or Move tickets (the count first, then only what the account lacks is added).
@MainActor
struct AccountLinkTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-link-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-link-\(UUID().uuidString)")!
  let linker = FakeLinker()

  func rig() -> AppModel {
    let app = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible },
                       backend: FakeBackend([], availability: .deviceNotEligible), account: MemoryChalkAccount())
    app.signal.forcedOffline = false
    app.linker = linker
    app.startShop(unit: .cm, currency: "USD")
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "Mine", due: "2026-11-20", rush: false, customerRef: nil)
    app.saveTicket(t)
    return app
  }

  func theirs(_ app: AppModel) -> ShopTree {
    var shop = try! JSONValue(data: JSONEncoder().encode(app.shop!)).objectValue!
    shop["shopName"] = .string("Their shop")
    let t = app.makeTicket(number: "0900", garment: .dress, label: "Theirs", due: "2026-12-01", rush: false, customerRef: nil)
    let tj = try! JSONValue(data: JSONEncoder().encode(t))
    return ShopTree(shop: .object(shop), tickets: [tj], fittings: [:], versions: [:], priceRows: [])
  }

  func counts(_ app: AppModel) -> [String: Int] { app.usage.pending.filter { $0.key.hasPrefix("link_") } }

  @Test func aGoogleLinkThatWorksIsDoneAndShowsTheEmail() async {
    let app = rig()
    await app.link.link()
    #expect(app.link.view == .done)
    #expect(app.linkedEmail == "avery@example.com")
    #expect(counts(app) == ["link_start": 1, "link_end": 1])
  }

  @Test func aCancelledPickerSaysTheSignInDidNotFinishAndCountsAFail() async {
    let app = rig()
    linker.google = .cancelled
    await app.link.link()
    #expect(app.link.view == .cancelled && counts(app) == ["link_start": 1, "link_fail": 1])
    #expect(T("s15.linkCancelled") != "s15.linkCancelled")
  }

  @Test func aFailedLinkSaysSo() async {
    let app = rig()
    linker.google = .failed
    await app.link.link()
    #expect(app.link.view == .failed && app.linkedEmail == nil)
  }

  @Test func openItKeepsAFileThenLoadsThatShop() async throws {
    let app = rig()
    linker.google = .inUse(LinkHandle("other"))
    linker.tree = theirs(app)
    await app.link.link()
    #expect(app.link.view == .inUse)
    await app.link.openIt()
    #expect(app.link.view == .done && linker.switched)
    #expect(app.tickets.map(\.label) == ["Theirs"])
    #expect(app.shop?.shopName == "Their shop")
    let files = try FileManager.default.contentsOfDirectory(atPath: app.workspace.url.deletingLastPathComponent().path)
    let archive = try #require(files.first { $0.hasPrefix("workspace-") })
    let kept = try String(contentsOf: app.workspace.url.deletingLastPathComponent().appending(path: archive), encoding: .utf8)
    #expect(kept.contains("Mine"))
    #expect(counts(app)["link_end"] == 1)
  }

  @Test func moveTicketsShowsTheCountThenAddsOnlyWhatTheAccountLacks() async {
    let app = rig()
    linker.google = .inUse(LinkHandle("other"))
    linker.tree = theirs(app)
    await app.link.link()
    app.link.move()
    #expect(app.link.view == .movePreview(1))
    app.link.keep()
    #expect(app.link.view == .inUse && !linker.switched)
    app.link.move()
    await app.link.confirmMove()
    #expect(app.link.view == .done)
    #expect(Set(app.tickets.map(\.label)) == ["Mine", "Theirs"])
    let mine = app.tickets.first { $0.label == "Mine" }!
    #expect(app.unsynced.contains("ticket/\(mine.id)"))
  }

  @Test func aFailedReadOrSwitchLeavesThisDeviceAsItWas() async {
    let app = rig()
    linker.google = .inUse(LinkHandle("other"))
    linker.tree = nil
    await app.link.link()
    await app.link.openIt()
    #expect(app.link.view == .openFailed && !linker.switched)
    #expect(app.tickets.map(\.label) == ["Mine"])
    #expect(counts(app)["link_fail"] == 1)
  }

  @Test func useAnExistingShopOpensItAtOnce() async {
    let app = rig()
    linker.google = .inUse(LinkHandle("other"))
    linker.tree = theirs(app)
    await app.link.useExisting()
    #expect(app.link.view == .done && app.tickets.map(\.label) == ["Theirs"])
  }

  @Test func signInWithAppleUsesTheSameSteps() async {
    let app = rig()
    let token = AppleToken(idToken: "id", rawNonce: "n", fullName: nil)
    await app.link.linkApple(.token(token))
    #expect(linker.appleTokens == [token] && app.link.view == .done)
    linker.apple = .inUse(LinkHandle("other"))
    await app.link.linkApple(.token(token))
    #expect(app.link.view == .inUse)
    await app.link.linkApple(.cancelled)
    #expect(app.link.view == .cancelled && linker.appleTokens.count == 2)
  }

  @Test func theNonceIsSentAsItsSha256() {
    #expect(AppleNonce.sha256("abc") == "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
    let n = AppleNonce.make()
    #expect(n.count == 32 && n != AppleNonce.make())
  }

  @Test func signOutAsksWhenWorkWaitsThenSignsOut() async {
    let app = rig()
    #expect(app.signOutAsks)
    await app.signOut()
    #expect(linker.signedOut && !app.signedIn && app.linkedEmail == nil)
    #expect(app.tickets.map(\.label) == ["Mine"])
  }
}
