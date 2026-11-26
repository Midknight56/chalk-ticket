import ChalkLogic
import Foundation
import FoundationModels
import HybridKit
import Observation

/// The cloud's copy shape. No limits here: the cloud refuses a guide schema with limits, so the count is checked after
/// the answer (`CopyCheck`).
@Generable
nonisolated struct CopyAnswer: CopyShape {
  var sentences: [String]
}

/// The device's copy shape: one sentence a call, so it can carry the limit the cloud refuses.
@Generable
nonisolated struct DeviceCopyAnswer: CopyShape {
  @Guide(.maximumCount(1)) var sentences: [String]
}

nonisolated protocol CopyShape: Generable, Sendable {
  var sentences: [String] { get }
}

enum CopyResult: Equatable {
  case ok([String], device: Bool)
  case failed
  case needsSignal
}

/// C7 customer copy (spec 5g, the same as web/src/ai/copy.ts): the code built English sentences, numbered, at most 6 a
/// cloud call and 1 a device call. Code checks every answer; one retry on the same side, then the English copy stays.
/// The cloud goes first; the device takes over, one sentence a call, only when the cloud is out of reach.
@MainActor @Observable
final class CopyService {
  static let cloudChunk = 6
  static let deviceChunk = 1
  /// One short sentence: about 40 tokens. A longer answer is a runaway and stops here.
  static let deviceAnswerTokens = 120
  /// The cloud is out of reach or the person kept the text here: the device may take over.
  static let wait: Set<FailureKind> = [.rateLimited, .serverBusy, .offline, .timeout, .cloudOff, .declined]
  static let language: [CopyLang: String] = [.es: "Spanish", .fr: "French"]

  @ObservationIgnored unowned let app: AppModel
  @ObservationIgnored let router: HybridRouter
  @ObservationIgnored let template: String

  /// This service's question on the What goes up sheet, when one waits.
  var ask: Ask? { app.asks.pending.first { $0.owner == "copy" } }
  /// R-32: the batches a copy finished before it stopped for no signal, by language and sentences. The next try of the
  /// same copy starts at the first batch not done; an ok or failed copy forgets them.
  @ObservationIgnored var progress: [String: (out: [String], device: Bool)] = [:]
  /// Debug runs script the fake model here, just before each call.
  @ObservationIgnored var beforeCall: ((_ prompt: String, _ device: Bool) -> Void)?

  init(app: AppModel) {
    self.app = app
    router = app.modelRouter()
    template = (try? String(contentsOf: app.sharedURL.appending(path: "prompts/copy.txt"), encoding: .utf8)) ?? ""
  }

  func copySpec(_ id: String, device: Bool) -> FeatureSpec {
    device
      ? FeatureSpec(id: id, mode: .onlyOnDevice, cloudModels: [], deviceAnswerTokens: Self.deviceAnswerTokens)
      : FeatureSpec(id: id, mode: .preferInCloud, cloudModels: app.config.modelList("model_copy"), deviceAfterCloud: false)
  }

  func prompt(_ sentences: [String], _ lang: CopyLang) -> String {
    let numbered = sentences.enumerated().map { "\($0.offset + 1). \($0.element)" }.joined(separator: "\n")
    return template.replacingOccurrences(of: "{LANGUAGE}", with: Self.language[lang] ?? "")
      .replacingOccurrences(of: "{NUMBERED}", with: numbered)
  }

  /// Makes the copy and counts copy_start, then copy_end or copy_fail.
  func makeCopy(_ sentences: [String], _ lang: CopyLang, credentialWait: CredentialWait? = nil) async -> CopyResult {
    app.usage.count("copy_start")
    let r = await translate(sentences, lang, credentialWait: credentialWait)
    app.usage.count(r == .failed || r == .needsSignal ? "copy_fail" : "copy_end")
    return r
  }

  private func translate(_ sentences: [String], _ lang: CopyLang, credentialWait: CredentialWait?) async -> CopyResult {
    let deviceReady = app.gate.isReady
    var device = app.shop?.deviceOnly == true || !app.config.isCloudOn
    let key = lang.rawValue + "\n" + sentences.joined(separator: "\n")
    let kept = progress.removeValue(forKey: key)
    var usedDevice = kept?.device ?? false
    var out = kept?.out ?? []
    var rest = sentences.dropFirst(out.count)
    let sides = CopyCheck.sides(app.copyTable, lang)
    while !rest.isEmpty {
      let chunk = Array(rest.prefix(device ? Self.deviceChunk : Self.cloudChunk))
      let text = prompt(chunk, lang)
      let check: @Sendable (any CopyShape) -> HybridKit.CheckResult = { a in
        CopyCheck.check(chunk, a.sentences, sides: sides).map { .fail(rule: Self.rule($0)) } ?? .pass
      }
      var failure: FailureKind?
      if device {
        beforeCall?(text, true)
        let r = await router.run(copySpec("c7_copy", device: true), prompt: text, generating: DeviceCopyAnswer.self, check: { check($0) })
        if let a = r.answer { out += a.value.sentences; usedDevice = true } else { failure = r.failure ?? .other }
        #if DEBUG
        if case let .failed(_, detail) = r {
          let availability = await app.backend.deviceAvailability()
          ProofNote.add("device detail: \(detail.prefix(200)) ready \(app.gate.isReady) \(availability)")
        }
        #endif
      } else {
        failure = await askBeforeCloud(text)
        if failure == nil {
          beforeCall?(text, false)
          let r = await app.runModel(copySpec("c7_copy", device: false), prompt: text, generating: CopyAnswer.self,
                                     credentialWait: credentialWait, check: { check($0) })
          if let a = r.answer {
            out += a.value.sentences
            if a.source == .onDevice { usedDevice = true }
          } else {
            failure = r.failure ?? .other
          }
        }
      }
      if let failure {
        #if DEBUG
        ProofNote.add("copy failed: \(failure.rawValue) device \(device)")
        #endif
        if failure == .rateLimited { app.usage.count("cloud_429") }
        // Every cloud model refused or no signal: once more on the device, one sentence a call, when it is ready.
        if !device && Self.wait.contains(failure) && deviceReady {
          device = true
          continue
        }
        guard Self.wait.contains(failure) else { return .failed }
        progress[key] = (out, usedDevice)
        return .needsSignal
      }
      rest = rest.dropFirst(chunk.count)
    }
    return .ok(out, device: usedDevice)
  }

  /// The plain sentence put back to the model on the one retry.
  nonisolated static func rule(_ reason: String) -> String {
    switch reason {
    case "count": "Give back exactly one translated sentence for each numbered sentence."
    case "numbers": "Keep every number exactly as written."
    case "unit": "Keep cm and in exactly as written."
    case "side": "Keep every left and right exactly as written."
    default: "Translate every sentence. None may be empty."
    }
  }

  /// The What goes up sheet before a cloud call. Nil means Send; else the failure that stops the cloud try.
  private func askBeforeCloud(_ text: String) async -> FailureKind? {
    guard router.willUseCloud(copySpec("c7_copy", device: false)) else { return nil }
    app.usage.count("preview_shown")
    let decision = await app.asks.ask(text, from: "copy")
    switch decision {
    case .send:
      app.read.lastPayload = text
      return nil
    case .notNow:
      app.usage.count("preview_refused")
      return .declined
    case .keepPrivate:
      if var shop = app.shop {
        shop.deviceOnly = true
        app.saveShop(shop)
      }
      return .declined
    }
  }
}
