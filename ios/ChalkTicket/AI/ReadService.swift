import ChalkLogic
import Foundation
import HybridKit
import Observation

/// Signal from the system's network path, with an override so a screen test can show "No signal".
nonisolated final class SignalHub: SignalSource, @unchecked Sendable {
  let path = PathSignal()
  private let lock = NSLock()
  private var forced = false

  var forcedOffline: Bool {
    get { lock.withLock { forced } }
    set { lock.withLock { forced = newValue } }
  }

  var isOnline: Bool { !forcedOffline && path.isOnline }
}

/// Values the cloud settings service gave (Remote Config in the app). Empty until a fetch worked; a debug run can set
/// them.
nonisolated final class RemoteValues: ConfigSource, @unchecked Sendable {
  private let lock = NSLock()
  private var values: [String: String] = [:]

  func string(_ key: String) -> String? { lock.withLock { values[key] } }
  func set(_ key: String, _ value: String) { lock.withLock { values[key] = value } }
}

/// The model read: start, stop and show a read, queue one for when signal returns. The device reads small parts; with
/// no device model the cloud reads the whole note once, after the person sees the exact text on the What goes up
/// sheet. The model only proposes: shared code grounds every quote in the note and builds the lines.
@MainActor @Observable
final class ReadService {
  static let queueKey = "chalk-ticket.readQueue"
  static let cloudModelsKey = "chalk-ticket.readCloudModels"
  /// The next chunk to read per fitting, for "Read the rest" (spec 6c step 4, web chalk-ticket.readRest).
  static let restKey = "chalk-ticket.readRest"
  static let features = ["c1_read", "c4_read_whole", "c5_second"]

  struct Progress {
    var part: Int
    var of: Int
    let credentialWait: CredentialWait

    var text: String { credentialWait.text ?? T("s6.reading", ["i": "\(part)", "n": "\(of)"]) }
  }

  /// The What goes up sheet waiting for an answer, bound to this exact text.

  @ObservationIgnored unowned let app: AppModel
  @ObservationIgnored let router: HybridRouter
  @ObservationIgnored let limits: ReadLimits
  @ObservationIgnored let template: String
  /// Spec 5d: repair.txt, trimmed. The read's What goes up sheet shows it (spec line 3439).
  @ObservationIgnored let repairText: String
  @ObservationIgnored private var running: [String: Task<Void, Never>] = [:]
  /// Debug runs script the fake model here, just before each call.
  @ObservationIgnored var beforeCall: ((_ prompt: String, _ whole: Bool) -> Void)?

  var progress: [String: Progress] = [:]
  /// A new reading of a draft that already has model lines waits here until "Use new lines" (6.1).
  var proposals: [String: ReadResult] = [:]
  var errors: [String: String] = [:]
  /// Fittings with chunks left unread, and the next chunk of each. Kept on this device so the offer survives a restart.
  var rest: [String: Int] = [:]
  /// This service's question on the What goes up sheet, when one waits.
  var ask: Ask? { app.asks.pending.first { $0.owner == "read" } }
  /// The last failure's kind and detail, for the log and tests.
  @ObservationIgnored var lastFailure: String?
  /// Tests listen to this service's error log lines here (RunTrace).
  @ObservationIgnored var trace: ((String) -> Void)?
  static let lastSentKey = "chalk-ticket.lastSent"
  /// The wait after a 429 that names none.
  static let quotaWait: TimeInterval = 60
  /// The last text that went to the cloud and when, for the read only What goes up page (S17, kept in the defaults).
  var lastSent: LastSent?
  /// The last text sent; setting it keeps the time of the Send.
  var lastPayload: String? {
    get { lastSent?.text }
    set { if let newValue { noteSent(newValue) } else { lastSent = nil } }
  }

  func noteSent(_ text: String) {
    lastSent = LastSent(text: text, at: Dates.stamp())
    if let data = try? JSONEncoder().encode(lastSent) { app.defaults.set(data, forKey: Self.lastSentKey) }
  }

  init(app: AppModel) {
    self.app = app
    router = app.modelRouter()
    limits = ReadLimits(guards: (try? SchemaGuard.folder(app.sharedURL.appending(path: "schemas/ai"))) ?? [:])
    template = (try? String(contentsOf: app.sharedURL.appending(path: "prompts/read.txt"), encoding: .utf8)) ?? ""
    repairText = ((try? String(contentsOf: app.sharedURL.appending(path: "prompts/repair.txt"), encoding: .utf8)) ?? "")
      .trimmingCharacters(in: .whitespacesAndNewlines)
    lastSent = app.defaults.data(forKey: Self.lastSentKey).flatMap { try? JSONDecoder().decode(LastSent.self, from: $0) }
    rest = app.defaults.dictionary(forKey: Self.restKey) as? [String: Int] ?? [:]
  }

  /// c1 reads small parts on the device only: a part never reaches the cloud without the sheet. c4 reads the whole note
  /// in the cloud and c5 checks it with the second reader.
  /// The device answer cap. The read answer holds at most 4 lines (`read.wire.json` maxItems). A real line took about
  /// 60 tokens, so 4 lines with long quotes fit well under 600; a longer answer is a runaway that stops here and fails
  /// fast instead of filling the device's 4096 token window.
  static let deviceAnswerTokens = 600

  func spec(_ id: String, afterModels: [String] = []) -> FeatureSpec {
    let read = app.config.modelList("model_read_cloud")
    let down = app.config.modelList("model_step_down")
    switch id {
    case "c1_read":
      return FeatureSpec(id: id, mode: .preferOnDevice, cloudModels: [], deviceAnswerTokens: Self.deviceAnswerTokens)
    case "c4_read_whole":
      return FeatureSpec(id: id, mode: .onlyInCloud, cloudModels: ModelRead.readChain(read: read, stepDown: down))
    case "c1_read_cloud":
      // Spec C 1201 and 1260: the small read's cloud side is the whole read's chain, S17 first. Counted as c1_read.
      return FeatureSpec(id: "c1_read", mode: .onlyInCloud, cloudModels: ModelRead.readChain(read: read, stepDown: down))
    default:
      let second = app.config.modelList("model_second_reader")
      let chain: [String]
      if afterModels.isEmpty {
        chain = ModelRead.secondChain(read: read, second: second, stepDown: down)
      } else {
        let candidates = ModelRead.readChain(read: second, stepDown: down)
        chain = candidates.filter { !afterModels.contains($0) } + candidates.filter { afterModels.contains($0) }
      }
      return FeatureSpec(id: id, mode: .onlyInCloud, cloudModels: chain)
    }
  }

  /// The answering cloud models for this fitting, kept with this shop's local reading data.
  private var cloudModelsByFitting: [String: [String]] {
    get { app.defaults.dictionary(forKey: Self.cloudModelsKey) as? [String: [String]] ?? [:] }
    set { app.defaults.set(newValue, forKey: Self.cloudModelsKey) }
  }

  func cloudModels(_ fittingId: String) -> [String] { cloudModelsByFitting[fittingId] ?? [] }

  var cloudAllowed: Bool { app.config.isCloudOn }

  /// Device failures whose chunk may go to the cloud. A device refusal (guardrail) is not one: it never goes to the cloud.
  static let cloudFallback: Set<FailureKind> = [.contextTooLong, .deviceMissing, .deviceBusy, .deviceQuota]

  /// The cloud is on, signal is here and the shop is not Device model only.
  var canFallBack: Bool { cloudAllowed && app.signal.isOnline && app.shop?.deviceOnly != true }

  /// Follow the same observable model state as the status chip.
  private var deviceReady: Bool { app.gateState == .ready }

  /// Who reads the note now: device, cloud, deviceOnly or none (the S5 line).
  var who: String {
    if app.shop?.deviceOnly == true { return deviceReady ? "deviceOnly" : "none" }
    if deviceReady { return "device" }
    return app.signal.isOnline && cloudAllowed ? "cloud" : "none"
  }

  /// No model, no signal, the cloud allowed: the read can wait for signal.
  var canQueue: Bool { who == "none" && app.shop?.deviceOnly != true && !app.signal.isOnline && cloudAllowed }

  func hasRest(_ fittingId: String) -> Bool { rest[fittingId] != nil }

  /// "Read the rest": the next chunks onto the draft.
  func readRest(_ ticketId: String, _ fittingId: String) { start(ticketId, fittingId, from: rest[fittingId] ?? 0) }

  private func setRest(_ fittingId: String, _ next: Int?) {
    rest[fittingId] = next
    app.defaults.set(rest, forKey: Self.restKey)
  }

  /// `cloud`: "Use the cloud for this note" (spec 5c), so this read makes no device call.
  func start(_ ticketId: String, _ fittingId: String, from: Int = 0, cloud: Bool = false) {
    guard running[fittingId] == nil, let ticket = app.ticket(ticketId),
          let f = app.fittings(ticketId).first(where: { $0.id == fittingId }), f.status == "draft",
          !(f.noteText ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
    let deviceReady = !cloud && self.deviceReady
    // Spec 5c planRead (T-22): no device model and no cloud is lines by hand, with no model call.
    if plan(deviceReady ? .ready : .missing, .none).kind == .hand { return }
    errors[fittingId] = nil
    app.usage.count("note_read_start")
    running[fittingId] = Task { await run(ticket, f, deviceReady: deviceReady, from: from) }
  }

  func stop(_ fittingId: String) {
    running.removeValue(forKey: fittingId)?.cancel()
    progress[fittingId] = nil
  }

  /// Waits for the read in tests.
  func wait(_ fittingId: String) async { await running[fittingId]?.value }

  private func run(_ ticket: Ticket, _ f: Fitting, deviceReady: Bool, from: Int = 0) async {
    let fid = f.id
    // A new reading of a draft that already has model lines waits as a proposal (6.1); the first goes straight on.
    // "Read the rest" adds to this reading; only a new reading from the start waits as a proposal.
    let again = from == 0 && f.lines.contains { $0.origin != "manual" }
    defer {
      // Stop already cleared this read. A new read may have started while the model call was ending.
      if !Task.isCancelled {
        running[fid] = nil
        progress[fid] = nil
      }
    }
    do {
      let earlier = app.currentState(ticket.id).lines
      let credentialWait = CredentialWait()
      let r = try await read(note: f.noteText ?? "", clauses: (f.review?.clauses ?? []).map { Clause(id: $0.id, start: $0.start, end: $0.end) },
                             garment: ticket.garment.rawValue, earlier: earlier, deviceReady: deviceReady, from: from,
                             credentialWait: credentialWait) { [weak self] part, of in
        self?.progress[fid] = Progress(part: part, of: of, credentialWait: credentialWait)
      }
      // Merge onto the newest copy: the person may have added a line while the model read.
      guard !Task.isCancelled, let latest = app.fittings(ticket.id).first(where: { $0.id == fid }), latest.status == "draft" else { return }
      if again {
        proposals[fid] = r
      } else if app.saveFitting(ticket, ModelRead.merge(latest, r, now: Dates.stamp())),
                !r.models.isEmpty {
        cloudModelsByFitting[fid] = ModelRead.readChain(read: cloudModels(fid), stepDown: r.models)
      }
      setRest(fid, r.next)
      // A refused chunk is manual work: its sentences are boxed, and S6 says the read did not finish.
      if r.refused { errors[fid] = ModelRead.errorKey(FailureKind.guardrail.rawValue) }
      app.usage.count("note_read_end")
    } catch {
      guard !Task.isCancelled else { return }
      lastFailure = String(describing: error)
      #if DEBUG
      AppModel.log.info("read failed: \(self.lastFailure ?? "", privacy: .public)")
      #endif
      let kind = (error as? HybridError)?.kind
      errors[fid] = ModelRead.errorKey(kind?.rawValue ?? "")
      app.usage.count("note_read_fail")
      if kind == .rateLimited {
        app.usage.count("cloud_429")
        // Every cloud model refused (18.12): the read waits as one job for the time the answer asked for.
        if !deviceReady {
          let asked = FailureClassifier.retryAfter(error) ?? Self.quotaWait
          queue(ticket.id, fid, until: Date().addingTimeInterval(asked))
        }
      }
    }
  }

  func cloudPreview(_ ticket: Ticket, note: String) -> String {
    prompt(app.maskedNote(note, ticket: ticket), garment: ticket.garment.rawValue,
           earlier: app.currentState(ticket.id).lines, whole: true)
  }

  private func prompt(_ text: String, garment: String, earlier: [StateLine], whole: Bool) -> String {
    // Spec line 1315: earlier state as short rows, 4 on the device, 12 in the cloud.
    let rows = ModelRead.earlierRows(earlier, chunk: text, cap: whole ? 12 : 4, rules: app.rules)
    return ModelRead.prompt(template, garment: garment, earlier: rows, text: text)
  }

  /// Reads a note: small parts on the device, or the whole note once in the cloud.
  func read(note: String, clauses: [Clause], garment: String, earlier: [StateLine], deviceReady: Bool, from: Int = 0,
            credentialWait: CredentialWait? = nil, progress: (Int, Int) -> Void) async throws -> ReadResult {
    let whole = !deviceReady
    let all = whole ? Chunker.wholeChunk(note) : Chunker(app.rules).smallChunks(note)
    // Spec 6c step 4: at most chunksPerRead small chunks in one go, starting at `from`.
    let start = whole ? 0 : min(max(0, from), all.count)
    let chunks = Array(all[start..<min(all.count, start + app.rules.limits.chunksPerRead)])
    let next = start + chunks.count < all.count ? start + chunks.count : nil
    let checker = Checker(app.rules)
    var lines: [Line] = []
    var dropped: [Dropped] = []
    var sources = Set<String>()
    var models: [String] = []
    // One What goes up yes covers the cloud fallback of every later chunk of this read.
    var cloudYes = false
    // "Not this time" with the device model ready: the rest of this read stays on the device (planRead ONLY_ON_DEVICE).
    var deviceOnlyRead = false
    var refused = false
    for (n, chunk) in chunks.enumerated() {
      try Task.checkCancellation()
      progress(n + 1, chunks.count)
      let prompt = prompt(chunk.text, garment: garment, earlier: earlier, whole: whole)
      if whole { _ = try await confirm(prompt, gate: .missing) }
      let file = whole ? "read-whole.wire.json" : "read.wire.json"
      beforeCall?(prompt, whole)
      var cloud = whole
      var a = await askChunk(prompt, cloud: cloud, whole: whole, file: file, credentialWait: credentialWait)
      if !whole, !deviceOnlyRead, case let .failed(kind, _) = a, Self.cloudFallback.contains(kind), canFallBack {
        if !cloudYes, try await confirm(prompt, gate: .ready).mode == .onlyOnDevice {
          // The chunk gets no line and the read goes on, on the device. R6 boxes the chunk's sentences.
          deviceOnlyRead = true
          sources.insert("device")
          continue
        }
        cloudYes = true
        cloud = true
        beforeCall?(prompt, true)
        a = await askChunk(prompt, cloud: true, whole: false, file: file, credentialWait: credentialWait)
      }
      try Task.checkCancellation()
      guard case .rows(var rows, var source, let modelName, var reported) = a else {
        guard case let .failed(kind, detail) = a else { continue }
        // Spec 5c: two broken answers, or a refusal (spec line 3815): the chunk gets no line and the read goes on. The
        // side still counts, so R6 boxes the chunk's sentences.
        guard kind == .badOutput || kind == .guardrail else { throw HybridError(kind, detail) }
        sources.insert(cloud ? "cloud" : "device")
        if kind == .guardrail { refused = true }
        continue
      }
      if source == .inCloud { lastPayload = prompt }
      if let m = modelName, !m.isEmpty, !models.contains(m) { models.append(m) }
      func check(_ rows: [ReadRow], _ source: AnswerSource, _ reported: Bool) -> ChalkLogic.CheckResult {
        checker.checkRead(answer: rows.map(\.wire), chunk: (chunk.text, chunk.start), note: note, clauses: clauses,
                          garment: garment, origin: Self.side(source, reported), newId: { ULID.make() })
      }
      var c = check(rows, source, reported)
      // Spec 5d, once per chunk: quotes not in the note get one repair turn on the same side. The repaired answer
      // replaces the first; a repair call that fails keeps the first.
      let failed = c.dropped.filter { $0.reason == "quote_not_in_note" }
      if !failed.isEmpty {
        let repair = prompt + "\n\n" + repairText.replacingOccurrences(of: "{N}", with: "\(failed.count)")
          .replacingOccurrences(of: "{LIST}", with: failed.map { "- \"\($0.quote)\"" }.joined(separator: "\n"))
        let onCloud = source == .inCloud
        beforeCall?(repair, onCloud)
        if case let .rows(again, s2, m2, r2) = await callChunk(repair, cloud: onCloud, whole: whole, file: file,
                                                              credentialWait: credentialWait) {
          try Task.checkCancellation()
          if s2 == .inCloud { lastPayload = repair }
          if let m2, !m2.isEmpty, !models.contains(m2) { models.append(m2) }
          rows = again
          source = s2
          reported = r2
          c = check(rows, source, reported)
        }
      }
      sources.insert(Self.side(source, reported))
      lines += c.lines
      dropped += c.dropped
    }
    var r = ReadResult(lines: lines, dropped: dropped, readBy: ModelRead.readBy(sources), models: models, next: next)
    r.refused = refused
    return r
  }

  /// R40: the line origin and read side. An answer whose side the backend did not report is unknown, never cloud
  /// (web read.ts sideOf, Android Core.kt).
  nonisolated static func side(_ source: AnswerSource, _ reported: Bool) -> String {
    !reported ? "unknown" : source == .onDevice ? "device" : "cloud"
  }

  /// One chunk's answer, or why there is none. The last value is the kit's sourceReported.
  enum ChunkAnswer {
    case rows([ReadRow], AnswerSource, String?, Bool)
    case failed(FailureKind, String)
  }

  /// Spec 5c: an answer that breaks on decode is asked once more. A refusal never is (spec line 3815).
  private func askChunk(_ prompt: String, cloud: Bool, whole: Bool, file: String, credentialWait: CredentialWait?) async -> ChunkAnswer {
    let first = await callChunk(prompt, cloud: cloud, whole: whole, file: file, credentialWait: credentialWait)
    if case .failed(.badOutput, _) = first {
      // A known fallback: the broken answer is logged, then asked once more.
      RunTrace.add("bad_output \(cloud || whole ? "cloud" : "device")", trace)
      return await callChunk(prompt, cloud: cloud, whole: whole, file: file, credentialWait: credentialWait)
    }
    return first
  }

  /// One call: the whole note in the cloud, a small part in the cloud (the fallback), or a small part on the device.
  private func callChunk(_ prompt: String, cloud: Bool, whole: Bool, file: String, credentialWait: CredentialWait?) async -> ChunkAnswer {
    let limits = self.limits
    if whole || cloud {
      return Self.map(await app.runModel(spec(whole ? "c4_read_whole" : "c1_read_cloud"), prompt: prompt, generating: ReadAnswer.self,
                                        credentialWait: credentialWait, check: { limits.check($0, file) }))
    }
    return Self.map(await router.run(spec("c1_read"), prompt: prompt, generating: DeviceReadAnswer.self, check: { limits.check($0, file) }))
  }

  private static func map<T: ReadShape>(_ outcome: RunOutcome<T>) -> ChunkAnswer {
    if let a = outcome.answer { return .rows(a.value.lines, a.source, a.modelName, a.sourceReported) }
    if case let .failed(kind, detail) = outcome { return .failed(kind, detail) }
    return .failed(.other, "")
  }

  /// Spec 5c planRead for this read: the gate, the cloud switch with Device model only, the signal, the sheet's answer.
  func plan(_ gate: PlanRead.Gate, _ preview: PlanRead.Preview) -> PlanRead.Plan {
    PlanRead.plan(gate: gate, cloudOn: cloudAllowed && app.shop?.deviceOnly != true, online: app.signal.isOnline, preview: preview)
  }

  /// The What goes up sheet, then planRead: Send goes on. Not this time keeps this read on the device when the model is
  /// ready, else stops. Device model only does the same and keeps every later note on this device.
  private func confirm(_ text: String, gate: PlanRead.Gate) async throws -> PlanRead.Plan {
    app.usage.count("preview_shown")
    let preview: PlanRead.Preview
    switch await app.asks.ask(text, from: "read", repair: repairText) {
    case .send: preview = .send
    case .notNow:
      app.usage.count("preview_refused")
      preview = .notNow
    case .keepPrivate: preview = .deviceOnly
    }
    let p = plan(gate, preview)
    if p.setDeviceOnly, var shop = app.shop {
      shop.deviceOnly = true
      app.saveShop(shop)
    }
    if p.kind == .hand { throw HybridError(.declined, preview == .notNow ? "kept for later" : "kept on this device, and no model is here") }
    return p
  }

  /// "Use new lines" on S6: the waiting reading replaces the untouched model proposals of the newest draft.
  func useNew(_ ticketId: String, _ fittingId: String) {
    guard let r = proposals[fittingId], let ticket = app.ticket(ticketId),
          let latest = app.fittings(ticketId).first(where: { $0.id == fittingId }), latest.status == "draft" else { return }
    if app.saveFitting(ticket, ModelRead.useNewLines(latest, r, now: Dates.stamp())) {
      cloudModelsByFitting[fittingId] = r.models.isEmpty ? nil : r.models
      proposals[fittingId] = nil
    }
  }

  // MARK: Reads that wait for signal

  var queued: [[String]] {
    get { app.defaults.array(forKey: Self.queueKey) as? [[String]] ?? [] }
    set { app.defaults.set(newValue, forKey: Self.queueKey) }
  }

  /// One job per fitting. `until`: a 429 asked for this wait (spec 5c), and the read does not run before it.
  func queue(_ ticketId: String, _ fittingId: String, until: Date? = nil) {
    queued = queued.filter { !Self.isFor($0, fittingId) } + [[ticketId, fittingId] + (until.map { [String($0.timeIntervalSince1970)] } ?? [])]
    guard let until else { return }
    Task { [weak self] in
      try? await Task.sleep(for: .seconds(max(0, until.timeIntervalSinceNow) + 1))
      guard let self, self.app.signal.isOnline else { return }
      self.signalChanged(true)
    }
  }

  private static func isFor(_ entry: [String], _ fittingId: String) -> Bool { entry.count >= 2 && entry[1] == fittingId }

  /// When a read that met 429 may run again; nil when it waits only for signal.
  func dueAt(_ fittingId: String) -> Date? {
    queued.first { Self.isFor($0, fittingId) }.flatMap { $0.count > 2 ? Double($0[2]) : nil }.map(Date.init(timeIntervalSince1970:))
  }

  /// S14 Remove: the read stops waiting and nothing is sent.
  func removeQueued(_ fittingId: String) {
    queued = queued.filter { !Self.isFor($0, fittingId) }
  }

  /// S14 Run now: this read starts now (with signal), with its What goes up sheet as any read.
  func runNow(_ ticketId: String, _ fittingId: String) {
    removeQueued(fittingId)
    start(ticketId, fittingId)
  }

  /// Queued reads run when signal returns, while the app is open.
  func signalChanged(_ online: Bool) {
    guard online else { return }
    let now = Date()
    let due = queued.filter { $0.count >= 2 && (dueAt($0[1]) ?? .distantPast) <= now }
    queued = queued.filter { $0.count >= 2 && (dueAt($0[1]) ?? .distantPast) > now }
    for job in due { start(job[0], job[1]) }
  }
}
