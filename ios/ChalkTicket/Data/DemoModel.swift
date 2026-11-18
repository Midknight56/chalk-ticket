#if DEBUG
import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting

/// Model flags for screen runs, debug builds only. The release build has no scripted model.
/// `-model device|none` sets the device model, `-fakeModel` turns the cloud on and scripts the reads,
/// `-noSignal` drops the signal, `-readFail quota` fails each read with a used up quota, `-slowRead` holds each
/// answer so the progress shows.
extension Launch {
  static func value(_ flag: String) -> String? {
    let args = ProcessInfo.processInfo.arguments
    guard let i = args.firstIndex(of: flag), i + 1 < args.count else { return nil }
    return args[i + 1]
  }

  static func has(_ flag: String) -> Bool { ProcessInfo.processInfo.arguments.contains(flag) }

  /// Screen runs use the scripted model: `-fakeModel`, `-seed` or `-screen`, unless `-realModel` asks for the real one.
  static var scripted: Bool { (has("-fakeModel") || seed || screen != nil) && !has("-realModel") }

  static var availability: (@Sendable () -> DeviceAvailability)? {
    switch value("-model") {
    case "device": { .available }
    case "none": { .deviceNotEligible }
    default: nil
    }
  }
}

extension AppModel {
  func applyModelFlags() {
    if Launch.has("-noSignal") { signal.forcedOffline = true }
    guard Launch.has("-fakeModel"), let fake else { return }
    remote.set(KitConfig.cloudEnabledKey, "true")
    config.markFetched()
    let fail = Launch.value("-readFail") == "quota"
    let slow = Launch.has("-slowRead")
    read.beforeCall = { prompt, whole in
      let side: AnswerSource = whole ? .inCloud : .onDevice
      var step: FakeBackend.Step = fail ? .http(429, "Resource exhausted") : .answer(Demo.answer(prompt, most: whole ? 24 : 2), source: side)
      if slow { step = .slow(.seconds(60), step) }
      // One step per call: the stand in keeps to the row limit, so no answer is refused and asked again.
      fake.push(step)
    }
  }
}

/// A plain stand in for the model: one line for each piece of the note that holds a number, with the part, the
/// operation and the side guessed from a few words.
enum Demo {
  static func answer(_ prompt: String, most: Int) -> String {
    guard let a = prompt.range(of: "<<<\n"), let b = prompt.range(of: "\n>>>", options: .backwards) else { return #"{"lines":[]}"# }
    let note = String(prompt[a.upperBound..<b.lowerBound])
    // A dot inside a number such as 1.5 does not end a piece.
    let pieces = note.replacingOccurrences(of: #"\.(\s|$)"#, with: ",", options: .regularExpression)
      .split(whereSeparator: { ",;\n".contains($0) }).map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
    var lines: [[String: Any]] = []
    for p in pieces where p.contains(where: \.isNumber) && lines.count < most {
      let lower = p.lowercased()
      func has(_ w: String) -> Bool { lower.contains(w) }
      let part = has("sleeve") ? "sleeve_hem" : has("waist") ? "waist" : has("bust") ? "bust" : has("leg") ? "leg_hem" : has("hem") ? "hem" : "other"
      let op = has(" in") ? "take_in" : has(" out") ? "let_out" : has("up") || has("shorten") ? "shorten" : has("down") ? "lengthen" : "other"
      let side = has("both") ? "both" : has("left") ? "left" : has("right") ? "right" : "none"
      var line: [String: Any] = ["part": part, "op": op, "side": side, "unit": has("cm") ? "cm" : "none", "basis": "unstated", "quote": p]
      if let n = Double(p.split(separator: " ").first { Double($0) != nil } ?? "") { line["amount"] = n }
      lines.append(line)
    }
    let data = (try? JSONSerialization.data(withJSONObject: ["lines": lines])) ?? Data()
    return String(decoding: data, as: UTF8.self)
  }
}
#endif
