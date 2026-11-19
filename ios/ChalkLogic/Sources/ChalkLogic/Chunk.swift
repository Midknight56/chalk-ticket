import Foundation

// Port of shared/logic/chunk.ts. Offsets are UTF-16 code units, end excluded, in the
// normalized masked note, so the work is done on NSString.

public struct TextSpan: Equatable, Sendable {
  public var text: String
  public var start: Int
  public var end: Int
  /// Cut at the 280 character limit with no comma or space to cut at: the reader shows it for manual review (R-40).
  public var manualReview: Bool? = nil

  public init(text: String, start: Int, end: Int) {
    self.text = text
    self.start = start
    self.end = end
  }
}

/// The whitespace of JavaScript's `\s`, for one UTF-16 unit.
func isJSSpace(_ c: unichar) -> Bool {
  switch c {
  case 0x09...0x0D, 0x20, 0xA0, 0x1680, 0x2000...0x200A, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000, 0xFEFF: true
  default: false
  }
}

func unit(_ s: NSString, _ i: Int) -> unichar? { i >= 0 && i < s.length ? s.character(at: i) : nil }

func jsTrim(_ s: String) -> String {
  let n = s as NSString
  var a = 0
  var b = n.length
  while a < b, isJSSpace(n.character(at: a)) { a += 1 }
  while b > a, isJSSpace(n.character(at: b - 1)) { b -= 1 }
  return n.substring(with: NSRange(location: a, length: b - a))
}

public struct Chunker: Sendable {
  let rules: Rules
  let units: Units

  public init(_ rules: Rules) {
    self.rules = rules
    units = Units(rules)
  }

  /// CRLF to LF, NFC, trimmed. The result is stored as `noteText`.
  public static func normalizeNote(_ raw: String) -> String {
    let lf = raw.replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n")
    return jsTrim(lf.precomposedStringWithCanonicalMapping)
  }

  static func isDigit(_ c: unichar?) -> Bool { c.map { $0 >= 48 && $0 <= 57 } ?? false }

  static func isUpper(_ c: unichar?) -> Bool {
    guard let c else { return false }
    let s = String(utf16CodeUnits: [c], count: 1)
    return s != s.lowercased() && s == s.uppercased()
  }

  static func trimSpan(_ note: NSString, _ start: Int, _ end: Int) -> TextSpan? {
    var a = start
    var b = end
    while a < b, isJSSpace(note.character(at: a)) { a += 1 }
    while b > a, isJSSpace(note.character(at: b - 1)) { b -= 1 }
    return b > a ? TextSpan(text: note.substring(with: NSRange(location: a, length: b - a)), start: a, end: b) : nil
  }

  /// A sentence over the clause limit is cut at the last comma or space before it, again and again.
  func cutLong(_ note: NSString, _ s: TextSpan) -> [TextSpan] {
    let max = rules.limits.clauseMaxChars
    var out: [TextSpan] = []
    var start = s.start
    var forced = false
    while s.end - start > max {
      var cut = -1
      var i = start + max - 1
      while i > start {
        let c = note.character(at: i)
        if c == 44 || c == 32 { cut = i; break }
        i -= 1
      }
      var at = cut > start ? cut + 1 : start + max
      // Never between the two UTF-16 units of one character (an emoji): step back one unit (R-40).
      if cut <= start, UTF16.isLeadSurrogate(note.character(at: at - 1)), at < note.length, UTF16.isTrailSurrogate(note.character(at: at)) { at -= 1 }
      if var piece = Self.trimSpan(note, start, at) {
        if cut <= start { piece.manualReview = true }
        out.append(piece)
      }
      if cut <= start { forced = true }
      start = at
    }
    if var rest = Self.trimSpan(note, start, s.end) {
      if forced { rest.manualReview = true }
      out.append(rest)
    }
    return out
  }

  public func splitSentences(_ noteText: String) -> [TextSpan] {
    let note = noteText as NSString
    var out: [TextSpan] = []
    var start = 0
    func push(_ end: Int) {
      if let s = Self.trimSpan(note, start, end) { out.append(contentsOf: cutLong(note, s)) }
      start = end
    }
    var i = 0
    while i < note.length {
      defer { i += 1 }
      let c = note.character(at: i)
      if c == 10 { push(i); start = i + 1; continue }
      if c == 59 || c == 33 || c == 63 { push(i + 1); continue }
      if c == 46 {
        if Self.isDigit(unit(note, i - 1)) && Self.isDigit(unit(note, i + 1)) { continue }
        var j = i + 1
        while unit(note, j) == 32 || unit(note, j) == 9 { j += 1 }
        if j >= note.length || (j > i + 1 && Self.isUpper(unit(note, j))) { push(i + 1) }
      }
    }
    push(note.length)
    return out
  }

  var opWords: [String] { rules.enums.OPS.flatMap { rules.ops[$0]?.words ?? [] } }
  var sideWords: [String] { ["left", "right", "both"].flatMap { rules.words.sideWords[$0] ?? [] } }
  var partWords: [String] { rules.parts.values.flatMap(\.words) }

  func startsNewClause(_ segment: String) -> Bool {
    let lower = segment.lowercased()
    if opWords.contains(where: { Units.hasWord(lower, $0) }) { return true }
    if sideWords.contains(where: { Units.hasWord(lower, $0) }) { return true }
    return partWords.contains(where: { Units.hasWord(lower, $0) }) && !units.parseNumbers(segment).isEmpty
  }

  static let andWord = try! NSRegularExpression(pattern: "(?<![\\p{L}0-9])and(?![\\p{L}0-9])", options: [.caseInsensitive])
  static let spaces = try! NSRegularExpression(pattern: "\\s+")
  static let afterSplit = try! NSRegularExpression(pattern: "[\\s,.;]+")
  static let allDigits = try! NSRegularExpression(pattern: "^[0-9]+$")
  static let fraction = try! NSRegularExpression(pattern: "^[0-9]+/[0-9]+$")

  static func split(_ s: String, _ re: NSRegularExpression) -> [String] {
    let n = s as NSString
    var out: [String] = []
    var last = 0
    for m in re.matches(in: s, range: NSRange(location: 0, length: n.length)) {
      out.append(n.substring(with: NSRange(location: last, length: m.range.location - last)))
      last = m.range.location + m.range.length
    }
    out.append(n.substring(from: last))
    return out
  }

  static func matches(_ re: NSRegularExpression, _ s: String) -> Bool {
    re.firstMatch(in: s, range: NSRange(location: 0, length: (s as NSString).length)) != nil
  }

  /// Clauses of one sentence: split at a comma or "and" only before a new op, side, or part with an amount.
  func clausesOf(_ note: NSString, _ s: TextSpan) -> [TextSpan] {
    let text = s.text as NSString
    var cands: [Int] = []
    for i in 0..<text.length where text.character(at: i) == 44
      && !(Self.isDigit(unit(text, i - 1)) && Self.isDigit(unit(text, i + 1))) {
      cands.append(i + 1)
    }
    for m in Self.andWord.matches(in: s.text, range: NSRange(location: 0, length: text.length)) {
      let idx = m.range.location
      let head = Self.split(jsTrimEnd(text.substring(to: idx)), Self.spaces)
      let before = (head.last ?? "").lowercased()
      let tail = Self.split(jsTrimStart(text.substring(from: idx + 3)), Self.afterSplit)
      let after = (tail.first ?? "").lowercased()
      let sideL = ["left", "l", "lt"]
      let sideR = ["right", "r", "rt"]
      if (sideL.contains(before) && sideR.contains(after)) || (sideR.contains(before) && sideL.contains(after)) { continue }
      if Self.matches(Self.allDigits, before) && Self.matches(Self.fraction, after) { continue }
      cands.append(idx + 3)
    }
    cands.sort()
    var cuts: [Int] = []
    for (k, at) in cands.enumerated() {
      let next = k + 1 < cands.count ? cands[k + 1] : text.length
      let segment = text.substring(with: NSRange(location: at, length: next - at))
      if !jsTrim(segment).isEmpty && startsNewClause(segment) { cuts.append(at) }
    }
    var out: [TextSpan] = []
    var from = 0
    for cut in cuts + [text.length] {
      if let sp = Self.trimSpan(note, s.start + from, s.start + cut) { out.append(sp) }
      from = cut
    }
    return out
  }

  public func splitClauses(_ noteText: String) -> [TextSpan] {
    let note = noteText as NSString
    return splitSentences(noteText).flatMap { clausesOf(note, $0) }
  }

  /// Small shape: one sentence, or two in a row when their joined length is within the clause limit.
  public func smallChunks(_ noteText: String) -> [TextSpan] {
    let note = noteText as NSString
    let s = splitSentences(noteText)
    var out: [TextSpan] = []
    var i = 0
    while i < s.count {
      let a = s[i]
      if i + 1 < s.count, s[i + 1].end - a.start <= rules.limits.clauseMaxChars {
        let b = s[i + 1]
        out.append(TextSpan(text: note.substring(with: NSRange(location: a.start, length: b.end - a.start)), start: a.start, end: b.end))
        i += 2
      } else {
        out.append(a)
        i += 1
      }
    }
    return out
  }

  /// Whole shape: the whole note as one chunk.
  public static func wholeChunk(_ note: String) -> [TextSpan] {
    note.isEmpty ? [] : [TextSpan(text: note, start: 0, end: (note as NSString).length)]
  }
}

func jsTrimEnd(_ s: String) -> String {
  let n = s as NSString
  var b = n.length
  while b > 0, isJSSpace(n.character(at: b - 1)) { b -= 1 }
  return n.substring(to: b)
}

func jsTrimStart(_ s: String) -> String {
  let n = s as NSString
  var a = 0
  while a < n.length, isJSSpace(n.character(at: a)) { a += 1 }
  return n.substring(from: a)
}
