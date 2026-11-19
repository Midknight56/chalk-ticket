import Foundation
import os

/// The app's error log for model runs (R-48, as Android's RunTrace): a known fallback writes one line to the system log,
/// and to the service's own listener when a test sets one.
enum RunTrace {
  static func add(_ line: String, _ listener: ((String) -> Void)?) {
    AppModel.log.error("\(line, privacy: .public)")
    listener?(line)
  }
}
