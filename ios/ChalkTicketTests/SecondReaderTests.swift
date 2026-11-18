import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 5.12, F3 "Second reader before the cut" (spec 5e C5, 16.A3; Android CoreSecond.kt): after Confirm
/// lines a cloud model reads the whole note again, after the What goes up sheet every time; code compares the two
/// readings. Agreed, differs or failed; offline it waits with its own Send and runs when signal returns. A meaning
/// difference blocks approval until kept. Counted: second_read_start, end, fail.
@MainActor
struct SecondReaderTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-second-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-second-\(UUID().uuidString)")!
  static let note = "Take in waist 2 cm. Shorten left leg 3 cm."
  static let waist = ReadServiceTests.waist
  static let leg = ReadServiceTests.leg
  static func wire(_ rows: [[String: Any]]) -> String { ReadServiceTests.wire(rows) }

  /// A fitting read on the device and confirmed, with the cloud open.
  func confirmed(cloud: Bool = true, secondReader: Bool = true) async -> (AppModel, FakeBackend, Ticket, Fitting) {
    let fake = FakeBackend([], availability: .available)
    let app = AppModel(folder: folder, defaults: defaults, availability: { .available }, backend: fake)
    if cloud {
      app.remote.set(KitConfig.cloudEnabledKey, "true")
      app.config.markFetched()
    }
    app.startShop(unit: .cm, currency: "CAD")
    if !secondReader, var shop = app.shop {
      shop.secondReader = false
      app.saveShop(shop)
    }
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-11-20", rush: false, customerRef: nil)
    app.saveTicket(t)
    let f = app.newFitting(t, note: Self.note)
    app.saveFitting(t, f)
    fake.push(.answer(Self.wire([Self.waist, Self.leg]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    let read = app.fittings(t.id).first { $0.id == f.id }!
    #expect(app.confirmFitting(app.ticket(t.id)!, read))
    return (app, fake, app.ticket(t.id)!, app.fittings(t.id).first { $0.id == f.id }!)
  }

  func status(_ app: AppModel, _ t: Ticket, _ f: Fitting) -> String? {
    app.fittings(t.id).first { $0.id == f.id }?.secondReader?.status
  }

  func cloudCalls(_ fake: FakeBackend) -> Int { fake.requests.filter { $0.route != .device }.count }

  func answerSheet(_ app: AppModel, _ d: WhatGoesUp.Decision) async {
    for _ in 0..<200 {
      if let ask = app.second.ask { ask.answer(d); return }
      try? await Task.sleep(for: .milliseconds(10))
    }
    Issue.record("the What goes up sheet never showed")
  }

  @Test func aConfirmedFittingIsNotLeftWaitingWhenTheReaderIsOff() async {
    let (app, fake, t, f) = await confirmed(secondReader: false)
    app.second.start(t.id, f.id)
    await app.second.wait(f.id)
    #expect(status(app, t, f) == "off")
    #expect(cloudCalls(fake) == 0 && app.second.ask == nil)
  }

  @Test func sendReadsTheNoteAgainAndTheSameLinesAgree() async {
    let (app, fake, t, f) = await confirmed()
    fake.push(.answer(Self.wire([Self.waist, Self.leg]), source: .inCloud, model: "gemini-4-hydrogen"))
    app.second.start(t.id, f.id)
    #expect(status(app, t, f) == "waiting")
    await answerSheet(app, .send)
    await app.second.wait(f.id)
    #expect(status(app, t, f) == "agreed")
    #expect(cloudCalls(fake) == 1)
    // The read has the state from before this fitting and the whole note.
    #expect(fake.requests.last?.prompt.contains(Self.note) == true)
    #expect(app.read.lastPayload == fake.requests.last?.prompt)
    #expect(app.usage.pending["second_read_start"] == 1 && app.usage.pending["second_read_end"] == 1)
    #expect(app.fittings(t.id).first { $0.id == f.id }?.secondReader?.model == "gemini-4-hydrogen")
  }

  @Test func aDifferentReadingIsShownAndKeepMineClearsIt() async throws {
    let (app, fake, t, f) = await confirmed()
    var other = Self.waist
    // The quote without its verb, so the checker keeps the second reader's opposite operation.
    other["op"] = "let_out"
    other["quote"] = "waist 2 cm"
    fake.push(.answer(Self.wire([other, Self.leg]), source: .inCloud, model: "m"))
    app.second.start(t.id, f.id)
    await answerSheet(app, .send)
    await app.second.wait(f.id)
    #expect(status(app, t, f) == "differs")
    let open = app.second.openDiffs(t.id)
    #expect(open.map(\.diff.kind) == ["meaning"])
    #expect(app.second.blocks(t.id))
    let d = try #require(open.first)
    #expect(app.second.keep(t.id, d.fitting.id, d.diff.id))
    #expect(app.second.openDiffs(t.id).isEmpty)
    #expect(!app.second.blocks(t.id))
    #expect(app.fittings(t.id).first { $0.id == f.id }?.secondReader?.kept == true)
  }

  @Test func notThisTimeSendsNothingAndTurnsItOff() async {
    let (app, fake, t, f) = await confirmed()
    app.second.start(t.id, f.id)
    await answerSheet(app, .notNow)
    await app.second.wait(f.id)
    #expect(status(app, t, f) == "off")
    #expect(cloudCalls(fake) == 0)
  }

  @Test func aBrokenAnswerFailsAndNeverCountsAsAgreement() async {
    let (app, fake, t, f) = await confirmed()
    fake.push(.fail(.badOutput))
    fake.push(.fail(.badOutput))
    app.second.start(t.id, f.id)
    await answerSheet(app, .send)
    await app.second.wait(f.id)
    #expect(status(app, t, f) == "failed")
    #expect(app.usage.pending["second_read_fail"] == 1 && app.usage.pending["second_read_end"] == nil)
  }

  @Test func offlineItWaitsWithItsOwnSendAndRunsWhenSignalReturns() async {
    let (app, fake, t, f) = await confirmed()
    app.signal.forcedOffline = true
    app.second.start(t.id, f.id)
    await answerSheet(app, .send)
    await app.second.wait(f.id)
    #expect(status(app, t, f) == "waiting")
    #expect(cloudCalls(fake) == 0)
    #expect(app.second.queued == [QueuedSecond(ticketId: t.id, fittingId: f.id, approved: true)])
    #expect(await app.ledgerPage().rows.first { $0.feature == "second" }?.waiting == 1)
    fake.push(.answer(Self.wire([Self.waist, Self.leg]), source: .inCloud, model: "m"))
    app.signal.forcedOffline = false
    await app.second.signalChanged(true)
    #expect(status(app, t, f) == "agreed")
    #expect(cloudCalls(fake) == 1 && app.second.queued.isEmpty)
    // No second sheet: the queued job already has its Send.
    #expect(app.usage.pending["preview_shown"] == 1)
  }

  @Test func aQueuedReadWhoseYesWasTakenBackSendsNothing() async {
    let (app, fake, t, f) = await confirmed()
    app.signal.forcedOffline = true
    app.second.start(t.id, f.id)
    await answerSheet(app, .send)
    await app.second.wait(f.id)
    if var shop = app.shop {
      shop.deviceOnly = true
      app.saveShop(shop)
    }
    app.signal.forcedOffline = false
    await app.second.signalChanged(true)
    #expect(cloudCalls(fake) == 0)
    #expect(status(app, t, f) == "off" && app.second.queued.isEmpty)
  }

  /// 18.9: a queued reading rebuilds its text when it runs. When the text is not the one approved at Send (here the
  /// garment changed), the sheet shows again; Not this time sends nothing.
  @Test func aQueuedReadWhoseTextChangedAsksAgain() async {
    let (app, fake, t, f) = await confirmed()
    app.signal.forcedOffline = true
    app.second.start(t.id, f.id)
    await answerSheet(app, .send)
    await app.second.wait(f.id)
    var changed = app.ticket(t.id)!
    changed.garment = .jeans
    app.saveTicket(changed)
    app.signal.forcedOffline = false
    let run = Task { await app.second.signalChanged(true) }
    await answerSheet(app, .notNow)
    await run.value
    #expect(cloudCalls(fake) == 0)
    #expect(status(app, t, f) == "off" && app.second.queued.isEmpty)
    #expect(app.usage.pending["preview_shown"] == 2)
  }

  /// The lead's check (c), spec B V48: App Check or sign in refused after the router's one refresh ends blocked, not
  /// failed. It waits on S14 with Try now; signal coming back does not run it.
  @Test func aRefusedSignInEndsBlockedAndTryNowRunsIt() async {
    let (app, fake, t, f) = await confirmed()
    fake.push(.fail(.appCheck))
    fake.push(.fail(.appCheck))
    app.second.start(t.id, f.id)
    await answerSheet(app, .send)
    await app.second.wait(f.id)
    #expect(status(app, t, f) == "waiting")
    #expect(app.second.queued == [QueuedSecond(ticketId: t.id, fittingId: f.id, approved: true, blocked: true)])
    #expect(await app.ledgerPage().blocked == [LedgerPage.Blocked(feature: "second", id: f.id)])
    let calls = cloudCalls(fake)
    await app.second.signalChanged(true)
    #expect(cloudCalls(fake) == calls && app.second.queued.count == 1)
    fake.push(.answer(Self.wire([Self.waist, Self.leg]), source: .inCloud, model: "m"))
    await app.second.tryNow(f.id)
    #expect(status(app, t, f) == "agreed" && app.second.queued.isEmpty)
  }

  @Test func aQueuedReadWithNoSendNeverRuns() async {
    let (app, fake, t, f) = await confirmed()
    app.second.queued = [QueuedSecond(ticketId: t.id, fittingId: f.id, approved: false)]
    await app.second.signalChanged(true)
    #expect(cloudCalls(fake) == 0)
  }

  @Test func confirmLinesStartsTheSecondReader() async {
    let (app, _, t, f) = await confirmed()
    // Confirm on S6 starts it: the sheet shows for this fitting.
    _ = app.confirmAndCheck(t, f)
    for _ in 0..<200 where app.second.ask == nil { try? await Task.sleep(for: .milliseconds(10)) }
    #expect(app.second.ask != nil)
    app.second.ask?.answer(.notNow)
    await app.second.wait(f.id)
  }
}
