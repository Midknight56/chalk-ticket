import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// The model read on the kit's scripted model: the same cases as the web's read tests, plus the queue, the quota
/// words, the answer limits and the What goes up sheet.
@MainActor
struct ReadServiceTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-read-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-read-\(UUID().uuidString)")!
  let note = "Take in waist 2 cm. Shorten left leg 3 cm."

  func rig(device: Bool, cloud: Bool = true) -> (AppModel, FakeBackend, Ticket, Fitting) {
    let fake = FakeBackend([], availability: device ? .available : .deviceNotEligible)
    let app = AppModel(folder: folder, defaults: defaults, availability: { device ? .available : .deviceNotEligible }, backend: fake)
    if cloud {
      app.remote.set(KitConfig.cloudEnabledKey, "true")
      app.config.markFetched()
    }
    app.startShop(unit: .cm, currency: "CAD")
    let t = app.makeTicket(number: app.newNumber(), garment: .trousers, label: "", due: "2026-11-20", rush: false, customerRef: nil)
    app.saveTicket(t)
    let f = app.newFitting(t, note: note)
    app.saveFitting(t, f)
    return (app, fake, t, f)
  }

  static func wire(_ rows: [[String: Any]]) -> String {
    String(decoding: try! JSONSerialization.data(withJSONObject: ["lines": rows]), as: UTF8.self)
  }

  static let waist: [String: Any] = ["part": "waist", "op": "take_in", "side": "none", "amount": 2, "unit": "cm", "basis": "unstated", "quote": "Take in waist 2 cm"]
  static let leg: [String: Any] = ["part": "leg_hem", "op": "shorten", "side": "left", "amount": 3, "unit": "cm", "basis": "unstated", "quote": "Shorten left leg 3 cm"]
  static let stray: [String: Any] = ["part": "hem", "op": "shorten", "side": "none", "unit": "none", "basis": "unstated", "quote": "not in the note at all"]

  func saved(_ app: AppModel, _ t: Ticket, _ f: Fitting) -> Fitting { app.fittings(t.id).first { $0.id == f.id }! }

  /// Answers the What goes up sheet when it shows.
  func answerSheet(_ app: AppModel, _ d: WhatGoesUp.Decision) async {
    for _ in 0..<200 {
      if let ask = app.read.ask { ask.answer(d); return }
      try? await Task.sleep(for: .milliseconds(10))
    }
    Issue.record("the What goes up sheet never showed")
  }

  /// 26 lines from an earlier confirmed fitting, each on its own part and side.
  func earlierFitting(_ app: AppModel, _ t: Ticket) {
    var f = app.newFitting(t, note: "earlier")
    f.lines = ["seat", "hip", "thigh", "knee", "leg_hem", "rise", "side_seam", "zipper", "lining", "button", "pocket", "other", "waist"]
      .flatMap { part in [Side.left, .right].map { side in
        var l = Line(id: ULID.make(), part: part, op: "take_in", side: side, unit: "cm", basis: "unstated", status: "confirmed", origin: "manual")
        l.amount = 1
        l.nm = 10_000_000
        return l
      } }
    f.status = "confirmed"
    #expect(app.saveFitting(t, f))
  }

  func earlierRows(_ prompt: String) -> [String] {
    guard let a = prompt.range(of: "Do not repeat them:\n"), let b = prompt.range(of: "\nNote:") else { return [] }
    return prompt[a.upperBound..<b.lowerBound].split(separator: "\n").map(String.init)
  }

  /// 18.10 and 18.11 (spec line 1315): earlier lines go up as short rows, at most 4 on the device and 12 in the
  /// cloud, with the chunk's own parts first; the sheet shows the exact text the read sends.
  @Test func earlierLinesAreCappedRowsAndTheSheetShowsWhatIsSent() async {
    let (app, fake, t, f) = rig(device: false)
    earlierFitting(app, t)
    fake.push(.answer(Self.wire([Self.waist, Self.leg]), source: .inCloud, model: "m"))
    app.read.start(t.id, f.id)
    await answerSheet(app, .send)
    await app.read.wait(f.id)
    let sent = try! #require(fake.requests.last?.prompt)
    let rows = earlierRows(sent)
    #expect(rows.count == 12)
    // The state joins left and right into one row; the note's parts come first, so the oldest other row (seat) goes.
    #expect(rows.contains("waist take_in none 1 cm") && rows.contains("leg_hem take_in both 1 cm"))
    #expect(!rows.contains { $0.hasPrefix("seat") })
    #expect(app.read.lastPayload == sent)

    let (app2, fake2, t2, f2) = rig(device: true)
    earlierFitting(app2, t2)
    fake2.push(.answer(Self.wire([Self.waist]), source: .onDevice))
    fake2.push(.answer(Self.wire([Self.leg]), source: .onDevice))
    app2.read.start(t2.id, f2.id)
    await app2.read.wait(f2.id)
    let first = earlierRows(fake2.requests.first?.prompt ?? "")
    #expect(first.count == 4)
    #expect(first.first == "waist take_in none 1 cm")
  }

  @Test func theDeviceReadFillsTheDraftLinesAndLinksClauses() async {
    let (app, fake, t, f) = rig(device: true)
    fake.push(.answer(Self.wire([Self.waist, Self.leg]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    let s = saved(app, t, f)
    #expect(s.lines.map(\.part) == ["waist", "leg_hem"])
    #expect(s.lines.map(\.origin) == ["device", "device"])
    #expect(s.readBy == "device")
    #expect(s.review?.clauses.filter { !$0.lineIds.isEmpty }.count == 2)
    #expect(fake.requests.count == 1)
    #expect(fake.requests[0].route == .device)
    #expect(app.read.ask == nil)
  }

  @Test func aQuoteNotInTheNoteIsDroppedAndKeptForTheSheet() async {
    let (app, fake, t, f) = rig(device: false)
    fake.push(.answer(Self.wire([Self.waist, Self.leg, Self.stray]), source: .inCloud, model: "m"))
    app.read.start(t.id, f.id)
    await answerSheet(app, .send)
    await app.read.wait(f.id)
    let s = saved(app, t, f)
    #expect(s.lines.count == 2)
    #expect(s.dropped?.map(\.reason) == ["quote_not_in_note"])
    #expect(s.dropped?.first?.quote == "not in the note at all")
    #expect(s.readBy == "cloud")
    #expect(app.read.lastPayload?.contains("<<<\n\(note)\n>>>") == true)
  }

  @Test func theCloudReadWaitsForTheSheetAndNotThisTimeSendsNothing() async {
    let (app, fake, t, f) = rig(device: false)
    app.read.start(t.id, f.id)
    await answerSheet(app, .notNow)
    await app.read.wait(f.id)
    #expect(fake.requests.isEmpty)
    #expect(saved(app, t, f).lines.isEmpty)
    #expect(app.read.errors[f.id] == "s6.readFailed")
    #expect(app.usage.pending["preview_refused"] == 1)
  }

  @Test func deviceModelOnlyOnTheSheetKeepsLaterNotesOnTheDevice() async {
    let (app, fake, t, f) = rig(device: false)
    app.read.start(t.id, f.id)
    await answerSheet(app, .keepPrivate)
    await app.read.wait(f.id)
    #expect(fake.requests.isEmpty)
    #expect(app.shop?.deviceOnly == true)
    #expect(app.read.who == "none")
  }

  @Test func aReadQueuedWithNoSignalRunsWhenSignalReturns() async {
    let (app, fake, t, f) = rig(device: false)
    app.signal.forcedOffline = true
    #expect(app.read.canQueue)
    app.read.queue(t.id, f.id)
    #expect(app.read.queued == [[t.id, f.id]])
    // The queue lives in the defaults, so it survives a restart.
    let restarted = AppModel(folder: folder, defaults: defaults, availability: { .deviceNotEligible }, backend: fake)
    #expect(restarted.read.queued == [[t.id, f.id]])
    fake.push(.answer(Self.wire([Self.waist]), source: .inCloud))
    app.signal.forcedOffline = false
    app.read.signalChanged(true)
    await answerSheet(app, .send)
    await app.read.wait(f.id)
    #expect(app.read.queued.isEmpty)
    #expect(saved(app, t, f).lines.map(\.part) == ["waist"])
  }

  @Test func aUsedUpQuotaShowsTheQuotaWords() async {
    let (app, fake, t, f) = rig(device: false)
    // Every model in the chain answers HTTP 429, the way the Firebase SDK throws it.
    for _ in 0..<6 { fake.push(.http(429, "Resource exhausted")) }
    app.read.start(t.id, f.id)
    await answerSheet(app, .send)
    await app.read.wait(f.id)
    #expect(app.read.errors[f.id] == "err.quota", "\(String(describing: app.read.lastFailure)) \(fake.requests.count)")
    #expect(T(app.read.errors[f.id]!) == "Waiting for the cloud")
    #expect(app.usage.pending["note_read_fail"] == 1 && app.usage.pending["cloud_429"] == 1)
    #expect(saved(app, t, f).lines.isEmpty)
  }

  /// 18.12 (spec 5c): every model answers 429, so the read waits as one job for the time the answer asked for. It
  /// does not run before then, and a queued read that meets 429 again stays one job.
  @Test func aReadEveryModelRefusedWaitsAsOneJobForTheAskedTime() async {
    let (app, fake, t, f) = rig(device: false)
    for _ in 0..<6 { fake.push(.http(429, "Resource exhausted. Please retry in 1m30s.")) }
    app.read.start(t.id, f.id)
    await answerSheet(app, .send)
    await app.read.wait(f.id)
    #expect(app.read.queued.count == 1 && app.read.queued.first?[1] == f.id)
    let due = app.read.dueAt(f.id) ?? .distantPast
    #expect(due > Date().addingTimeInterval(80) && due < Date().addingTimeInterval(100))
    #expect(await app.ledgerPage().waiting.map(\.fittingId) == [f.id])
    // Signal comes back before the wait is over: nothing is sent.
    let calls = fake.requests.count
    app.read.signalChanged(true)
    await app.read.wait(f.id)
    #expect(fake.requests.count == calls && app.read.queued.count == 1)
    // Run now, and 429 again: still one job.
    for _ in 0..<6 { fake.push(.http(429, "Resource exhausted. Please retry in 1m30s.")) }
    app.read.runNow(t.id, f.id)
    // The same text already has its Send (the kit's receipt), so no second sheet.
    await app.read.wait(f.id)
    #expect(app.read.ask == nil && fake.requests.count > calls)
    #expect(app.read.queued.count == 1)
    app.read.removeQueued(f.id)
    #expect(app.read.queued.isEmpty)
  }

  /// 18.9: a read that waits after 429 rebuilds its text when it runs; a changed garment means a new text, so the
  /// sheet shows again.
  @Test func aWaitingReadWhoseTextChangedAsksAgain() async {
    let (app, fake, t, f) = rig(device: false)
    for _ in 0..<6 { fake.push(.http(429, "Resource exhausted. Please retry in 1m30s.")) }
    app.read.start(t.id, f.id)
    await answerSheet(app, .send)
    await app.read.wait(f.id)
    var changed = app.ticket(t.id)!
    changed.garment = .jeans
    app.saveTicket(changed)
    let calls = fake.requests.count
    app.read.runNow(t.id, f.id)
    await answerSheet(app, .notNow)
    await app.read.wait(f.id)
    #expect(fake.requests.count == calls)
  }

  @Test func anAnswerOverItsLimitIsRefusedWholeThenAskedOnceMore() async {
    let (app, fake, t, f) = rig(device: true)
    // A small part takes at most 4 lines (read.wire.json): 5 refuse the whole answer, and the second answer is used.
    fake.push(.answer(Self.wire([Self.waist, Self.leg, Self.waist, Self.leg, Self.waist]), source: .onDevice), .answer(Self.wire([Self.waist]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(fake.requests.count == 2)
    #expect(fake.requests[1].prompt.contains("Your last answer broke this rule: keep to the limits: lines"), "\(fake.requests[1].prompt.prefix(160))")
    #expect(saved(app, t, f).lines.map(\.part) == ["waist"])
  }

  @Test func twoAnswersOverTheLimitLeaveNoLinesAndThePlainFailedState() async {
    let (app, fake, t, f) = rig(device: true)
    let over = FakeBackend.Step.answer(Self.wire([Self.waist, Self.leg, Self.waist, Self.leg, Self.waist]), source: .onDevice)
    fake.push(over, over)
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(saved(app, t, f).lines.isEmpty)
    #expect(app.read.errors[f.id] == "s6.readFailed")
  }

  @Test func theWholeNoteReadUsesTheReadChainAndTheSecondReaderSkipsItsModel() {
    let (app, _, _, _) = rig(device: false)
    let c4 = app.read.spec("c4_read_whole")
    #expect(c4.mode == .onlyInCloud)
    #expect(c4.cloudModels.first == app.config.modelList("model_read_cloud").first)
    #expect(!c4.cloudModels.isEmpty)
    let c5 = app.read.spec("c5_second")
    #expect(!c5.cloudModels.contains(c4.cloudModels[0]))
    // A small part never reaches the cloud without the sheet.
    #expect(app.read.spec("c1_read").cloudModels.isEmpty)
    // The device read is capped (a runaway answer once filled the 4096 token window); the cloud is not.
    #expect(app.read.spec("c1_read").deviceAnswerTokens == 600)
    #expect(c4.deviceAnswerTokens == nil)
  }

  @Test func theReadShapeMatchesTheSharedSchema() throws {
    let url = Bundle.main.url(forResource: "shared", withExtension: nil)!.appending(path: "schemas/ai")
    let guards = try SchemaGuard.folder(url)
    for file in ["read.wire.json", "read-whole.wire.json"] {
      let found = try SchemaParity.differences(ReadAnswer.self, shared: try #require(guards[file]).schema)
      // The row limit lives in the shared file only; the answer check reads it after the answer.
      let left = found.filter { !$0.contains("maxItems: shared has") }
      #expect(left.isEmpty, "\(file): \(left)")
    }
    // The device part read carries the row limit itself, the same as the shared file.
    let device = try SchemaParity.differences(DeviceReadAnswer.self, shared: try #require(guards["read.wire.json"]).schema)
    #expect(device.isEmpty, "\(device)")
  }

  /// CH-IOS-GAPS 6.1 (16.A1 step 12, web hooks.ts): Read again keeps the draft. When the draft holds model lines, the
  /// new reading waits as a proposal; "Use new lines" then replaces only the untouched proposals. Lines the tailor
  /// added or edited stay.
  @Test func readAgainKeepsTheDraftUntilUseNewLines() async throws {
    let (app, fake, t, f) = rig(device: true)
    fake.push(.answer(Self.wire([Self.waist]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    var first = saved(app, t, f)
    #expect(first.lines.map(\.part) == ["waist"])
    // The tailor adds a line by hand.
    let handId = ULID.make()
    first.lines.append(Line(id: handId, part: "sleeve_hem", op: "shorten", side: .both, nm: 20_000_000, unit: "cm", basis: "total",
                            status: "edited", origin: "manual"))
    #expect(app.saveFitting(t, first), "\(app.lastError ?? "")")
    fake.push(.answer(Self.wire([Self.waist, Self.leg]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(saved(app, t, f).lines.map(\.id) == first.lines.map(\.id), "the draft is kept as it was")
    #expect(app.read.proposals[f.id]?.lines.count == 2)
    app.read.useNew(t.id, f.id)
    let after = saved(app, t, f)
    #expect(after.lines.map(\.part) == ["sleeve_hem", "waist", "leg_hem"])
    #expect(after.lines.first?.id == handId)
    #expect(app.read.proposals[f.id] == nil)
  }

  @Test func theFirstReadGoesStraightOntoTheDraft() async {
    let (app, fake, t, f) = rig(device: true)
    var hand = saved(app, t, f)
    hand.lines = [Line(id: ULID.make(), part: "waist", op: "take_in", side: .none, nm: 10_000_000, unit: "cm", basis: "total", status: "edited", origin: "manual")]
    #expect(app.saveFitting(t, hand), "\(app.lastError ?? "")")
    fake.push(.answer(Self.wire([Self.leg]), source: .onDevice))
    app.read.start(t.id, f.id)
    await app.read.wait(f.id)
    #expect(saved(app, t, f).lines.map(\.id).count == 2)
    #expect(app.read.proposals[f.id] == nil)
  }

  /// 22.7 (spec 5c line 1411): "Use the cloud for this note" reads this note in the cloud, with no device call.
  @Test func useTheCloudForThisNoteSkipsTheDevice() async {
    let (app, fake, t, f) = rig(device: true)
    fake.push(.answer(Self.wire([Self.waist, Self.leg]), source: .inCloud, model: "m"))
    app.read.start(t.id, f.id, cloud: true)
    await answerSheet(app, .send)
    await app.read.wait(f.id)
    #expect(fake.requests.count == 1)
    #expect(fake.requests.first?.route.startsOnDevice == false, "the read went to the device first")
  }
}

