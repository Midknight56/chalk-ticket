import Foundation

/// The hosted policy page, made by the web build from PRIVACY.md (firebase.json /privacy).
nonisolated enum Privacy {
  static let url = URL(string: "https://chalk-ticket-mk.web.app/privacy")
  /// About's "The code", as Android CODE_URL.
  static let codeURL = URL(string: "https://github.com/Midknight56/chalk-ticket")
}
