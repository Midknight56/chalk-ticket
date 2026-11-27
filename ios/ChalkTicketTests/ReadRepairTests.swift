import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 20.1 to 20.4 (spec 5c, 5d, lines 3439 and 3815; web read.ts and sheet.ts, Android Core.kt readParts and
/// ReadRepairTest). A quote not in the note gets one repair turn on the same side: the read prompt, a blank line, then
/// repair.txt with {N} and {LIST} filled. An answer that breaks on decode is asked once more, then its chunk gets no
/// line. A refusal is never asked again or repaired. The read's What goes up sheet shows the repair template.
@MainActor
struct ReadRepairTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-repair-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-repair-\(UUID().uuidString)")!
  static let note = "Take in waist 2 cm."
  static let waist = ReadServiceTests.waist
  static let stray = ReadServiceTests.stray

  func rig(device: Bool = true) -> (AppModel, FakeBackend, Ticket, Fitting) {
    let fake = FakeBackend([], availability: device ? .available : .deviceNotEligible)
    let app = AppModel(folder: folder, defaults: defaults, availability: { device ? .available : .deviceNotEligible }, backend: fake)
    app.remote.set(KitConfig.cloudEnabledKey, "true")
    app.config.markFetched()
    app.startShop(unit: .cm, currency: "CAD")
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-11-20", rush: false, customerRef: nil)
    app.saveTicket(t)
    let f = app.newFitting(t, note: Self.note)
    app.saveFitting(t, f)
    return (app, fake, t, f)
  }

  func saved(_ app: AppModel, _ t: Ticket, _ f: Fitting) -> Fitting { app.fittings(t.id).first { $0.id == f.id }! }

  func answerSheet(_ app: AppModel, _ d: WhatGoesUp.Decision) async {
    for _ in 0..<200 {
      if let ask = app.read.ask { ask.answer(d); return }
      try? await Task.sleep(for: .milliseconds(10))
    }
    Issue.record("the What goes up sheet never showed")
  }

  static func repairFor(_ quotes: [String], _ app: AppModel) -> String {
    app.read.repairText.replacingOccurrences(of: "{N}", with: "\(quotes.count)")
      .replacingOccurrences(of: "{LIST}", with: quotes.map { "- \"\($0)\"" }.joined(separator: "\n"))
  }

  // MARK: 20.1 the repair turn

  @Test func theRepairTurnSendsTheReadPromptThenTheFailedQuotes() async {
    let (app, fake, t, f) = rig()
    fake.push(.answer(ReadServiceTests.wire([Self.stray]), source: .onDevice))
    fake.push(.answer(ReadServiceTests.wire([Self.waist]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(fake.requests.count == 2)
    let first = fake.requests[0].prompt
    let expected = first + "\n\n" + Self.repairFor(["not in the note at all"], app)
    #expect(fake.requests.count == 2 && fake.requests[1].prompt == expected)
    #expect(fake.requests.allSatisfy { $0.route == .device })
    let s = saved(app, t, f)
    #expect(s.lines.count == 1 && s.lines.first?.quote == "Take in waist 2 cm")
  }

  @Test func theRepairTextIsTheTemplateWithTheFailedCount() {
    let (app, _, _, _) = rig()
    #expect(Self.repairFor(["a", "b"], app).hasPrefix("2 of your lines failed a check. These quotes are not in the note:\n- \"a\"\n- \"b\"\nAnswer again"))
  }

  @Test func aFailedRepairCallKeepsTheFirstAnswer() async {
    let (app, fake, t, f) = rig()
    fake.push(.answer(ReadServiceTests.wire([Self.waist, Self.stray]), source: .onDevice))
    fake.push(.fail(.other))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(fake.requests.count == 2)
    let s = saved(app, t, f)
    #expect(s.lines.count == 1)
    #expect(s.dropped?.contains { $0.reason == "quote_not_in_note" } == true)
  }

  @Test func theRepairIsOncePerChunk() async {
    let (app, fake, t, f) = rig()
    fake.push(.answer(ReadServiceTests.wire([Self.stray]), source: .onDevice))
    fake.push(.answer(ReadServiceTests.wire([Self.stray]), source: .onDevice))
    fake.push(.answer(ReadServiceTests.wire([Self.waist]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(fake.requests.count == 2)
    #expect(saved(app, t, f).lines.isEmpty)
  }

  @Test func aGoodAnswerHasNoRepairTurn() async {
    let (app, fake, t, f) = rig()
    fake.push(.answer(ReadServiceTests.wire([Self.waist]), source: .onDevice))
    fake.push(.answer(ReadServiceTests.wire([Self.waist]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(fake.requests.count == 1)
  }

  // MARK: 20.2 a broken answer is asked once more

  @Test func aBrokenAnswerIsAskedOnceMore() async {
    let (app, fake, t, f) = rig()
    fake.push(.fail(.badOutput))
    fake.push(.answer(ReadServiceTests.wire([Self.waist]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(fake.requests.count == 2)
    #expect(saved(app, t, f).lines.count == 1)
    #expect(app.read.errors[f.id] == nil)
  }

  @Test func twoBrokenAnswersLeaveTheChunkWithNoLineAndTheReadGoesOn() async {
    let (app, fake, t, f) = rig()
    fake.push(.fail(.badOutput))
    fake.push(.fail(.badOutput))
    fake.push(.answer(ReadServiceTests.wire([Self.waist]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(fake.requests.count == 2)
    let s = saved(app, t, f)
    // The fitting counts as read by the device, so R6 boxes the chunk's sentences.
    #expect(s.lines.isEmpty && s.readBy == "device" && s.readAt != nil)
  }

  // MARK: 20.4 a refusal opens manual work

  @Test func aRefusalIsNotAskedAgainOrRepaired() async {
    let (app, fake, t, f) = rig()
    fake.push(.fail(.guardrail))
    fake.push(.answer(ReadServiceTests.wire([Self.waist]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(fake.requests.count == 1)
    let s = saved(app, t, f)
    #expect(s.lines.isEmpty && s.readBy == "device" && s.readAt != nil)
  }

  @Test func aCloudRefusalIsNotAskedAgain() async {
    let (app, fake, t, f) = rig(device: false)
    fake.push(.fail(.guardrail))
    fake.push(.answer(ReadServiceTests.wire([Self.waist]), source: .inCloud, model: "m"))
    app.read.start(t.id, f.id)
    await answerSheet(app, .send)
    await app.read.wait(f.id)
    #expect(fake.requests.count == 1)
    #expect(saved(app, t, f).lines.isEmpty)
  }

  // MARK: 20.3 the sheet shows the repair content

  @Test func theReadSheetShowsTheRepairTemplate() async {
    let (app, fake, t, f) = rig(device: false)
    fake.push(.answer(ReadServiceTests.wire([Self.waist]), source: .inCloud, model: "m"))
    app.read.start(t.id, f.id)
    for _ in 0..<200 where app.read.ask == nil { try? await Task.sleep(for: .milliseconds(10)) }
    let ask = app.read.ask
    let template = (try? String(contentsOf: app.sharedURL.appending(path: "prompts/repair.txt"), encoding: .utf8))?
      .trimmingCharacters(in: .whitespacesAndNewlines)
    #expect(template?.isEmpty == false)
    #expect(ask?.repair == template)
    if let ask {
      #expect(WhatGoesUpSheet(ask: ask).appBytes == ask.text.utf8.count + (template ?? "").utf8.count)
      ask.answer(.notNow)
    }
    await app.read.wait(f.id)
  }

  @Test func otherFeaturesShowNoRepair() async {
    let (app, _, _, _) = rig()
    let task = Task { await app.asks.ask("Navy suit", from: "copy") }
    for _ in 0..<200 where app.asks.current == nil { try? await Task.sleep(for: .milliseconds(10)) }
    let ask = app.asks.current
    #expect(ask != nil && ask?.repair == nil)
    if let ask { #expect(WhatGoesUpSheet(ask: ask).appBytes == ask.text.utf8.count) }
    ask?.answer(.notNow)
    _ = await task.value
  }

  @Test func aCloudRepairSendsOnlyTheShownTextPlusTheQuotesWithNoSecondSheet() async {
    let (app, fake, t, f) = rig(device: false)
    fake.push(.answer(ReadServiceTests.wire([Self.stray]), source: .inCloud, model: "m"))
    fake.push(.answer(ReadServiceTests.wire([Self.waist]), source: .inCloud, model: "m"))
    app.read.start(t.id, f.id)
    await answerSheet(app, .send)
    await app.read.wait(f.id)
    #expect(fake.requests.count == 2)
    let expected = fake.requests[0].prompt + "\n\n" + Self.repairFor(["not in the note at all"], app)
    #expect(fake.requests.count == 2 && fake.requests[1].prompt == expected)
    #expect(app.read.lastPayload == expected)
    #expect(saved(app, t, f).lines.count == 1)
  }
}
