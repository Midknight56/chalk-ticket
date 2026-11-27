import ChalkLogic
import Foundation
import HybridKit
import Observation

/// A second reading that waits for signal. `approved`: the person said Send for it.
struct QueuedSecond: Codable, Equatable {
  var ticketId: String
  var fittingId: String
  var approved: Bool
  /// App Check or sign in refused after one refresh (spec B V48): waits for Try now, not for signal.
  var blocked: Bool? = nil
}

/// F3, the second reader before the cut (spec 5e C5, 16.A3; Android CoreSecond.kt): after Confirm lines a different,
/// larger cloud model reads the whole note again, with the state from before this fitting, and code compares the two
/// readings. Advisory only: it never changes the tailor's lines. The What goes up sheet shows every time. Offline or
/// busy, the reading waits with its own Send and runs when signal returns.
@MainActor @Observable
final class SecondReadService {
  static let queueKey = "chalk-ticket.secondQueue"
  /// App Check or sign in refused after the router's one refresh: the reading waits for Try now (spec B V48).
  static let blockedBy: Set<FailureKind> = [.appCheck, .unauthenticated]
  /// The cloud is out of reach or busy: the reading waits (Android: offline, rate limited, server busy, timeout).
  static let wait: Set<FailureKind> = [.offline, .rateLimited, .serverBusy, .timeout]

  @ObservationIgnored unowned let app: AppModel
  @ObservationIgnored private var running: [String: Task<Void, Never>] = [:]
  private(set) var credentialWaits: [String: CredentialWait] = [:]

  /// This service's question on the What goes up sheet, when one waits.
  var ask: Ask? { app.asks.pending.first { $0.owner == "second" } }

  init(app: AppModel) {
    self.app = app
  }

  /// The person's Second reader switch, an open cloud, the remote switch and a model to run.
  var allowed: Bool {
    app.shop?.secondReader == true && app.shop?.deviceOnly != true && app.config.isCloudOn
      && app.config.string("second_reader_enabled") != "false" && !app.config.modelList("model_second_reader").isEmpty
  }

  /// Called once a fitting is confirmed. Off when it may not run; else waiting, and the sheet comes first.
  func start(_ ticketId: String, _ fittingId: String) {
    guard running[fittingId] == nil else { return }
    guard allowed else {
      set(ticketId, fittingId, status: "off")
      return
    }
    set(ticketId, fittingId, status: "waiting")
    running[fittingId] = Task {
      await run(ticketId, fittingId, ask: true)
      running[fittingId] = nil
    }
  }

  /// Waits for a reading in tests.
  func wait(_ fittingId: String) async { await running[fittingId]?.value }

  /// One run, counted (4h). `ask` shows the sheet (the first try); a queued run already has its Send.
  /// Returns false when the reading must wait again.
  @discardableResult
  func run(_ ticketId: String, _ fittingId: String, ask: Bool) async -> Bool {
    app.usage.count("second_read_start")
    let done = await runRaw(ticketId, fittingId, ask: ask)
    switch fitting(ticketId, fittingId)?.secondReader?.status {
    case "agreed", "differs": app.usage.count("second_read_end")
    case "failed": app.usage.count("second_read_fail")
    default: break
    }
    return done
  }

  private func runRaw(_ ticketId: String, _ fittingId: String, ask: Bool) async -> Bool {
    guard let f = fitting(ticketId, fittingId), f.status == "confirmed", let ticket = app.ticket(ticketId) else { return true }
    let earlier = ModelRead.earlierRows(app.currentState(ticketId, uptoSeq: f.seq - 1).lines, chunk: f.noteText ?? "", cap: 12, rules: app.rules)
    let prompt = ModelRead.prompt(app.read.template, garment: ticket.garment.rawValue, earlier: earlier, text: f.noteText ?? "")
    if ask {
      guard await askBeforeCloud(prompt) else {
        set(ticketId, fittingId, status: "off")
        return true
      }
      if !app.signal.isOnline {
        enqueue(ticketId, fittingId)
        return true
      }
    } else {
      // A queued reading whose yes was taken back (Device model only, or the cloud turned off): nothing goes up.
      guard allowed else {
        set(ticketId, fittingId, status: "off")
        return true
      }
      // 18.9: the text is rebuilt now. When it is not the text approved at Send, the sheet shows again.
      if await app.asks.needsSheet(prompt, from: "second") {
        guard await askBeforeCloud(prompt) else {
          set(ticketId, fittingId, status: "off")
          return true
        }
      }
    }
    let limits = app.read.limits
    let credentialWait = CredentialWait()
    credentialWaits[fittingId] = credentialWait
    let previousModels = app.read.cloudModels(fittingId)
    let r = await app.runModel(app.read.spec("c5_second", afterModels: previousModels), prompt: prompt, generating: ReadAnswer.self,
                               credentialWait: credentialWait, check: { limits.check($0, "read-whole.wire.json") })
    if credentialWaits[fittingId] === credentialWait { credentialWaits[fittingId] = nil }
    guard let a = r.answer else {
      if Self.blockedBy.contains(r.failure ?? .other) {
        queued = queued.filter { $0.fittingId != fittingId } + [QueuedSecond(ticketId: ticketId, fittingId: fittingId, approved: true, blocked: true)]
        set(ticketId, fittingId, status: "waiting")
        return true
      }
      if Self.wait.contains(r.failure ?? .other) {
        if r.failure == .rateLimited { app.usage.count("cloud_429") }
        set(ticketId, fittingId, status: "waiting")
        if ask { enqueue(ticketId, fittingId) }
        return ask
      }
      // A broken answer after the router's repair try, or anything else: never counts as agreement.
      set(ticketId, fittingId, status: "failed")
      return true
    }
    let clauses = (f.review?.clauses ?? []).map { Clause(id: $0.id, start: $0.start, end: $0.end) }
    let note = f.noteText ?? ""
    let checked = Checker(app.rules).checkRead(answer: a.value.lines.map(\.wire), chunk: (note, 0), note: note, clauses: clauses,
                                               garment: ticket.garment.rawValue, origin: "cloud", newId: { ULID.make() })
    let mine = f.lines.filter { $0.status != "rejected" && $0.status != "proposed" }
    let result = Comparer(app.rules).compareReadings(mine, checked.lines, newId: { ULID.make() })
    let sameModel = a.modelName.map { previousModels.contains($0) } ?? false
    set(ticketId, fittingId, status: result.status, model: a.modelName, sameModel: sameModel, diffs: result.diffs.prefix(24).map(record))
    return true
  }

  /// The What goes up sheet with the exact prompt, every time (spec line 294: only the customer explanation may
  /// remember). True means Send.
  private func askBeforeCloud(_ payload: String) async -> Bool {
    app.usage.count("preview_shown")
    switch await app.asks.ask(payload, from: "second") {
    case .send:
      app.read.lastPayload = payload
      return true
    case .notNow:
      app.usage.count("preview_refused")
      return false
    case .keepPrivate:
      if var shop = app.shop {
        shop.deviceOnly = true
        app.saveShop(shop)
      }
      return false
    }
  }

  // MARK: Differences on S9

  /// The differences still open on the newest confirmed fitting.
  func openDiffs(_ ticketId: String) -> [(fitting: Fitting, diff: Fitting.SecondReader.Diff)] {
    guard let f = app.fittings(ticketId).last(where: { $0.status == "confirmed" }), let sr = f.secondReader, sr.status == "differs"
    else { return [] }
    return sr.diffs.filter { !$0.kept }.map { (f, $0) }
  }

  /// A meaning difference needs a decision before approval (16.A3). The others are notices.
  func blocks(_ ticketId: String) -> Bool { openDiffs(ticketId).contains { $0.diff.kind == "meaning" } }

  /// "Keep mine" on one difference (R16). When every difference is kept, the reading's kept flag is set.
  @discardableResult
  func keep(_ ticketId: String, _ fittingId: String, _ diffId: String) -> Bool {
    guard let ticket = app.ticket(ticketId), var f = fitting(ticketId, fittingId), var sr = f.secondReader,
          sr.diffs.contains(where: { $0.id == diffId }) else { return false }
    for i in sr.diffs.indices where sr.diffs[i].id == diffId { sr.diffs[i].kept = true }
    sr.kept = sr.diffs.allSatisfy(\.kept)
    f.secondReader = sr
    return app.saveFitting(ticket, f)
  }

  // MARK: Store

  private func fitting(_ ticketId: String, _ fittingId: String) -> Fitting? {
    app.fittings(ticketId).first { $0.id == fittingId }
  }

  /// Writes the reading's state on the fitting (the only field that changes after Confirm lines).
  private func set(_ ticketId: String, _ fittingId: String, status: String, model: String? = nil, sameModel: Bool = false,
                   diffs: [Fitting.SecondReader.Diff] = []) {
    guard let ticket = app.ticket(ticketId), var f = fitting(ticketId, fittingId) else { return }
    var sr = Fitting.SecondReader(status: status, diffs: diffs)
    sr.model = model.map { String($0.prefix(60)) }
    sr.at = Dates.stamp()
    if sameModel { sr.sameModel = true }
    f.secondReader = sr
    app.saveFitting(ticket, f)
  }

  private func record(_ d: ReadingDiff) -> Fitting.SecondReader.Diff {
    Fitting.SecondReader.Diff(id: d.id, kind: d.kind, key: String(d.key.prefix(60)), text: String(text(d).prefix(280)),
                              quote: String(d.quote.prefix(280)), kept: d.kept, candidate: d.candidate, confirmedLineId: d.aLineId)
  }

  /// The words for one difference, built by code from its kind and the second reader's own line.
  private func text(_ d: ReadingDiff) -> String {
    if d.kind == "missing" { return T("s9.sr.missing") }
    let what = d.candidate.map { c in
      Sentences(app.rules).sentence(part: c.part, side: c.side, op: c.op, kind: .change, nm: c.nm, unit: c.unit)
    }
    let parts = [what, d.quote.isEmpty ? nil : "\u{201C}\(d.quote)\u{201D}"].compactMap { $0 }
    return parts.isEmpty ? d.key : parts.joined(separator: ": ")
  }

  // MARK: Readings that wait for signal

  var queued: [QueuedSecond] {
    get { app.defaults.data(forKey: Self.queueKey).flatMap { try? JSONDecoder().decode([QueuedSecond].self, from: $0) } ?? [] }
    set {
      if newValue.isEmpty { app.defaults.removeObject(forKey: Self.queueKey) }
      else if let data = try? JSONEncoder().encode(newValue) { app.defaults.set(data, forKey: Self.queueKey) }
    }
  }

  /// Queued only after Send, so the job carries its yes.
  private func enqueue(_ ticketId: String, _ fittingId: String) {
    queued = queued.filter { $0.fittingId != fittingId } + [QueuedSecond(ticketId: ticketId, fittingId: fittingId, approved: true)]
    set(ticketId, fittingId, status: "waiting")
  }

  /// S14 Try now on a blocked reading: it runs now, with its Send.
  func tryNow(_ fittingId: String) async {
    guard let job = queued.first(where: { $0.fittingId == fittingId }) else { return }
    queued = queued.filter { $0.fittingId != fittingId }
    if !(await run(job.ticketId, job.fittingId, ask: false)) {
      queued = queued.filter { $0.fittingId != fittingId } + [QueuedSecond(ticketId: job.ticketId, fittingId: fittingId, approved: true)]
    }
  }

  /// S14 Remove: the reading stops waiting and nothing is sent.
  func remove(_ fittingId: String) {
    guard let job = queued.first(where: { $0.fittingId == fittingId }) else { return }
    queued = queued.filter { $0.fittingId != fittingId }
    set(job.ticketId, fittingId, status: "off")
  }

  /// When signal returns, while the app is open: each reading with its own Send runs; one with no Send never does.
  func signalChanged(_ online: Bool) async {
    guard online else { return }
    let waiting = queued
    // A reading with no Send never runs; a blocked one waits for Try now.
    queued = waiting.filter { !$0.approved || $0.blocked == true }
    for job in waiting {
      guard job.approved, job.blocked != true else { continue }
      if !(await run(job.ticketId, job.fittingId, ask: false)) {
        queued = queued.filter { $0.fittingId != job.fittingId } + [job]
      }
    }
  }
}

extension AppModel {
  /// Confirm lines (S6), then the second reader for that fitting.
  func confirmAndCheck(_ ticket: Ticket, _ fitting: Fitting) -> Bool {
    guard confirmFitting(ticket, fitting) else { return false }
    second.start(ticket.id, fitting.id)
    return true
  }
}
