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
  private let partWords: Set<String>
  private let requestWorkWords: Set<String>

  public init(_ rules: Rules) {
    self.rules = rules
    units = Units(rules)
    partWords = Set(rules.parts.values.flatMap(\.words))
    // These common words alone do not show work beside a contact request.
    let weakWorkWords: Set<String> = ["up", "new", "drop"]
    let workWords = rules.ops.values.flatMap(\.words).filter {
      !rules.shorthandWords.contains($0) && !weakWorkWords.contains($0)
    }
    requestWorkWords = partWords.union(workWords)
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
      // Keep surrogate pairs intact and map each UTF-16 unit to its original offset.
      if (0xD800...0xDFFF).contains(c) { out.append(c); map.append(i); continue }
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

  private static let symbolSpaces = try! NSRegularExpression(pattern: #" (?=[^ \p{L}\p{N}])|(?<=[^ \p{L}\p{N}]) "#)

  /// Ignore spaces beside symbols and preserve the original offsets of the remaining text.
  private static func foldSymbolSpaces(_ text: String, positions: [Int]? = nil) -> (text: String, map: [Int]) {
    let range = NSRange(location: 0, length: text.utf16.count)
    let spaces = Set(symbolSpaces.matches(in: text, range: range).map(\.range.location))
    guard !spaces.isEmpty else { return (text, positions ?? []) }
    var folded: [UInt16] = []
    var map: [Int] = []
    for (offset, unit) in text.utf16.enumerated() where !spaces.contains(offset) {
      folded.append(unit)
      if let positions { map.append(positions[offset]) }
    }
    return (String(decoding: folded, as: UTF16.self), map)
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

  /// Match a saved quote using the same normalization as a model answer.
  static func quotePlaces(in note: String, quote: String) -> [TextSpan] {
    let needle = foldSymbolSpaces(normQuote(quote)).text
    guard !needle.isEmpty else { return [] }
    let normalized = normWithMap(note)
    let hay = foldSymbolSpaces(normalized.text, positions: normalized.map)
    let noteNS = note as NSString
    let length = needle.utf16.count
    return allPlaces(hay.text, needle).map { at in
      let start = hay.map[at]
      let end = hay.map[at + length - 1] + 1
      return TextSpan(text: noteNS.substring(with: NSRange(location: start, length: end - start)), start: start, end: end)
    }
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

  // Keep the word boundaries and whitespace of the JavaScript checks.
  private static func checkPattern(_ pattern: String, options: NSRegularExpression.Options = []) -> NSRegularExpression {
    let boundary = #"(?:(?<![a-zA-Z0-9_])(?=[a-zA-Z0-9_])|(?<=[a-zA-Z0-9_])(?![a-zA-Z0-9_]))"#
    let space = #"[\u0009-\u000D\u0020\u00A0\u1680\u2000-\u200A\u2028\u2029\u202F\u205F\u3000\uFEFF]"#
    return try! NSRegularExpression(pattern: pattern
      .replacingOccurrences(of: #"\b"#, with: boundary)
      .replacingOccurrences(of: #"\s"#, with: space), options: options)
  }

  private static let damageReport = checkPattern(#"\b(?:jammed|stuck|broken|torn|ripped|cracked|frayed)\b"#, options: .caseInsensitive)
  private static let repairAction = checkPattern(#"\b(?:repair|fix|mend|patch|stitch|sew|darn|reattach)\b"#, options: .caseInsensitive)
  private static let contactRequest = checkPattern(
    #"\b(?:text|call|email|phone|collect|pick(?:\s|-)*up)\b"#,
    options: .caseInsensitive
  )
  private static let partPrefix = checkPattern(#"^(?:(?:the|left|right|both)\s+)+"#)
  private static let countBreak = checkPattern(#"[,;]\s*\z"#)
  private static let betweenAmounts = checkPattern(
    #"^\s*(?:cms?|centimet(?:er|re)s?|in(?:s|ch(?:es)?)?|["″]|'')?\s*(?:total|in all)?\s*(?:[/,;]|or|vs\.?|instead of|to|[-–—])\s*\z"#,
    options: .caseInsensitive
  )
  private static let negatedWork = checkPattern(
    #"^(?:please\s+)?(?:do\s+not|don['’]?t|never|no\s+longer|skip|cancel|hold\s+off)\b(?!\s+(?:only|just)\b)"#,
    options: .caseInsensitive
  )
  private static let cancelledWork = checkPattern(#"\b(?:is|was)\s+cancell?ed\b"#, options: .caseInsensitive)
  private static let workPieces = checkPattern(#"[,;!?]|\.(?=\s|\z)|\bbut\b"#)
  private static let keptSide = checkPattern(#"\b(?:keep|leave)\s+(?:the\s+)?(left|right)\b"#, options: .caseInsensitive)
  private static let sideSuffix = checkPattern(#"^\s+sides?(?![\p{L}0-9])"#)
  private static let amountDoubtWords = #"\b(?:smudged|illegible|unreadable|unclear|unsure|uncertain|not\s+sure|hard\s+to\s+read)\b"#
  private static let amountDoubt = checkPattern(amountDoubtWords, options: .caseInsensitive)
  private static let amountDoubtNext = checkPattern(
    #"^\s*[?!.;,]\s*(?:(?:the\s+)?(?:digits?|number|amount|measurement)\s+(?:(?:is|are|was|were)\s+)?)?"# + amountDoubtWords,
    options: .caseInsensitive
  )
  private static let damagedNumberTail = try! NSRegularExpression(pattern: #"^[.,/][\p{L}0-9?]"#)

  private func namesNoWork(_ quote: String, _ op: String) -> Bool {
    let lower = Self.normQuote(quote)
    let range = NSRange(location: 0, length: lower.utf16.count)
    let partName = Self.partPrefix.stringByReplacingMatches(in: lower, range: range, withTemplate: "")
    if partWords.contains(partName) && !opNamed(lower, op) { return true }
    let request = Self.contactRequest.stringByReplacingMatches(in: lower, range: range, withTemplate: " ")
    guard request != lower else { return false }
    return !Chunker.matches(Self.repairAction, request)
      && !requestWorkWords.contains { Units.hasWord(request, $0) }
  }

  private func differentAmount(_ amount: FoundNumber, _ unit: Unit?, _ other: FoundNumber, _ otherUnit: Unit?) -> Bool {
    guard let unit, let otherUnit, unit != otherUnit else { return amount.value != other.value }
    return Units.nmOf(Rational(num: amount.num, den: amount.den), unit).nm
      != Units.nmOf(Rational(num: other.num, den: other.den), otherUnit).nm
  }

  private func conflictingAmount(_ note: String, _ amounts: [FoundNumber], _ start: Int, _ end: Int) -> Bool {
    guard let here = amounts.firstIndex(where: { $0.start == start && $0.end == end }) else { return false }
    let noteNS = note as NSString
    let unit = units.unitAfter(note, end)
    // The separator can carry units and "total", but no new work or side.
    return [here - 1, here + 1].filter { amounts.indices.contains($0) }.contains { index in
      let other = amounts[index]
      let gapStart = min(end, other.end)
      let gap = noteNS.substring(with: NSRange(location: gapStart, length: max(start, other.start) - gapStart))
      let otherUnit = units.unitAfter(note, other.end)
      // A bare number after a comma or semicolon can count something else.
      if Chunker.matches(Self.countBreak, gap) && (unit == nil || otherUnit == nil) { return false }
      return Chunker.matches(Self.betweenAmounts, gap)
        && !Chunker.matches(Self.damagedNumberTail, noteNS.substring(from: other.end))
        && differentAmount(amounts[here], unit, other, otherUnit)
    }
  }

  private func isNegatedWork(_ op: String, _ clause: String) -> Bool {
    let pieces = Chunker.split(clause.lowercased(), Self.workPieces).map(jsTrim).filter { !$0.isEmpty }
    let named = pieces.filter { opNamed($0, op) }
    let relevant = named.isEmpty ? pieces : named
    return !relevant.isEmpty && relevant.allSatisfy {
      Chunker.matches(Self.negatedWork, $0) || Chunker.matches(Self.cancelledWork, $0)
    }
  }

  private func checkedSide(_ quote: String, _ clause: String) -> Side {
    let side = units.sideIn(quote)
    guard side == .both else { return side }
    let text = clause as NSString
    let kept = Set(Self.keptSide.matches(in: clause, range: NSRange(location: 0, length: text.length))
      .map { text.substring(with: $0.range(at: 1)).lowercased() })
    guard !kept.isEmpty else { return side }
    let other: Side = kept.contains("left") ? .right : .left
    let lower = quote.lowercased()
    guard !kept.contains(other.rawValue),
          (rules.words.sideWords[other.rawValue] ?? []).contains(where: { Units.hasWord(lower, $0) }) else { return .none }
    return other
  }

  /// Preserve the tailor's wording from the first side word to the last, including a following "side" or "sides".
  private func sideWordsAsWritten(_ quote: String) -> String? {
    let lower = quote.lowercased()
    let text = lower as NSString
    let range = NSRange(location: 0, length: text.length)
    let sideWords = ["both", "bothPlurals", "left", "right"].flatMap { rules.words.sideWords[$0] ?? [] }
    let matches = sideWords.compactMap(Units.wordPattern).flatMap { $0.matches(in: lower, range: range) }
    guard let start = matches.map({ $0.range.location }).min(),
          let end = matches.map({ NSMaxRange($0.range) }).max() else { return nil }
    let rest = text.substring(from: end)
    let suffixLength = Self.sideSuffix.firstMatch(in: rest, range: NSRange(location: 0, length: (rest as NSString).length))?
      .range.length ?? 0
    let written = quote.utf16.dropFirst(start).prefix(min(end + suffixLength - start, 120))
    return String(decoding: written, as: UTF16.self)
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
    let normalized = Self.normWithMap(chunk.text)
    let hay = Self.foldSymbolSpaces(normalized.text, positions: normalized.map)
    var taken: [String: Set<Int>] = [:]
    var lines: [Line] = []
    var dropped: [Dropped] = []
    var places: [String: Int] = [:]
    let amounts = units.parseNumbers(note)

    for w in answer {
      let nq = Self.normQuote(w.quote)
      if nq.isEmpty { dropped.append(Dropped(reason: "bad_shape", quote: w.quote)); continue }
      var needle = Self.foldSymbolSpaces(nq).text
      var found = Self.allPlaces(hay.text, needle)
      if let own = sidePart(nq, w.side, w.amount, inNote: !found.isEmpty) {
        let ownNeedle = Self.foldSymbolSpaces(own).text
        let ownPlaces = Self.allPlaces(hay.text, ownNeedle)
        if !ownPlaces.isEmpty {
          needle = ownNeedle
          found = ownPlaces
        }
      }
      if found.isEmpty { dropped.append(Dropped(reason: "quote_not_in_note", quote: w.quote)); continue }
      var used = taken[needle] ?? []
      let at = found.first { !used.contains($0) } ?? found[0]
      used.insert(at)
      taken[needle] = used
      let quoteStart = chunk.start + hay.map[at]
      let quoteEnd = chunk.start + hay.map[at + needle.utf16.count - 1] + 1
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
      if namesNoWork(quote, op) { continue }
      // The editor's explicit cancel operation can drop an earlier plan.
      if w.op != "cancel" && isNegatedWork(op, clauseText) { continue }
      if op == "repair" && Chunker.matches(Self.damageReport, quote) && !Chunker.matches(Self.repairAction, clauseText) { continue }
      let part = settlePart(w.part, op, quote)
      let sided = rules.parts[part]?.sided ?? "may"
      let side = sided == "never" ? .none : checkedSide(quote, clauseText)

      let basis = basisIn(clauseText)
      var line = Line(id: newId(), part: part, op: op, side: side, unit: "none", basis: basis, status: "proposed",
                      origin: origin)
      line.quote = quote
      line.quoteStart = quoteStart
      line.quoteEnd = quoteEnd
      line.sourceClauseIds = sourceClauseIds
      if sided == "never" { line.remark = sideWordsAsWritten(quote) }
      if basis != "same_as_before", !Chunker.matches(Self.amountDoubt, clauseText),
         !Chunker.matches(Self.amountDoubtNext, noteNS.substring(from: quoteEnd)) {
        let nums = units.parseNumbers(quote)
        let distinct = Set(nums.map(\.value))
        // The number reader can find a valid prefix in a damaged token such as "2.O".
        if let n = nums.first, distinct.count == 1, !nums.contains(where: \.ambiguous),
           !Chunker.matches(Self.damagedNumberTail, noteNS.substring(from: quoteStart + n.end)),
           !conflictingAmount(note, amounts, quoteStart + n.start, quoteStart + n.end) {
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
