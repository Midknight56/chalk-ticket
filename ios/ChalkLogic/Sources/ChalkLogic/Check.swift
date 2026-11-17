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
    let t = normWithMap(q).text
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

  /// The basis written in the clause; several classes or none give `unstated`.
  public func basisIn(_ text: String) -> String {
    let lower = text.lowercased()
    let found = rules.words.basisWords.filter { _, ws in ws.contains { Units.hasWord(lower, $0) } }.map(\.key)
    return found.count == 1 ? found[0] : "unstated"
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
      let nq = Self.normQuote(w.quote)
      if nq.isEmpty { dropped.append(Dropped(reason: "bad_shape", quote: w.quote)); continue }
      let found = Self.allPlaces(hay.text, nq)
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

      let sided = rules.parts[w.part]?.sided ?? "may"
      var side = Side.none
      if sided != "never" {
        let e = units.sideIn(quote)
        if w.side != "none" && w.side == e.rawValue { side = e } else if e != .none { side = e }
      }

      let basis = basisIn(clauseText)
      var line = Line(id: newId(), part: w.part, op: w.op, side: side, unit: "none", basis: basis, status: "proposed",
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
