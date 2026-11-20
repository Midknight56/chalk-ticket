import ChalkLogic
import CryptoKit
import Foundation
import HybridKit
import Observation

/// The other sign in's credential while the person picks. Only the Firebase side reads what it holds.
struct LinkHandle: @unchecked Sendable {
  let value: Any
  init(_ value: Any) { self.value = value }
}

/// What a Google or Apple link answered (web accountShop.ts LinkAnswer).
enum LinkAnswer {
  case linked(email: String?)
  case cancelled
  case failed
  /// That account already has its own shop.
  case inUse(LinkHandle)
}

/// What the Sign in with Apple sheet gave: the ID token and the nonce it was asked with.
struct AppleToken: Equatable {
  let idToken: String
  let rawNonce: String
  let fullName: PersonNameComponents?
}

/// How the Sign in with Apple sheet ended.
enum AppleAnswer: Equatable {
  case token(AppleToken)
  case cancelled
  case failed
}

/// Another account's shop as read from Firestore (customers never leave a device, so none are here).
struct ShopTree {
  var shop: JSONValue?
  var tickets: [JSONValue]
  var fittings: [String: [JSONValue]]
  var versions: [String: [JSONValue]]
  var priceRows: [JSONValue]
}

/// The Google and Apple sign ins (AccountLinkFirebase.swift, a fake in tests).
protocol AccountLinker: AnyObject {
  /// Shows the Google picker and links the answer to the sign in in use.
  func linkGoogle() async -> LinkAnswer
  /// Links the Sign in with Apple answer to the sign in in use (iPhone only, spec C 16.A13).
  func linkApple(_ token: AppleToken) async -> LinkAnswer
  /// Reads the other account's shop without leaving this sign in. Nil when the sign in or the read fails.
  func peekShop(_ handle: LinkHandle) async -> ShopTree?
  /// Signs in as the other account. False when that failed.
  func signInWith(_ handle: LinkHandle) async -> Bool
  /// Signs out of the account, Google and Apple on this iPhone.
  func signOut() async
}

/// What S15 shows after "Link this shop" (Android AccountShop.kt LinkView).
enum LinkView: Equatable {
  case idle, busy, done, failed
  /// The person closed the Google or Apple sheet: "Google sign in did not finish."
  case cancelled
  /// "This account has a shop. Open it, or move this device's tickets into it?"
  case inUse
  /// "{n} tickets will move." with Move tickets and Cancel.
  case movePreview(Int)
  /// "That shop did not open. The tickets on this device are still here."
  case openFailed

  /// The open question or the move count is on screen.
  var isQuestion: Bool {
    switch self {
    case .inUse, .movePreview: true
    default: false
    }
  }
}

/// Firebase checks the raw nonce against the SHA-256 the Apple request carried.
enum AppleNonce {
  static func make() -> String {
    let letters = Array("0123456789ABCDEFGHIJKLMNOPQRSTUVXYZabcdefghijklmnopqrstuvwxyz-._")
    var rng = SystemRandomNumberGenerator()
    return String((0..<32).map { _ in letters[Int(rng.next(upperBound: UInt(letters.count)))] })
  }

  static func sha256(_ s: String) -> String { SHA256.hash(data: Data(s.utf8)).map { String(format: "%02x", $0) }.joined() }
}

/// Link this shop, Use an existing shop and the "This account has a shop" choice (spec C 16.A8, S15 line 3497; web
/// accountShop.ts, Android AccountShop.kt LinkFlow).
@MainActor @Observable
final class LinkFlow {
  @ObservationIgnored unowned let app: AppModel
  private(set) var view: LinkView = .idle
  @ObservationIgnored private var handle: LinkHandle?

  init(app: AppModel) { self.app = app }

  /// "Link this shop" with Google.
  func link() async {
    app.usage.count("link_start")
    view = .busy
    answered(await app.linker?.linkGoogle() ?? .failed)
  }

  /// Sign in with Apple, on iPhone only: the same steps as Google.
  func linkApple(_ answer: AppleAnswer) async {
    app.usage.count("link_start")
    view = .busy
    switch answer {
    case let .token(token): answered(await app.linker?.linkApple(token) ?? .failed)
    case .cancelled: answered(.cancelled)
    case .failed: answered(.failed)
    }
  }

  private func answered(_ r: LinkAnswer) {
    switch r {
    case let .linked(email):
      app.linkedEmail = email ?? app.linkedEmail
      view = .done
      app.usage.count("link_end")
    case let .inUse(h):
      handle = h
      view = .inUse
    case .cancelled:
      app.usage.count("link_fail")
      view = .cancelled
    case .failed:
      app.usage.count("link_fail")
      view = .failed
    }
  }

  /// "Use an existing shop": the same Google step; when that account has a shop, it opens at once.
  func useExisting() async {
    await link()
    if view == .inUse { await openIt() }
  }

  /// "Open it": that shop loads; this device's tickets are kept as a file first.
  func openIt() async { await switchTo(move: false) }

  /// "Move tickets": the count first, before anything switches.
  func move() { view = .movePreview(app.tickets.count) }

  /// Cancel at the count: back to the choice, nothing changed.
  func keep() { view = .inUse }

  func confirmMove() async { await switchTo(move: true) }

  /// The other shop is read and the workspace kept as a file before the switch, so a failed step leaves this device as
  /// it was.
  private func switchTo(move: Bool) async {
    view = .busy
    guard let linker = app.linker, let h = handle, let tree = await linker.peekShop(h), app.archiveWorkspace(),
          await linker.signInWith(h), app.adopt(tree, move: move) else {
      app.usage.count("link_fail")
      view = .openFailed
      return
    }
    handle = nil
    // The adopted shop is the signed in user's own: no other owner's work to keep aside.
    if let uid = await app.account?.signIn() { app.defaults.set(uid, forKey: AppModel.ownerKey) }
    app.signedIn = true
    app.usage.count("link_end")
    view = .done
    Task { await app.syncNow() }
  }
}

extension AppModel {
  static let shopKinds = ["shop", "ticket", "fitting", "version", "price-row"]

  /// Keeps this device's workspace as a file beside it (Android archiveWorkspace), listed in Older shops. Two keeps in
  /// the same millisecond take the next free number, so neither is written over. False when it could not be written.
  func archiveWorkspace(at ms: Int = Int(Date().timeIntervalSince1970 * 1000)) -> Bool {
    let folder = workspace.url.deletingLastPathComponent()
    var n = ms
    while FileManager.default.fileExists(atPath: folder.appending(path: "workspace-\(n).json").path) { n += 1 }
    let url = folder.appending(path: "workspace-\(n).json")
    do {
      try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
      try Data(JSONValue.object(workspace.records).serialized().utf8).write(to: url, options: [.atomic, .completeFileProtection])
      return true
    } catch {
      return false
    }
  }

  /// Puts the other account's shop on this device. Open it: only that shop (drafts of other tickets go). Move: this
  /// device's records it lacks stay and wait to go up; a record on both sides takes the account's copy.
  func adopt(_ tree: ShopTree, move: Bool) -> Bool {
    let before = Set(workspace.records.keys.filter { Self.shopKinds.contains(String($0.prefix { $0 != "/" })) })
    var puts: [(kind: String, id: String, value: any Encodable)] = []
    let oldShop = workspace.records.keys.first { $0.hasPrefix("shop/") }
    if let s = tree.shop, let id = s["shopId"]?.stringValue { puts.append(("shop", id, RawRecord(value: s))) }
    for t in tree.tickets {
      guard let tid = t["id"]?.stringValue else { continue }
      puts.append(("ticket", tid, RawRecord(value: t)))
      for f in tree.fittings[tid] ?? [] { if let id = f["id"]?.stringValue { puts.append(("fitting", "\(tid)/\(id)", RawRecord(value: f))) } }
      for v in tree.versions[tid] ?? [] { if let id = v["id"]?.stringValue { puts.append(("version", "\(tid)/\(id)", RawRecord(value: v))) } }
    }
    for p in tree.priceRows { if let id = p["id"]?.stringValue { puts.append(("price-row", id, RawRecord(value: p))) } }
    let theirs = Set(puts.map { "\($0.kind)/\($0.id)" })
    do {
      if !move {
        for key in before where !(key.hasPrefix("shop/") && tree.shop == nil) && !theirs.contains(key) {
          let kind = String(key.prefix { $0 != "/" })
          try workspace.remove(kind, String(key.dropFirst(kind.count + 1)))
        }
      }
      if !puts.isEmpty { try workspace.put(puts) }
    } catch {
      lastError = String(describing: error)
      reload()
      return false
    }
    if move {
      saveUnsynced(before.subtracting(theirs))
    } else {
      saveUnsynced(tree.shop == nil ? Set([oldShop].compactMap { $0 }) : [])
    }
    reload()
    revision += 1
    return true
  }

  /// Something waits to go up: Sign out asks first (s15.signOutAsk).
  var signOutAsks: Bool { !unsynced.isEmpty }

  /// "Keep work on this device and sign out": the work stays here; the account signs out.
  func signOut() async {
    await linker?.signOut()
    signedIn = false
    linkedEmail = nil
  }
}
