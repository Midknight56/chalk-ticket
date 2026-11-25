import Foundation

// Numbers and units, a port of shared/logic/units.ts. Exact integer arithmetic only: amounts are
// rationals, lengths are whole nm. Positions are UTF-16 offsets, the same as the web, so quotes line up.

public enum Unit: String, Codable, Sendable, CaseIterable { case cm, `in` }
public enum Side: String, Codable, Sendable, CaseIterable { case left, right, both, none }

public struct Rational: Equatable, Sendable {
  public var num: Int
  public var den: Int
  public init(num: Int, den: Int) { self.num = num; self.den = den }
  public var value: Double { Double(num) / Double(den) }
}

public struct FoundNumber: Equatable, Sendable {
  public var value: Double
  public var num: Int
  public var den: Int
  public var start: Int
  public var end: Int
  public var text: String
  public var ambiguous: Bool
}

public enum FieldResult: Equatable, Sendable { case ok(Rational), failed(String) }
public enum PriceResult: Equatable, Sendable { case ok(Int), failed(String) }

public struct Units: Sendable {
  public static let nmPer: [Unit: Int] = [.cm: 10_000_000, .in: 25_400_000]
  static let nmPerSixteenth = 1_587_500
  static let nmPerHundredthCm = 100_000

  let signs: [Character: Rational]
  let signChars: String
  let unitWordsByLength: [String]
  let cmWords: Set<String>
  let words: Rules.Words
  let maxInputAmount: Int
  let rx: (mixed: NSRegularExpression, wholeSign: NSRegularExpression, sign: NSRegularExpression,
           fraction: NSRegularExpression, decimal: NSRegularExpression)

  public init(_ rules: Rules) {
    words = rules.words
    maxInputAmount = rules.limits.maxInputAmount
    var s: [Character: Rational] = [:]
    for (key, value) in rules.words.fractionSigns {
      s[Character(key)] = Self.reduce(Int((value * 1000).rounded()), 1000)
    }
    signs = s
    signChars = NSRegularExpression.escapedPattern(for: String(rules.words.fractionSigns.keys.sorted().joined()))
    let cm = rules.words.unitWords["cm"] ?? []
    let inch = rules.words.unitWords["in"] ?? []
    // A stable sort, longest first, cm words before inch words at the same length (as Array.sort in the web).
    unitWordsByLength = (cm + inch).enumerated().sorted { a, b in
      a.element.utf16.count != b.element.utf16.count ? a.element.utf16.count > b.element.utf16.count : a.offset < b.offset
    }.map(\.element)
    cmWords = Set(cm)
    let sc = signChars
    rx = (
      try! NSRegularExpression(pattern: "([0-9]+)[ -]([0-9]+)/([0-9]+)"),
      try! NSRegularExpression(pattern: "([0-9]+)([\(sc)])"),
      try! NSRegularExpression(pattern: "([\(sc)])"),
      try! NSRegularExpression(pattern: "([0-9]+)/([0-9]+)"),
      try! NSRegularExpression(pattern: "([0-9]+)(?:[.,]([0-9]+))?")
    )
  }

  // MARK: Small helpers

  static func gcd(_ a: Int, _ b: Int) -> Int {
    var (a, b) = (abs(a), abs(b))
    while b != 0 { (a, b) = (b, a % b) }
    return a
  }

  static func reduce(_ num: Int, _ den: Int) -> Rational {
    let g = gcd(num, den)
    let d = g == 0 ? 1 : g
    return Rational(num: num / d, den: den / d)
  }

  static func isLetter(_ c: unichar?) -> Bool {
    guard let c, let scalar = Unicode.Scalar(c) else { return false }
    return scalar.properties.isAlphabetic && CharacterSet.letters.contains(scalar)
  }

  static func isDigit(_ c: unichar?) -> Bool {
    guard let c else { return false }
    return c >= 48 && c <= 57
  }

  static func char(_ s: NSString, _ i: Int) -> unichar? { i >= 0 && i < s.length ? s.character(at: i) : nil }

  /// `[\p{L}\d.,/]` of the web's skip loops.
  static func isWordish(_ c: unichar?) -> Bool {
    guard let c else { return false }
    return isLetter(c) || isDigit(c) || c == 46 || c == 44 || c == 47
  }

  func isSign(_ c: unichar?) -> Bool {
    guard let c, let scalar = Unicode.Scalar(c) else { return false }
    return signs[Character(scalar)] != nil
  }

  func signRational(_ text: String) -> Rational { signs[Character(text)] ?? Rational(num: 0, den: 1) }

  static func int(_ text: String) -> Int? { Int(text) }

  static func decimalRational(_ intPart: String, _ frac: String?) -> Rational? {
    guard let whole = int(intPart) else { return nil }
    guard let frac, !frac.isEmpty else { return Rational(num: whole, den: 1) }
    guard frac.count <= 15, let f = int(frac) else { return nil }
    var den = 1
    for _ in 0..<frac.count { den *= 10 }
    let (scaled, o1) = whole.multipliedReportingOverflow(by: den)
    let (num, o2) = scaled.addingReportingOverflow(f)
    if o1 || o2 { return nil }
    return reduce(num, den)
  }

  func unitWordAt(_ text: NSString, _ i: Int) -> String? {
    let lower = text.lowercased as NSString
    for w in unitWordsByLength {
      let wl = (w as NSString).length
      guard i + wl <= lower.length, lower.substring(with: NSRange(location: i, length: wl)) == w else { continue }
      if let first = w.unicodeScalars.first, first.isASCII, CharacterSet.letters.contains(first),
         Self.isLetter(Self.char(text, i + wl)) {
        continue
      }
      return w
    }
    return nil
  }

  static func groups(_ m: NSTextCheckingResult, _ s: NSString) -> [String?] {
    (0..<m.numberOfRanges).map { k in
      let r = m.range(at: k)
      return r.location == NSNotFound ? nil : s.substring(with: r)
    }
  }

  // MARK: Lengths

  /// Whole nm for an exact amount. `exact` is false when the fraction is not a whole number of nm (it is rounded).
  public static func nmOf(_ value: Rational, _ unit: Unit) -> (nm: Int, exact: Bool) {
    let per = nmPer[unit]!
    let (total, overflow) = per.multipliedReportingOverflow(by: value.num)
    if overflow { return (Int((Double(per) * Double(value.num) / Double(value.den)).rounded()), false) }
    if total % value.den == 0 { return (total / value.den, true) }
    return ((total * 2 + value.den) / (2 * value.den), false)
  }

  /// Shows a length. Never shows a positive value as zero.
  public static func showNm(_ nm: Int, _ unit: Unit) -> (text: String, approx: Bool) {
    if nm <= 0 { return ("0", false) }
    if unit == .cm {
      let h = (nm + nmPerHundredthCm / 2) / nmPerHundredthCm
      if h == 0 { return ("less than 0.01", true) }
      let whole = h / 100
      let frac = h % 100
      var text = String(whole)
      if frac != 0 {
        var digits = frac < 10 ? "0\(frac)" : String(frac)
        if digits.hasSuffix("0") { digits.removeLast() }
        text = "\(whole).\(digits)"
      }
      return (text, h * nmPerHundredthCm != nm)
    }
    let s = (nm + nmPerSixteenth / 2) / nmPerSixteenth
    if s == 0 { return ("less than 1/16", true) }
    let whole = s / 16
    let rem = s % 16
    var text = String(whole)
    if rem != 0 {
      let r = reduce(rem, 16)
      text = whole != 0 ? "\(whole) \(r.num)/\(r.den)" : "\(r.num)/\(r.den)"
    }
    return (text, s * nmPerSixteenth != nm)
  }

  /// "2 cm", "1 1/2 in", "about 1/8 in".
  public static func amountText(_ nm: Int, _ unit: Unit) -> String {
    let s = showNm(nm, unit)
    return "\(s.approx && !s.text.hasPrefix("less") ? "about " : "")\(s.text) \(unit.rawValue)"
  }

  // MARK: Finding numbers

  /// Every number in a text, left to right, no overlaps, with ranges and minus signs marked ambiguous.
  public func parseNumbers(_ string: String) -> [FoundNumber] {
    let text = string as NSString
    var out: [FoundNumber] = []
    var i = 0
    while i < text.length {
      let c = Self.char(text, i)
      guard Self.isDigit(c) || isSign(c) else { i += 1; continue }
      let prev = Self.char(text, i - 1)
      if Self.isLetter(prev) || Self.isDigit(prev) || prev == 46 || prev == 44 || prev == 47 {
        while i < text.length && Self.isWordish(Self.char(text, i)) { i += 1 }
        continue
      }
      var match: NSTextCheckingResult?
      var value: Rational?
      var bad = false
      let range = NSRange(location: i, length: text.length - i)
      for (kind, regex) in [("mixed", rx.mixed), ("wholeSign", rx.wholeSign), ("sign", rx.sign), ("fraction", rx.fraction), ("decimal", rx.decimal)] {
        guard let m = regex.firstMatch(in: string, options: .anchored, range: range) else { continue }
        match = m
        let g = Self.groups(m, text)
        switch kind {
        case "mixed":
          guard let w = Self.int(g[1]!), let n = Self.int(g[2]!), let d = Self.int(g[3]!), d != 0 else { bad = true; break }
          value = Self.reduce(w * d + n, d)
        case "wholeSign":
          let s = signRational(g[2]!)
          guard let w = Self.int(g[1]!) else { bad = true; break }
          value = Self.reduce(w * s.den + s.num, s.den)
        case "sign":
          value = signRational(g[1]!)
        case "fraction":
          guard let n = Self.int(g[1]!), let d = Self.int(g[2]!), d != 0 else { bad = true; break }
          value = Self.reduce(n, d)
        default:
          guard let v = Self.decimalRational(g[1]!, g[2]) else { bad = true; break }
          value = v
        }
        break
      }
      guard let m = match else { i += 1; continue }
      let end = i + m.range.length
      let next = Self.char(text, end)
      let after = Self.char(text, end + 1)
      if bad || (Self.isLetter(next) && unitWordAt(text, end) == nil) || Self.isDigit(next)
        || ((next == 46 || next == 44 || next == 47) && Self.isDigit(after)) {
        var j = end
        while j < text.length && Self.isWordish(Self.char(text, j)) { j += 1 }
        i = j
        continue
      }
      let v = value!
      out.append(FoundNumber(value: v.value, num: v.num, den: v.den, start: i, end: end,
                             text: text.substring(with: m.range), ambiguous: false))
      i = end
    }
    let minus1 = try! NSRegularExpression(pattern: "(^|[^0-9\\s])\\s*[-\u{2212}]$")
    let minus2 = try! NSRegularExpression(pattern: "^[-\u{2212}]$")
    let between = try! NSRegularExpression(pattern: "^\\s*(cm|in)?\\s*([-\u{2013}\u{2014}]|to|or)\\s*$", options: .caseInsensitive)
    for k in out.indices {
      let before = text.substring(to: out[k].start)
      let r = NSRange(location: 0, length: (before as NSString).length)
      if minus1.firstMatch(in: before, range: r) != nil || minus2.firstMatch(in: before, range: r) != nil {
        out[k].ambiguous = true
      }
      if k > 0 {
        let gap = text.substring(with: NSRange(location: out[k - 1].end, length: out[k].start - out[k - 1].end))
        if between.firstMatch(in: gap, range: NSRange(location: 0, length: (gap as NSString).length)) != nil {
          out[k].ambiguous = true
          out[k - 1].ambiguous = true
        }
      }
    }
    return out
  }

  /// The unit written right after a number: skip up to 2 spaces, then a unit word. Nil means none.
  public func unitAfter(_ string: String, _ numberEnd: Int) -> Unit? {
    let text = string as NSString
    var i = numberEnd
    for _ in 0..<2 where Self.char(text, i) == 32 { i += 1 }
    guard let w = unitWordAt(text, i) else { return nil }
    return cmWords.contains(w) ? .cm : .in
  }

  /// True when `word` stands alone in `lower` (no letter or digit on either side).
  public static func hasWord(_ lower: String, _ word: String) -> Bool {
    let pattern = "(?<![\\p{L}0-9])\(NSRegularExpression.escapedPattern(for: word))(?![\\p{L}0-9])"
    guard let regex = try? NSRegularExpression(pattern: pattern) else { return false }
    return regex.firstMatch(in: lower, range: NSRange(location: 0, length: (lower as NSString).length)) != nil
  }

  /// The tailor's side words as written: from the first side word to the last one ("both sides", "Left and Right"), with
  /// a following "side" or "sides"; nil when the text names none. At most 120 characters, the length of a remark.
  public func sideWordsAsWritten(_ text: String) -> String? {
    let lower = text.lowercased() as NSString
    let all = ["both", "bothPlurals", "left", "right"].flatMap { words.sideWords[$0] ?? [] }
    var from = -1
    var to = -1
    for w in all {
      let pattern = "(?<![\\p{L}0-9])\(NSRegularExpression.escapedPattern(for: w))(?![\\p{L}0-9])"
      guard let regex = try? NSRegularExpression(pattern: pattern) else { continue }
      for m in regex.matches(in: lower as String, range: NSRange(location: 0, length: lower.length)) {
        if from < 0 || m.range.location < from { from = m.range.location }
        to = max(to, m.range.location + m.range.length)
      }
    }
    if from < 0 { return nil }
    if let tail = try? NSRegularExpression(pattern: "^\\s+sides?(?![\\p{L}0-9])"),
       let m = tail.firstMatch(in: lower as String, range: NSRange(location: to, length: lower.length - to)),
       m.range.location == to {
      to += m.range.length
    }
    let said = (text as NSString).substring(with: NSRange(location: from, length: min(to, (text as NSString).length) - from))
    return String(said.prefix(120))
  }

  /// Side words in a text.
  public func sideIn(_ text: String) -> Side {
    let lower = text.lowercased()
    let has: (String) -> Bool = { key in (words.sideWords[key] ?? []).contains { Self.hasWord(lower, $0) } }
    let both = has("both") || has("bothPlurals")
    let left = has("left")
    let right = has("right")
    if both || (left && right) { return .both }
    if left { return .left }
    if right { return .right }
    return .none
  }

  // MARK: Fields

  static func whole(_ regex: String, _ text: String) -> [String?]? {
    guard let r = try? NSRegularExpression(pattern: regex),
          let m = r.firstMatch(in: text, range: NSRange(location: 0, length: (text as NSString).length)) else { return nil }
    return groups(m, text as NSString)
  }

  /// A full amount field: exactly one positive token, at most 4 decimals, at most 500.
  public func parseAmountField(_ raw: String) -> FieldResult {
    let t = raw.trimmingCharacters(in: .whitespacesAndNewlines)
    if t.isEmpty { return .failed("empty") }
    var v: Rational?
    if let g = Self.whole("^([0-9]+)[ -]([0-9]+)/([0-9]+)$", t) {
      guard let w = Self.int(g[1]!), let n = Self.int(g[2]!), let d = Self.int(g[3]!) else { return .failed("too_big") }
      if d == 0 { return .failed("zero_den") }
      v = Self.reduce(w * d + n, d)
    } else if let g = Self.whole("^([0-9]+)?([\(signChars)])$", t) {
      let s = signRational(g[2]!)
      v = Self.reduce((g[1].flatMap { Self.int($0) } ?? 0) * s.den + s.num, s.den)
    } else if let g = Self.whole("^([0-9]+)/([0-9]+)$", t) {
      guard let n = Self.int(g[1]!), let d = Self.int(g[2]!) else { return .failed("too_big") }
      if d == 0 { return .failed("zero_den") }
      v = Self.reduce(n, d)
    } else if let g = Self.whole("^([0-9]+)(?:[.,]([0-9]{1,4}))?$", t) {
      v = Self.decimalRational(g[1]!, g[2])
      if v == nil { return .failed("too_big") }
    } else {
      return .failed("not_one_number")
    }
    let value = v!
    if value.num <= 0 { return .failed("not_positive") }
    if value.num > maxInputAmount * value.den { return .failed("too_big") }
    return .ok(value)
  }

  /// A price typed by the tailor, to whole minor units with decimal digits, never binary floats.
  public static func parsePriceField(_ raw: String, digits: Int) -> PriceResult {
    let t = raw.trimmingCharacters(in: .whitespacesAndNewlines)
    var intPart: String
    var frac = ""
    if let g = whole("^([0-9]+)$", t) {
      intPart = g[1]!
    } else if let g = whole("^([0-9]+)[.,]([0-9]+)$", t) {
      intPart = g[1]!
      frac = g[2]!
    } else if let g = whole("^([0-9]{1,3}(?:,[0-9]{3})+)(?:\\.([0-9]+))?$", t) {
      intPart = g[1]!.replacingOccurrences(of: ",", with: "")
      frac = g[2] ?? ""
    } else {
      return .failed("format")
    }
    if frac.count > digits { return .failed("too_many_decimals") }
    var scale = 1
    for _ in 0..<digits { scale *= 10 }
    let padded = String((frac + String(repeating: "0", count: digits)).prefix(digits))
    guard let whole = int(intPart), let part = Int(padded.isEmpty ? "0" : padded) else { return .failed("too_big") }
    let (scaled, o1) = whole.multipliedReportingOverflow(by: scale)
    let (minor, o2) = scaled.addingReportingOverflow(part)
    if o1 || o2 || minor > 9_007_199_254_740_991 { return .failed("too_big") }
    return .ok(minor)
  }
}
