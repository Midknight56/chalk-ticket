import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// CH-IOS-GAPS 5.7, S13 "Paste your price list" (spec 5f; web ai/prices.ts, Android CoreActs.kt importPrices): What goes
/// up first, then the cloud reads the masked list; code keeps only grounded rows; the person keeps rows and saves them.
/// With no signal, Send queues the list with its own yes; it is read when signal returns. Counted: start, end or fail.
@MainActor
struct PriceImportTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-prices-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-prices-\(UUID().uuidString)")!
  static let list = "ALTERATIONS 2026\nHem trousers ........ $15\nDress hem 30.00\nCall 902 555 0199"
  static let answer = #"{"rows":[{"label":"Hem trousers","garment":"trousers","part":"leg_hem","op":"shorten","price":15,"quote":"Hem trousers ........ $15"},{"label":"Dress hem","garment":"dress","part":"hem","op":"shorten","price":30,"quote":"Dress hem 30.00"},{"label":"Zip","garment":"any","part":"any","op":"replace","price":12,"quote":"Replace zip 12"}]}"#

  func rig(online: Bool = true, credentialClock: any HybridKit.Clock = SystemClock(),
           refresh: @escaping @Sendable () async -> Void = {}) -> (AppModel, FakeBackend) {
    let fake = FakeBackend([], availability: .deviceNotEligible, refresh: refresh)
    let app = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible }, backend: fake,
                       credentialClock: credentialClock)
    app.remote.set(KitConfig.cloudEnabledKey, "true")
    app.config.markFetched()
    app.startShop(unit: .cm, currency: "CAD")
    if !online { app.signal.forcedOffline = true }
    return (app, fake)
  }

  @Test func aSlowCredentialRefreshShowsSignInWaitAndTheSameReadSucceeds() async {
    await checkCredentialWait(signedIn: false, words: "Still waiting for sign in.",
                              retry: .answer(Self.answer, source: .inCloud, model: "m"))
  }

  @Test func aSlowCredentialRefreshShowsCloudWaitAndClearsAfterFailure() async {
    await checkCredentialWait(signedIn: true, words: "Waiting for the cloud.", retry: .fail(.appCheck))
  }

  private func checkCredentialWait(signedIn: Bool, words: String, retry: FakeBackend.Step) async {
    let started = AsyncStream<Void>.makeStream()
    let release = AsyncStream<Void>.makeStream()
    let clock = FakeClock()
    let (app, fake) = rig(credentialClock: clock) {
      started.continuation.finish()
      for await _ in release.stream {}
    }
    app.signedIn = signedIn
    fake.push(.fail(.appCheck), retry)
    let wait = CredentialWait()
    let send = answering(app, .send)
    defer { send.cancel() }
    let read = Task {
      defer { started.continuation.finish() }
      return await app.prices.importList(Self.list, credentialWait: wait)
    }
    // Keep the refresh pending while the timer advances and the busy line is inspected.
    for await _ in started.stream {}
    let until = ContinuousClock.now + .seconds(1)
    while wait.text == nil && ContinuousClock.now < until {
      try? await Task.sleep(for: .milliseconds(5))
    }
    #expect(wait.text == words)
    release.continuation.finish()
    let result = await read.value
    if signedIn {
      #expect(result == .failed)
    } else if case let .rows(rows, _, _) = result {
      #expect(rows.count == 2)
    } else {
      Issue.record("Expected the same import to return rows")
    }
    #expect(wait.text == nil)
    #expect(clock.sleeps == [.seconds(8)])
    #expect(fake.refreshCount == 1 && fake.requests.count == 2)
  }

  func answering(_ app: AppModel, _ d: WhatGoesUp.Decision) -> Task<Void, Never> {
    Task { @MainActor in
      while !Task.isCancelled {
        app.prices.ask?.answer(d)
        try? await Task.sleep(for: .milliseconds(5))
      }
    }
  }

  @Test func sendReadsTheListAndKeepsOnlyGroundedRows() async {
    let (app, fake) = rig()
    fake.push(.answer(Self.answer, source: .inCloud, model: "m"))
    let a = answering(app, .send)
    let r = await app.prices.importList(Self.list)
    a.cancel()
    guard case let .rows(rows, dropped, _) = r else { Issue.record("no rows: \(r)"); return }
    #expect(rows.map(\.label) == ["Hem trousers", "Dress hem"] && dropped == 1)
    #expect(fake.requests.count == 1)
    #expect(fake.requests[0].prompt.contains("[phone]") && !fake.requests[0].prompt.contains("555 0199"))
    #expect(app.usage.pending["prices_import_start"] == 1 && app.usage.pending["prices_import_end"] == 1)
    #expect(await app.ledgerPage().rows.first { $0.feature == "prices" }?.cloud == 1)
  }

  @Test func notNowSendsNothing() async {
    let (app, fake) = rig()
    let a = answering(app, .notNow)
    let r = await app.prices.importList(Self.list)
    a.cancel()
    #expect(r == .notSent)
    #expect(fake.requests.isEmpty)
  }

  @Test func keptOnThisDeviceAsksNothingAndSendsNothing() async {
    let (app, fake) = rig()
    var s = app.shop!
    s.deviceOnly = true
    app.saveShop(s)
    #expect(await app.prices.importList(Self.list) == .notSent)
    #expect(fake.requests.isEmpty && app.prices.ask == nil)
  }

  @Test func saveRowsKeepsOnlyTheKeptOnesAsCloudRows() async {
    let (app, fake) = rig()
    fake.push(.answer(Self.answer, source: .inCloud, model: "m"))
    let a = answering(app, .send)
    guard case var .rows(rows, _, _) = await app.prices.importList(Self.list) else { a.cancel(); Issue.record("no rows"); return }
    a.cancel()
    rows[1].keep = false
    #expect(app.prices.save(rows) == 1)
    #expect(app.priceRows.count == 1)
    let saved = app.priceRows[0]
    #expect(saved.priceMinor == 1500 && saved.origin == "cloud" && saved.quote == "Hem trousers ........ $15" && saved.importId != nil)
  }

  @Test func withNoSignalSendQueuesAndSignalBackReadsIt() async {
    let (app, fake) = rig(online: false)
    let a = answering(app, .send)
    #expect(await app.prices.importList(Self.list) == .queued)
    a.cancel()
    #expect(fake.requests.isEmpty)
    #expect(app.prices.queued.count == 1 && app.prices.queued[0].approved)
    fake.push(.answer(Self.answer, source: .inCloud, model: "m"))
    app.signal.forcedOffline = false
    await app.prices.signalChanged(true)
    #expect(fake.requests.count == 1)
    #expect(app.prices.found?.count == 2)
    #expect(app.prices.queued.isEmpty)
  }

  /// 18.9 and the lead's check (b): a queued list rebuilds its text when it runs and checks the receipt of the text
  /// approved at Send. With no receipt for it the sheet shows again; Not this time sends nothing.
  @Test func aQueuedListWithNoReceiptForItsTextAsksAgain() async {
    let (app, fake) = rig(online: false)
    let a = answering(app, .send)
    #expect(await app.prices.importList(Self.list) == .queued)
    a.cancel()
    for key in defaults.dictionaryRepresentation().keys where key.hasPrefix("chalk-ticket.sheetReceipt.") { defaults.removeObject(forKey: key) }
    app.signal.forcedOffline = false
    let no = answering(app, .notNow)
    await app.prices.signalChanged(true)
    no.cancel()
    #expect(fake.requests.isEmpty && app.prices.found == nil && app.prices.queued.isEmpty)
    #expect(app.usage.pending["preview_shown"] == 2)
  }

  /// The same text with its receipt runs with no second sheet.
  @Test func aQueuedListWithItsReceiptRunsWithNoSecondSheet() async {
    let (app, fake) = rig(online: false)
    let a = answering(app, .send)
    #expect(await app.prices.importList(Self.list) == .queued)
    a.cancel()
    fake.push(.answer(Self.answer, source: .inCloud, model: "m"))
    app.signal.forcedOffline = false
    await app.prices.signalChanged(true)
    #expect(fake.requests.count == 1 && app.usage.pending["preview_shown"] == 1)
  }

  /// The lead's check (a), R-15: with Device model only on, a waiting list is not read; it stays waiting.
  @Test func aQueuedListIsNotReadWithDeviceModelOnly() async {
    let (app, fake) = rig(online: false)
    let a = answering(app, .send)
    #expect(await app.prices.importList(Self.list) == .queued)
    a.cancel()
    var s = app.shop!
    s.deviceOnly = true
    app.saveShop(s)
    app.signal.forcedOffline = false
    await app.prices.signalChanged(true)
    #expect(fake.requests.isEmpty && app.prices.queued.count == 1)
  }

  /// The lead's check (c): a waiting list refused by App Check or sign in after one refresh ends blocked, not failed.
  /// S14 lists it with Try now; signal coming back does not run it again.
  @Test func aRefusedSignInEndsBlockedAndTryNowReadsIt() async throws {
    let (app, fake) = rig(online: false)
    let a = answering(app, .send)
    #expect(await app.prices.importList(Self.list) == .queued)
    a.cancel()
    app.signal.forcedOffline = false
    fake.push(.fail(.appCheck))
    fake.push(.fail(.appCheck))
    await app.prices.signalChanged(true)
    #expect(app.prices.found == nil && app.prices.queued.count == 1 && app.prices.queued.first?.blocked == true)
    #expect(app.usage.pending["prices_import_fail"] == 1)
    let id = try #require(app.prices.queued.first?.id)
    #expect(await app.ledgerPage().blocked == [LedgerPage.Blocked(feature: "prices", id: id)])
    let calls = fake.requests.count
    await app.prices.signalChanged(true)
    #expect(fake.requests.count == calls)
    fake.push(.answer(Self.answer, source: .inCloud, model: "m"))
    await app.prices.tryNow(id)
    #expect(app.prices.found?.count == 2 && app.prices.queued.isEmpty)
  }

  @Test func aQueuedListWithNoSendNeverSends() async {
    let (app, fake) = rig(online: false)
    app.prices.queued = [QueuedList(text: Self.list, approved: false)]
    app.signal.forcedOffline = false
    await app.prices.signalChanged(true)
    #expect(fake.requests.isEmpty)
    #expect(app.prices.found == nil)
  }

  /// 22.3 (spec 16.A6, lines 3380 to 3382): the review holds every nonempty line of what went up, in order, and a row
  /// whose price is not plain starts with Keep off.
  @Test func theReviewShowsEveryLineAndAPriceToPickStartsOff() async {
    let (app, fake) = rig()
    fake.push(.answer(Self.answer, source: .inCloud, model: "m"))
    let a = answering(app, .send)
    let r = await app.prices.importList(Self.list)
    a.cancel()
    guard case let .rows(rows, _, lines) = r else { Issue.record("no rows: \(r)"); return }
    #expect(lines == [
      // A line with a number and no found row is not imported, the same as the shared rule.
      .notImported("ALTERATIONS 2026"),
      .row("Hem trousers ........ $15", rowIds: [rows[0].row.id]),
      .row("Dress hem 30.00", rowIds: [rows[1].row.id]),
      .heading("Call [phone]"),
    ])
    #expect(rows.map(\.keep) == [true, false], "Dress hem 30.00 has no price sign, so its price needs a pick")
  }

  /// 24.2 (T-17): one answer keeps at most the wire file's row count (prices.wire.json rows maxItems), the same as
  /// Android MAX_PRICE_ROWS and web's wire schema.
  @Test func anAnswerKeepsAtMostTheWireRowCount() async throws {
    let wire = try JSONSerialization.jsonObject(with: Data(contentsOf: rig().0.sharedURL.appending(path: "schemas/ai/prices.wire.json"))) as? [String: Any]
    let max = ((wire?["properties"] as? [String: Any])?["rows"] as? [String: Any])?["maxItems"] as? Int
    #expect(max == 60 && PriceService.maxRows == max)
    let (app, fake) = rig()
    let lines = (1...61).map { "Item \($0) hem $\($0)" }
    let rows = lines.enumerated().map { i, l in
      ["label": "Item \(i + 1)", "garment": "any", "part": "hem", "op": "shorten", "price": i + 1, "quote": l] as [String: Any]
    }
    let answer = String(decoding: try JSONSerialization.data(withJSONObject: ["rows": rows]), as: UTF8.self)
    fake.push(.answer(answer, source: .inCloud, model: "m"))
    let a = answering(app, .send)
    let r = await app.prices.importList(lines.joined(separator: "\n"))
    a.cancel()
    guard case let .rows(found, _, _) = r else { Issue.record("no rows: \(r)"); return }
    #expect(found.count == 60, "\(found.count) rows kept from one answer")
  }
}
