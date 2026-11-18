import AuthenticationServices
import FirebaseAuth
import FirebaseCore
import FirebaseFirestore
import Foundation
import GoogleSignIn
import HybridKit
import HybridKitFirebase
import UIKit

/// The Google picker comes back to the app on the config's REVERSED_CLIENT_ID (tools/google-url-scheme.sh).
enum GoogleSignInReturn {
  static func handle(_ url: URL) { _ = GIDSignIn.sharedInstance.handle(url) }
}

/// Link this shop on Firebase, as the Android kit's `linkGoogle`, `peekShop` and `signInWith`: the Google picker or the
/// Apple sheet gives an ID token, which is linked to the sign in in use. When that account already has its own sign in,
/// its credential comes back so the app can read that shop and let the person pick.
final class FirebaseAccountLinker: AccountLinker {
  func linkGoogle() async -> LinkAnswer {
    guard let clientID = FirebaseApp.app()?.options.clientID, let top = Self.topController() else { return .failed }
    GIDSignIn.sharedInstance.configuration = GIDConfiguration(clientID: clientID)
    let result: GIDSignInResult
    do {
      result = try await GIDSignIn.sharedInstance.signIn(withPresenting: top)
    } catch {
      return (error as NSError).code == GIDSignInError.canceled.rawValue ? .cancelled : .failed
    }
    guard let idToken = result.user.idToken?.tokenString else { return .failed }
    let credential = GoogleAuthProvider.credential(withIDToken: idToken, accessToken: result.user.accessToken.tokenString)
    return await link(credential, email: result.user.profile?.email)
  }

  func linkApple(_ token: AppleToken) async -> LinkAnswer {
    await link(OAuthProvider.appleCredential(withIDToken: token.idToken, rawNonce: token.rawNonce, fullName: token.fullName), email: nil)
  }

  private func link(_ credential: AuthCredential, email: String?) async -> LinkAnswer {
    if Auth.auth().currentUser == nil { _ = await FirebaseBase.signInQuietly() }
    guard let user = Auth.auth().currentUser else { return .failed }
    do {
      let r = try await user.link(with: credential)
      return .linked(email: email ?? r.user.email)
    } catch {
      let ns = error as NSError
      guard ns.code == AuthErrorCode.credentialAlreadyInUse.rawValue else { return .failed }
      return .inUse(LinkHandle(ns.userInfo[AuthErrorUserInfoUpdatedCredentialKey] as? AuthCredential ?? credential))
    }
  }

  /// Reads the other shop from a second Firebase app with a memory only cache, deleted after (Android `peekShop`).
  func peekShop(_ handle: LinkHandle) async -> ShopTree? {
    guard let credential = handle.value as? AuthCredential, let options = FirebaseApp.app()?.options else { return nil }
    let name = "inspect\(Int(Date().timeIntervalSince1970 * 1000))"
    FirebaseApp.configure(name: name, options: options)
    guard let side = FirebaseApp.app(name: name) else { return nil }
    defer { side.delete { _ in } }
    do {
      let uid = try await Auth.auth(app: side).signIn(with: credential).user.uid
      let db = Firestore.firestore(app: side)
      let settings = FirestoreSettings()
      settings.cacheSettings = MemoryCacheSettings()
      db.settings = settings
      let base = "shops/\(uid)"
      func docs(_ path: String) async throws -> [JSONValue] {
        try await db.collection(path).getDocuments(source: .server).documents.map { FirestoreChalkAccount.fromCloud($0.data()) }
      }
      let shopDoc = try await db.document(base).getDocument(source: .server)
      var tree = ShopTree(shop: shopDoc.data().map { FirestoreChalkAccount.fromCloud($0) }, tickets: try await docs("\(base)/tickets"),
                          fittings: [:], versions: [:], priceRows: try await docs("\(base)/priceRows"))
      for t in tree.tickets {
        guard let id = t["id"]?.stringValue else { continue }
        tree.fittings[id] = try await docs("\(base)/tickets/\(id)/fittings")
        tree.versions[id] = try await docs("\(base)/tickets/\(id)/versions")
      }
      return tree
    } catch {
      return nil
    }
  }

  func signInWith(_ handle: LinkHandle) async -> Bool {
    guard let credential = handle.value as? AuthCredential else { return false }
    return (try? await Auth.auth().signIn(with: credential)) != nil
  }

  func signOut() async {
    GIDSignIn.sharedInstance.signOut()
    try? Auth.auth().signOut()
  }

  private static func topController() -> UIViewController? {
    let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
    var top = scene?.keyWindow?.rootViewController
    while let next = top?.presentedViewController { top = next }
    return top
  }
}

extension AppleAnswer {
  /// The Apple sheet's result: a token with the nonce it was asked with, or why there is none.
  static func from(_ result: Result<ASAuthorization, any Error>, nonce: String) -> AppleAnswer {
    switch result {
    case let .success(auth):
      guard let c = auth.credential as? ASAuthorizationAppleIDCredential, let data = c.identityToken,
            let token = String(data: data, encoding: .utf8), !nonce.isEmpty else { return .failed }
      return .token(AppleToken(idToken: token, rawNonce: nonce, fullName: c.fullName))
    case let .failure(error):
      return (error as? ASAuthorizationError)?.code == .canceled ? .cancelled : .failed
    }
  }
}
