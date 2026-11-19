import Foundation

/// Customer copy check (spec 5g, checkCopy, the same as shared/logic/copyCheck.ts): same count, the same numbers, every
/// cm and in kept, no empty sentence.
public enum CopyCheck {
  static let number = try! NSRegularExpression(pattern: "\\d+(?:[.,]\\d+)?")
  /// A unit is cm or in right after a number, so the word "in" in "take in" is not one.
  static let unit = try! NSRegularExpression(pattern: "\\d\\s*(cm|in)(?!\\p{L})")

  static func numbers(_ s: String) -> [Double] {
    let ns = s as NSString
    return number.matches(in: s, range: NSRange(location: 0, length: ns.length))
      .compactMap { Double(ns.substring(with: $0.range).replacingOccurrences(of: ",", with: ".")) }.sorted()
  }

  static func units(_ s: String) -> [String] {
    let ns = s as NSString
    return unit.matches(in: s, range: NSRange(location: 0, length: ns.length)).map { ns.substring(with: $0.range(at: 1)) }
  }

  /// nil when the copy passes, else the reason: count, empty, numbers or unit.
  public static func check(_ sent: [String], _ got: [String], sides: [String: String] = [:]) -> String? {
    if got.count != sent.count { return "count" }
    for i in sent.indices {
      if got[i].trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return "empty" }
      if numbers(sent[i]) != numbers(got[i]) { return "numbers" }
      var have = units(got[i])
      for u in units(sent[i]) {
        guard let at = have.firstIndex(of: u) else { return "unit" }
        have.remove(at: at)
      }
      // R-33: each left and right of the English sentence is in the copy as often, never swapped or dropped.
      for (e, t) in sides where count(t, in: got[i], stem: true) != count(e, in: sent[i], stem: false) { return "side" }
    }
    return nil
  }

  /// R-33: the copy language's left and right words (strings.<lang>.json "sides"), keyed by the English word.
  public static func sides(_ table: CopyTable, _ lang: CopyLang) -> [String: String] {
    let en = table.dict(.en).sides
    let there = table.dict(lang).sides
    var out: [String: String] = [:]
    for k in ["left", "right"] { if let e = en[k], let t = there[k], !e.isEmpty, !t.isEmpty { out[e.lowercased()] = t.lowercased() } }
    return out
  }

  /// How many times a word stands alone in s. With stem, the word may also end in o or a dropped and any letters
  /// added, so izquierdo also finds izquierda and droit finds droite.
  static func count(_ word: String, in s: String, stem: Bool) -> Int {
    var w = word
    if stem, w.count > 4, w.hasSuffix("o") || w.hasSuffix("a") { w.removeLast() }
    let tail = stem ? "\\p{L}*" : "(?!\\p{L})"
    guard let r = try? NSRegularExpression(pattern: "(?<!\\p{L})" + NSRegularExpression.escapedPattern(for: w) + tail, options: .caseInsensitive)
    else { return 0 }
    return r.numberOfMatches(in: s, range: NSRange(location: 0, length: (s as NSString).length))
  }

  /// At most n sentences a call: 6 for a cloud call, 1 for a device call (16.A6).
  public static func fold(_ s: [String], _ n: Int) -> [[String]] {
    stride(from: 0, to: s.count, by: n).map { Array(s[$0..<min($0 + n, s.count)]) }
  }
}
