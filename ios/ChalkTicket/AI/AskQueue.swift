import Foundation
import HybridKit
import Observation

/// One What goes up question: the exact text, and the answer that lets the waiting call go on.
struct Ask: Identifiable {
  var id = UUID()
  let owner: String
  let text: String
  let answer: (WhatGoesUp.Decision) -> Void
  var canRemember = false
  var remember: () -> Void = {}
  /// Spec line 3439: the repair template a read may send once more after this text (spec 5d). Nil for other features.
  var repair: String?
}

/// Every What goes up question of the app (spec 5, S17), in one line: a read and a copy, or two reads, each wait their
/// turn. The sheet shows the first; every question gets exactly one answer, so no call is left waiting.
@MainActor @Observable
final class AskQueue {
  /// The kit's sheet memory: receipts and the copy's "Do not show this again".
  let memory: WhatGoesUp?

  init(memory: WhatGoesUp? = nil) { self.memory = memory }

  /// The model feature each asker sends as (shared/rules/models.allow.json ids).
  static let features = ["read": "c4_read_whole", "second": "c5_second", "prices": "c6_prices", "copy": "c7_copy"]

  /// Spec C 16.A7: only C7, the customer copy, may stop asking. The read, the second reader and the price list never
  /// keep a standing yes: a Send is a receipt for that exact text.
  static func memory(_ defaults: UserDefaults) -> WhatGoesUp {
    WhatGoesUp(store: UserDefaultsStore(defaults, prefix: "chalk-ticket."), canRemember: { $0 == "c7_copy" })
  }

  /// 18.9: a saved job rebuilds its text when it runs. True when that text has no receipt, so the sheet must show.
  func needsSheet(_ text: String, from owner: String) async -> Bool {
    guard let memory, let feature = Self.features[owner] else { return true }
    return await memory.needsSheet(for: CloudPayload(feature: feature, text: text))
  }

  private(set) var pending: [Ask] = []
  var current: Ask? { pending.first }

  func ask(_ text: String, from owner: String, repair: String? = nil) async -> WhatGoesUp.Decision {
    let payload = Self.features[owner].map { CloudPayload(feature: $0, text: text) }
    var canRemember = false
    if let memory, let payload {
      // The same exact text with its receipt, or a copy the person stopped asking for, goes on with no sheet.
      guard await memory.needsSheet(for: payload) else { return .send }
      canRemember = await memory.canRemember(feature: payload.feature)
    }
    let d = await show(text, owner: owner, canRemember: canRemember, repair: repair)
    if let memory, let payload, d.decision == .send {
      await memory.approve(payload)
      if d.remember { await memory.setSkipSheet(true, feature: payload.feature) }
    }
    return d.decision
  }

  private func show(_ text: String, owner: String, canRemember: Bool, repair: String?) async -> (decision: WhatGoesUp.Decision, remember: Bool) {
    await withCheckedContinuation { c in
      let id = UUID()
      let settle: (WhatGoesUp.Decision, Bool) -> Void = { [weak self] d, remember in
        guard let self, self.pending.contains(where: { $0.id == id }) else { return }
        self.pending.removeAll { $0.id == id }
        c.resume(returning: (d, remember))
      }
      pending.append(Ask(id: id, owner: owner, text: text, answer: { settle($0, false) }, canRemember: canRemember,
                         remember: { settle(.send, canRemember) }, repair: repair))
    }
  }

}
