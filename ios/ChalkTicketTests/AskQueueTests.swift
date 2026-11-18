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
