#if DEBUG
import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting

/// Model flags for screen runs, debug builds only. The release build has no scripted model.
/// `-model device|none` sets the device model, `-fakeModel` turns the cloud on and scripts the reads,
/// `-noSignal` drops the signal, `-readFail quota` fails each read with a used up quota, `-slowRead` holds each
/// answer so the progress shows. `-fakeLinker` puts in a linker that only cancels, so S15 shows its account buttons;
/// `-signedIn <email>` shows the account as linked to that email.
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
    if Launch.has("-fakeLinker") { linker = DemoLinker() }
    if let email = Launch.value("-signedIn") {
      signedIn = true
      linkedEmail = email
    }
    // A screen run keeps its data between launches, so the switch follows this launch's flag both ways: a run with
    // -deviceOnly never leaves Device model only on for the next run.
    if Launch.has("-deviceOnly") || Launch.scripted, var s = shop, s.deviceOnly != Launch.has("-deviceOnly") {
      s.deviceOnly = Launch.has("-deviceOnly")
      saveShop(s)
    }
    guard Launch.has("-fakeModel"), let fake else { return }
    remote.set(KitConfig.cloudEnabledKey, "true")
    config.markFetched()
    let fail = Launch.value("-readFail") == "quota"
    // A device failure kind by its raw name ("device_quota", "device_missing", "device_busy"), on device calls only.
    let deviceFail = Launch.value("-readFail").flatMap(FailureKind.init(rawValue:))
    let slow = Launch.has("-slowRead")
    // Every copy answer changes a number, so the copy check refuses it and only the explanation fails.
    let copyFail = Launch.has("-copyFail")
    read.beforeCall = { prompt, whole in
      let side: AnswerSource = whole ? .inCloud : .onDevice
      var step: FakeBackend.Step = fail ? .http(429, "Resource exhausted") : .answer(Demo.answer(prompt, most: whole ? 24 : 2), source: side)
      if let deviceFail, !whole { step = .fail(deviceFail) }
      if slow { step = .slow(.seconds(60), step) }
      // One step per call: the stand in keeps to the row limit, so no answer is refused and asked again.
      fake.push(step)
    }
    let markedAnswer = Launch.has("-markedAnswer")
    copy.beforeCall = { [copyTable] prompt, device in
      let scripted = Demo.copy(prompt, copyTable, marked: markedAnswer)
      let text = copyFail ? scripted.replacingOccurrences(of: "1", with: "99") : scripted
      var step: FakeBackend.Step = .answer(text, source: device ? .onDevice : .inCloud)
      if slow { step = .slow(.seconds(60), step) }
      fake.push(step)
    }
  }
}

/// A plain stand in for the model: one line for each piece of the note that holds a number, with the part, the
/// operation and the side guessed from a few words.
/// Debug proof notes in the app's own Documents folder: failure kinds and counts only, never text or a token.
enum ProofNote {
  static func add(_ line: String) {
    guard let dir = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first else { return }
    let url = dir.appending(path: "proof.log")
    let data = Data("\(Dates.stamp()) \(line)\n".utf8)
    if let h = try? FileHandle(forWritingTo: url) {
      h.seekToEndOfFile()
      h.write(data)
      try? h.close()
    } else {
      try? data.write(to: url)
    }
  }
}

enum Demo {
  /// A stand in copy: each numbered English sentence read back into its part, work, side and amount, then said again
  /// with the language's own table words only ("Acortar manga, ambos: 1 cm."). Every number and unit stays, so the copy
  /// check passes. A sentence it cannot read keeps the old word swap.
  static func copy(_ prompt: String, _ table: CopyTable, marked: Bool = false) -> String {
    let lang: CopyLang = prompt.contains("into French") ? .fr : .es
    let en = table.dict(.en), to = table.dict(lang)
    let body = prompt.components(separatedBy: "Sentences:\n").last ?? ""
    let sentences = body.split(separator: "\n").map { line -> String in
      let s = String(line).replacingOccurrences(of: #"^\d+\.\s*"#, with: "", options: .regularExpression)
      let translation = said(s, en, to) ?? swapped(s, en, to)
      return marked ? "**\(translation)**" : translation
    }
    let data = try! JSONSerialization.data(withJSONObject: ["sentences": sentences])
    return String(decoding: data, as: UTF8.self)
  }

  /// The longest key whose English word the text starts with (or holds), case blind.
  private static func key(_ words: [String: String], in text: String, prefix: Bool) -> (key: String, word: String)? {
    let t = text.lowercased()
    return words.filter { !$0.value.isEmpty && (prefix ? t.hasPrefix($0.value.lowercased()) : t.contains($0.value.lowercased())) }
      .max { $0.value.count < $1.value.count }.map { ($0.key, $0.value) }
  }

  private static func said(_ sentence: String, _ en: CopyDict, _ to: CopyDict) -> String? {
    var s = sentence.trimmingCharacters(in: .whitespaces)
    if s.hasSuffix(".") { s.removeLast() }
    let work: String
    var place: String
    var amount = ""
    if s.hasPrefix("Finished "), let colon = s.firstIndex(of: ":") {
      work = to.fields["finished"] ?? ""
      place = String(s[s.index(s.startIndex, offsetBy: 9)..<colon])
      amount = String(s[s.index(after: colon)...])
    } else {
      guard let op = key(en.ops, in: s, prefix: true), let w = to.ops[op.key] else { return nil }
      work = w
      place = String(s.dropFirst(op.word.count))
      if let by = place.range(of: " by ", options: .backwards) {
        amount = String(place[by.upperBound...])
        place = String(place[..<by.lowerBound])
      }
    }
    place = place.trimmingCharacters(in: .whitespaces)
    if place.lowercased().hasPrefix("the ") { place = String(place.dropFirst(4)) }
    var side = ""
    for k in ["both", "left", "right"] {
      let w = (en.sides[k] ?? k).lowercased() + " "
      if place.lowercased().hasPrefix(w) {
        side = to.sides[k] ?? ""
        place = String(place.dropFirst(w.count))
      }
    }
    guard let part = key(en.parts, in: place, prefix: false), let shown = to.parts[part.key], !work.isEmpty else { return nil }
    amount = amount.trimmingCharacters(in: .whitespaces).replacingOccurrences(of: "about ", with: "")
    return "\(work) \(shown)" + (side.isEmpty ? "" : ", \(side)") + (amount.isEmpty ? "" : ": \(amount)") + "."
  }

  private static func swapped(_ sentence: String, _ en: CopyDict, _ to: CopyDict) -> String {
    var s = sentence
    for (k, word) in en.ops.merging(en.parts, uniquingKeysWith: { a, _ in a }) where !word.isEmpty {
      if let other = to.ops[k] ?? to.parts[k] { s = s.replacingOccurrences(of: word, with: other, options: .caseInsensitive) }
    }
    return s
  }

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

/// A linker for screen runs: every step cancels, so no Google or Apple page opens.
final class DemoLinker: AccountLinker {
  func linkGoogle() async -> LinkAnswer { .cancelled }
  func linkApple(_ token: AppleToken) async -> LinkAnswer { .cancelled }
  func peekShop(_ handle: LinkHandle) async -> ShopTree? { nil }
  func signInWith(_ handle: LinkHandle) async -> Bool { false }
  func signOut() async {}
}
#endif
