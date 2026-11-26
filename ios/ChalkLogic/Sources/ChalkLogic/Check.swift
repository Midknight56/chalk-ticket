import Foundation

// Port of shared/logic/check.ts. The model proposes; code grounds.

/// One line as a model sends it, before any check.
public struct WireLine: Codable, Equatable, Sendable {
  public var part: String
  public var op: String
  public var side: String
  public var amount: Double?
  public var unit: String
  public var basis: String
  public var quote: String

  public init(part: String, op: String, side: String, amount: Double? = nil, unit: String, basis: String, quote: String) {
    self.part = part
    self.op = op
    self.side = side
    self.amount = amount
    self.unit = unit
    self.basis = basis
    self.quote = quote
  }
}

public struct Dropped: Codable, Equatable, Sendable {
  /// quote_not_in_note, bad_shape, duplicate.
  public var reason: String
  public var quote: String

  public init(reason: String, quote: String) {
    self.reason = reason
    self.quote = quote
  }
}

public struct Clause: Equatable, Sendable {
  public var id: String
  public var start: Int
  public var end: Int

  public init(id: String, start: Int, end: Int) {
    self.id = id
    self.start = start
    self.end = end
  }
}

public struct CheckResult: Sendable {
  public var lines: [Line]
  public var dropped: [Dropped]
  /// How many places in the chunk each line's quote was found at.
  public var places: [String: Int]
}

public struct Checker: Sendable {
  let rules: Rules
  let units: Units

  public init(_ rules: Rules) {
    self.rules = rules
    units = Units(rules)
  }

  static let curly: [unichar: unichar] = [0x2018: 39, 0x2019: 39, 0x201C: 34, 0x201D: 34]

  /// norm(s) of 6d with a map from each normalized position back to the original position.
  public static func normWithMap(_ s: String) -> (text: String, map: [Int]) {
    let n = s as NSString
    var out: [unichar] = []
    var map: [Int] = []
    var inSpace = false
    for i in 0..<n.length {
      let c = n.character(at: i)
      if isJSSpace(c) {
        if !inSpace { out.append(32); map.append(i); inSpace = true }
        continue
      }
      inSpace = false
      let lower = String(utf16CodeUnits: [curly[c] ?? c], count: 1).lowercased()
      for u in lower.utf16 { out.append(u); map.append(i) }
    }
    return (String(utf16CodeUnits: out, count: out.count), map)
  }

  static let edges = try! NSRegularExpression(pattern: "^[\\s.,;:!?]+|[\\s.,;:!?]+$")

  public static func normQuote(_ q: String) -> String {
    // The note is NFC (normalizeNote); a model may answer with combining accents (NFD), so the quote is NFC too (R-26).
    let t = normWithMap(q.precomposedStringWithCanonicalMapping).text
    return edges.stringByReplacingMatches(in: t, range: NSRange(location: 0, length: (t as NSString).length), withTemplate: "")
  }

  static func allPlaces(_ hay: String, _ needle: String) -> [Int] {
    let h = hay as NSString
    var out: [Int] = []
    var from = 0
    while from <= h.length {
      let r = h.range(of: needle, options: .literal, range: NSRange(location: from, length: h.length - from))
      if r.location == NSNotFound { break }
      out.append(r.location)
      from = r.location + 1
    }
    return out
  }

  // Match the ASCII digit and word boundaries used by check.ts.
  private static let sideSeparators = try! NSRegularExpression(pattern: #"[,;]|\.(?![0-9])|(?<![a-zA-Z0-9_])and(?![a-zA-Z0-9_])"#)

  /// Use the words for one side when they contain a single unambiguous value that matches the model amount, if given.
  private func sidePart(_ quote: String, _ side: String, _ amount: Double?, inNote: Bool) -> String? {
    guard side == "left" || side == "right" else { return nil }

    func holds(_ part: String) -> Bool {
      let numbers = units.parseNumbers(part)
      guard units.sideIn(part).rawValue == side, let first = numbers.first,
            Set(numbers.map(\.value)).count == 1, !numbers.contains(where: \.ambiguous) else { return false }
      return amount.map { abs(first.value - $0) < 1e-9 } ?? true
    }

    if inNote {
      guard units.sideIn(quote) == .both else { return nil }
      let parts = Chunker.split(quote, Self.sideSeparators).map(Self.normQuote)
      func numbered(_ side: Side) -> [String] {
        parts.filter { units.sideIn($0) == side && !units.parseNumbers($0).isEmpty }
      }
      // A shared amount keeps the quote whole. Each side needs a numbered part of its own.
      let left = numbered(.left)
      let right = numbered(.right)
      guard left.count == 1, right.count == 1 else { return nil }
      let part = side == "left" ? left[0] : right[0]
      return holds(part) ? part : nil
    }

    // A leading action can be removed only when the remaining words start with the side.
    let sideWords = rules.words.sideWords[side] ?? []
    for verb in rules.ops.values.flatMap(\.words) where quote.hasPrefix("\(verb) ") {
      let rest = String(quote.dropFirst(verb.count + 1))
      if sideWords.contains(where: { rest.hasPrefix("\($0) ") }) && holds(rest) { return rest }
    }
    return nil
  }

  /// The basis written in the clause; several classes or none give `unstated`.
  public func basisIn(_ text: String) -> String {
    let lower = text.lowercased()
    let found = rules.words.basisWords.filter { _, ws in ws.contains { Units.hasWord(lower, $0) } }.map(\.key)
    return found.count == 1 ? found[0] : "unstated"
  }

  private func opNamed(_ lower: String, _ op: String) -> Bool {
    (rules.ops[op]?.words ?? []).contains { !rules.shorthandWords.contains($0) && Units.hasWord(lower, $0) }
  }

  /// Decision D9: the line's own quote settles the op when the model's op is not named there and exactly one op is.
  /// Never for cancel or other, and never when the quote has a negation word: "Do not shorten" must not become work.
  public func settleOp(_ op: String, _ quote: String) -> String {
    let lower = quote.lowercased()
    if (["cancel"] + rules.groundExempt).contains(op) || opNamed(lower, op) { return op }
    if rules.words.negationWords.contains(where: { Units.hasWord(lower, $0) }) { return op }
    let named = rules.ops.keys.filter { opNamed(lower, $0) }
    return named.count == 1 ? named[0] : op
  }

  /// Decision D9: when two parts share the quote's word (sleeve), the op's family picks between them, but only for an op
  /// the quote names: a part never follows a guessed op.
  public func settlePart(_ part: String, _ op: String, _ quote: String) -> String {
    guard let fam = rules.ops[op]?.family, ["LENGTH", "WIDTH", "TAPER"].contains(fam) else { return part }
    let lower = quote.lowercased()
    guard opNamed(lower, op) else { return part }
    let said = (rules.parts[part]?.words ?? []).filter { Units.hasWord(lower, $0) }
    if said.isEmpty { return part }
    let group = rules.parts.filter { k, row in k == part || row.words.contains { said.contains($0) } }.map(\.key)
    let want = group.filter { rules.lengthParts.contains($0) == (fam == "LENGTH") }
    return want.count == 1 ? want[0] : part
  }

  public func checkRead(answer: [WireLine], chunk: (text: String, start: Int), note: String, clauses: [Clause],
                        garment: String, origin: String, newId: () -> String) -> CheckResult {
    let noteNS = note as NSString
    let hay = Self.normWithMap(chunk.text)
    var taken: [String: Set<Int>] = [:]
    var lines: [Line] = []
    var dropped: [Dropped] = []
    var places: [String: Int] = [:]

    for w in answer {
      var nq = Self.normQuote(w.quote)
      if nq.isEmpty { dropped.append(Dropped(reason: "bad_shape", quote: w.quote)); continue }
      var found = Self.allPlaces(hay.text, nq)
      if let own = sidePart(nq, w.side, w.amount, inNote: !found.isEmpty) {
        let ownPlaces = Self.allPlaces(hay.text, own)
        if !ownPlaces.isEmpty {
          nq = own
          found = ownPlaces
        }
      }
      if found.isEmpty { dropped.append(Dropped(reason: "quote_not_in_note", quote: w.quote)); continue }
      var used = taken[nq] ?? []
      let at = found.first { !used.contains($0) } ?? found[0]
      used.insert(at)
      taken[nq] = used
      let nqLength = (nq as NSString).length
      let quoteStart = chunk.start + hay.map[at]
      let quoteEnd = chunk.start + hay.map[at + nqLength - 1] + 1
      let quote = noteNS.substring(with: NSRange(location: quoteStart, length: quoteEnd - quoteStart))
      let sourceClauseIds = found.count == 1
        ? clauses.filter { $0.start < quoteEnd && quoteStart < $0.end }.map(\.id)
        : []
      let clauseText = sourceClauseIds.isEmpty
        ? quote
        : clauses.filter { sourceClauseIds.contains($0.id) }
          .map { noteNS.substring(with: NSRange(location: $0.start, length: $0.end - $0.start)) }.joined(separator: " ")

      // The model proposes the op and part; the tailor's words settle them where they can (D9).
      let op = settleOp(w.op, quote)
      let part = settlePart(w.part, op, quote)
      let sided = rules.parts[part]?.sided ?? "may"
      var side = Side.none
      if sided != "never" {
        let e = units.sideIn(quote)
        if w.side != "none" && w.side == e.rawValue { side = e } else if e != .none { side = e }
      }

      let basis = basisIn(clauseText)
      var line = Line(id: newId(), part: part, op: op, side: side, unit: "none", basis: basis, status: "proposed",
                      origin: origin)
      line.quote = quote
      line.quoteStart = quoteStart
      line.quoteEnd = quoteEnd
      line.sourceClauseIds = sourceClauseIds
      if basis != "same_as_before" {
        let nums = units.parseNumbers(quote)
        let distinct = Set(nums.map(\.value))
        if let n = nums.first, distinct.count == 1, !nums.contains(where: \.ambiguous) {
          let unit = units.unitAfter(note, quoteStart + n.end)
          line.amount = n.value
          line.inputText = n.text
          line.unit = unit?.rawValue ?? "none"
          if let unit, case .ok(let value) = units.parseAmountField(n.text) {
            let conv = Units.nmOf(value, unit)
            line.nm = conv.nm
            if !conv.exact { line.valueConfirmed = false }
          }
        }
      }

      let dup = lines.contains { l in
        l.quoteStart == line.quoteStart && l.quoteEnd == line.quoteEnd && l.part == line.part && l.op == line.op
          && l.side == line.side && l.nm == line.nm && l.unit == line.unit && l.basis == line.basis
      }
      if dup { dropped.append(Dropped(reason: "duplicate", quote: quote)); continue }
      places[line.id] = found.count
      lines.append(line)
    }
    return CheckResult(lines: lines, dropped: dropped, places: places)
  }
}
