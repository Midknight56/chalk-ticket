import Foundation
import HybridKit
import Testing
@testable import Chalk_Ticket

/// Two What goes up questions at once (CH-IOS-GAPS 9.1; Android and web fixed the same day): a read and a copy, or two
/// reads, each wait their turn. One sheet at a time, and every question gets its answer, so no call hangs.
@MainActor
struct AskQueueTests {
  @Test func twoAsksAtOnceEachGetTheirAnswerInTurn() async {
    let q = AskQueue()
    var answers: [String: WhatGoesUp.Decision] = [:]
    Task { answers["read"] = await q.ask("read text", from: "read") }
    Task { answers["copy"] = await q.ask("copy text", from: "copy") }
    for _ in 0..<100 where q.pending.count < 2 { try? await Task.sleep(for: .milliseconds(5)) }
    #expect(q.pending.count == 2, "both questions wait")
    #expect(q.current?.text == "read text", "the first question shows first")
    q.current?.answer(.send)
    for _ in 0..<100 where q.current?.text != "copy text" { try? await Task.sleep(for: .milliseconds(5)) }
    #expect(q.current?.text == "copy text", "then the second")
    q.current?.answer(.notNow)
    // Waits at most 1 second: a question left with no answer fails here instead of hanging the run.
    for _ in 0..<200 where answers.count < 2 { try? await Task.sleep(for: .milliseconds(5)) }
    #expect(answers == ["read": .send, "copy": .notNow], "both calls went on; none hangs")
    #expect(q.pending.isEmpty)
  }

  @Test func aSecondAnswerToTheSameQuestionDoesNothing() async {
    let q = AskQueue()
    var got: [WhatGoesUp.Decision] = []
    Task { got.append(await q.ask("text", from: "read")) }
    for _ in 0..<100 where q.current == nil { try? await Task.sleep(for: .milliseconds(5)) }
    let ask = q.current
    ask?.answer(.send)
    ask?.answer(.notNow)
    for _ in 0..<100 where got.isEmpty { try? await Task.sleep(for: .milliseconds(5)) }
    #expect(got == [.send])
  }
}

/// Spec C 16.A7 and line 3441 (kit WhatGoesUp canRemember and receipts): the read, the second reader and the price
/// list never keep a standing yes; a Send is a receipt for that exact text (and account), so one changed character
/// asks again. Only C7, the customer copy, may offer "Do not show this again".
@MainActor
struct AskReceiptTests {
  let defaults = UserDefaults(suiteName: "chalk-receipt-\(UUID().uuidString)")!

  func queue() -> AskQueue { AskQueue(memory: AskQueue.memory(defaults)) }

  /// Answers the question when one shows; true when a sheet showed.
  func ask(_ q: AskQueue, _ text: String, _ owner: String, _ d: WhatGoesUp.Decision = .send, remember: Bool = false) async -> (WhatGoesUp.Decision, Bool) {
    var shown = false
    let t = Task { await q.ask(text, from: owner) }
    for _ in 0..<40 {
      if let a = q.current {
        shown = true
        #expect(a.canRemember == (owner == "copy"))
        if remember { a.remember() } else { a.answer(d) }
        // A question left with no answer would hang the run: after 1 second it is closed and the test fails.
        for _ in 0..<200 where q.pending.contains(where: { $0.id == a.id }) { try? await Task.sleep(for: .milliseconds(5)) }
        if q.pending.contains(where: { $0.id == a.id }) {
          Issue.record("the question got no answer")
          a.answer(.notNow)
        }
        break
      }
      try? await Task.sleep(for: .milliseconds(5))
    }
    return (await t.value, shown)
  }

  @Test func onlyTheCopyCanRemember() async {
    let q = queue()
    #expect(await q.memory?.canRemember(feature: "c7_copy") == true)
    for f in ["c4_read_whole", "c5_second", "c6_prices"] { #expect(await q.memory?.canRemember(feature: f) == false) }
  }

  @Test func aSendIsBoundToTheExactTextAndOneChangedCharacterAsksAgain() async {
    let q = queue()
    #expect(await ask(q, "Shorten hem 2 cm", "read") == (.send, true))
    #expect(await ask(q, "Shorten hem 2 cm", "read") == (.send, false))
    #expect(await ask(q, "Shorten hem 2 cm!", "read").1)
    // Bound to the feature too: the same text for the second reader asks.
    #expect(await ask(q, "Shorten hem 2 cm", "second").1)
    // Not this time keeps no receipt.
    #expect(await ask(q, "List A", "prices", .notNow) == (.notNow, true))
    #expect(await ask(q, "List A", "prices", .notNow).1)
  }

  @Test func theCopyMayStopAskingAndTheReadNever() async {
    let q = queue()
    #expect(await ask(q, "1. Shorten hem", "copy", remember: true) == (.send, true))
    #expect(await ask(q, "2. Other text", "copy") == (.send, false))
    // A restart keeps it.
    #expect(await ask(queue(), "3. More", "copy") == (.send, false))
    #expect(await ask(q, "read text", "read", remember: true) == (.send, true))
    #expect(await ask(q, "other read text", "read").1)
  }
}
