import Foundation

// Port of shared/logic/mask.ts (spec 6h). Masking before any model call and before any save.

public enum Mask {
  static let email = try! NSRegularExpression(pattern: "[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
  static let phone = try! NSRegularExpression(pattern: "[+(]?\\d[\\d ().-]*\\d")
  static let threeDigits = try! NSRegularExpression(pattern: "\\d{3}")

  public static func mask(_ text: String, customerName: String? = nil) -> String {
    var out = replace(email, in: text) { _ in "[email]" }
    out = replace(phone, in: out) { m in
      let digits = m.filter(\.isASCII).filter(\.isNumber)
      let has3 = threeDigits.firstMatch(in: m, range: NSRange(m.startIndex..., in: m)) != nil
      return digits.count >= 7 && has3 ? "[phone]" : m
    }
    if let customerName {
      for word in customerName.split(whereSeparator: \.isWhitespace).map(String.init) {
        if word.unicodeScalars.filter({ CharacterSet.letters.contains($0) }).count < 2 { continue }
        let esc = NSRegularExpression.escapedPattern(for: word)
        let re = try! NSRegularExpression(pattern: "(?<![\\p{L}\\d])\(esc)(?![\\p{L}\\d])", options: [.caseInsensitive])
        out = replace(re, in: out) { _ in "[customer]" }
      }
    }
    return out
  }

  static func replace(_ re: NSRegularExpression, in text: String, with make: (String) -> String) -> String {
    var out = ""
    var last = text.startIndex
    for m in re.matches(in: text, range: NSRange(text.startIndex..., in: text)) {
      guard let r = Range(m.range, in: text) else { continue }
      out += text[last..<r.lowerBound]
      out += make(String(text[r]))
      last = r.upperBound
    }
    return out + text[last...]
  }
}
