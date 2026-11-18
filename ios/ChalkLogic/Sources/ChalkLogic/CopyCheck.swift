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
  public static func check(_ sent: [String], _ got: [String]) -> String? {
    if got.count != sent.count { return "count" }
    for i in sent.indices {
      if got[i].trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return "empty" }
      if numbers(sent[i]) != numbers(got[i]) { return "numbers" }
      var have = units(got[i])
      for u in units(sent[i]) {
        guard let at = have.firstIndex(of: u) else { return "unit" }
        have.remove(at: at)
      }
    }
    return nil
  }

  /// At most n sentences a call: 6 for a cloud call, 1 for a device call (16.A6).
  public static func fold(_ s: [String], _ n: Int) -> [[String]] {
    stride(from: 0, to: s.count, by: n).map { Array(s[$0..<min($0 + n, s.count)]) }
  }
}
