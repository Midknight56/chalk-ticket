import Foundation
import HybridKit
import Observation

/// One What goes up question: the exact text, and the answer that lets the waiting call go on.
struct Ask: Identifiable {
  var id = UUID()
  let owner: String
  let text: String
  let answer: (WhatGoesUp.Decision) -> Void
}

/// Every What goes up question of the app (spec 5, S17), in one line: a read and a copy, or two reads, each wait their
/// turn. The sheet shows the first; every question gets exactly one answer, so no call is left waiting.
@MainActor @Observable
final class AskQueue {
  private(set) var pending: [Ask] = []
  var current: Ask? { pending.first }

  func ask(_ text: String, from owner: String) async -> WhatGoesUp.Decision {
    await withCheckedContinuation { c in
      let id = UUID()
      pending.append(Ask(id: id, owner: owner, text: text) { [weak self] d in
        guard let self, self.pending.contains(where: { $0.id == id }) else { return }
        self.pending.removeAll { $0.id == id }
        c.resume(returning: d)
      })
    }
  }
}
