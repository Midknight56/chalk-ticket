import Foundation

// Port of shared/logic/pins.ts and clause coverage. Code decides; the
// tailor answers.

public struct Pin: Equatable, Sendable {
  public var rule: String
  /// red, blue or box.
  public var colour: String
  public var vars: [String: String]
  public var answers: [String]
  public var lineId: String?
  public var clauseId: String?

  public init(rule: String, colour: String = "red", vars: [String: String] = [:], answers: [String] = [], lineId: String? = nil,
              clauseId: String? = nil) {
    self.rule = rule
    self.colour = colour
    self.vars = vars
    self.answers = answers
    self.lineId = lineId
    self.clauseId = clauseId
  }
}

public struct PinClause: Sendable {
  public var id: String
  public var start: Int
  public var end: Int
  /// pending, work_shown, remark (nil counts as pending).
  public var decision: String?

  public init(id: String, start: Int, end: Int, decision: String? = nil) {
    self.id = id
    self.start = start
    self.end = end
    self.decision = decision
  }
}

public struct PinAllowance: Codable, Equatable, Sendable {
  public var part: String
  public var side: String
  public var amount: Double
  public var unit: Unit

  public init(part: String, side: String, amount: Double, unit: Unit) {
    self.part = part
    self.side = side
    self.amount = amount
    self.unit = unit
  }
}

public struct SecondReaderInput: Sendable {
  public struct Diff: Sendable {
    public var id: String
    public var text: String
    public var kept: Bool
  }

  public var status: String
  public var kept: Bool?
  public var diffs: [Diff]
}

public struct PinResult: Sendable {
  public var lines: [String: [Pin]]
  public var clauses: [String: Pin]
  public var fitting: [Pin]
  public var red: Int
  public var canConfirm: Bool
}

public struct Pins: Sendable {
  let rules: Rules
  let units: Units
  let state: StateEngine
  let sentences: Sentences

  public init(_ rules: Rules) {
    self.rules = rules
    units = Units(rules)
    state = StateEngine(rules)
    sentences = Sentences(rules)
  }

  public static func asymDigest(part: String, family: String, left: Int, right: Int) -> String {
    Digest.sha256Hex("\(part)|\(family)|\(left)|\(right)")
  }

  static func cap(_ s: String) -> String { s.prefix(1).uppercased() + s.dropFirst() }
  static func isLive(_ l: Line) -> Bool { l.status != "rejected" }

  /// JavaScript's String(number): no ".0" on a whole number.
  public static func jsNumber(_ x: Double) -> String {
    x.rounded() == x && abs(x) < 1e15 ? String(Int(x)) : String(x)
  }

  func pin(_ rule: String, _ vars: [String: String] = [:], _ answers: [String]? = nil) -> Pin {
    let row = rules.pins[rule]
    let colour = row?.colour ?? "red"
    return Pin(rule: rule, colour: colour == "band" ? "red" : colour, vars: vars, answers: answers ?? row?.answers ?? [])
  }

  static func unitOf(_ l: Line) -> Unit? { Unit(rawValue: l.unit) }

  func allowanceNm(_ allowances: [PinAllowance], _ part: String, _ side: String) -> Int? {
    guard let a = allowances.first(where: { $0.part == part && ($0.side == side || $0.side == "none") }) else { return nil }
    guard case .ok(let v) = units.parseAmountField(Self.jsNumber(a.amount)) else { return nil }
    return Units.nmOf(v, a.unit).nm
  }

  func opsOf(family: String) -> [String] { rules.enums.OPS.filter { rules.ops[$0]?.family == family } }

  /// The ops of one family, for the S7 picker and R21 chips.
  public func opsOfFamily(_ op: String) -> [String] { opsOf(family: state.familyOf(op)) }

  static let pieceCut = try! NSRegularExpression(pattern: "\\s*(?:[,;]|\\band\\b|\\bbut\\b)\\s*")

  /// Decision D10: a negation word counts for a line when it is in the line's quote, or in a piece of the clause (cut at a
  /// comma, a semicolon, "and", "but") that names the line's part or names no part at all. "keep buttons" names the
  /// buttons, so it does not stop "sleeves up 1.5".
  public func negatedFor(quote: String, part: String, clauseLower: String) -> Bool {
    let neg = { (t: String) in rules.words.negationWords.contains { Units.hasWord(t, $0) } }
    if neg(quote.lowercased()) { return true }
    let mine = rules.parts[part]?.words ?? []
    let ns = clauseLower as NSString
    var pieces: [String] = []
    var from = 0
    for m in Self.pieceCut.matches(in: clauseLower, range: NSRange(location: 0, length: ns.length)) {
      pieces.append(ns.substring(with: NSRange(location: from, length: m.range.location - from)))
      from = m.range.location + m.range.length
    }
    pieces.append(ns.substring(from: from))
    for piece in pieces where neg(piece) {
      let named = rules.parts.values.contains { $0.words.contains { Units.hasWord(piece, $0) } }
      if !named || mine.contains(where: { Units.hasWord(piece, $0) }) { return true }
    }
    return false
  }

  static let rangeRe = try! NSRegularExpression(pattern: "\\d\\s*([-\u{2013}\u{2014}]|to|or)\\s*\\d", options: .caseInsensitive)

  public func pinsFor(fitting: Fitting, earlier: [Fitting], clauses: [PinClause], garment: String,
                      allowances: [PinAllowance], shopUnit: Unit, secondReader: SecondReaderInput? = nil) -> PinResult {
    let note = (fitting.noteText ?? "") as NSString
    var noIssues: [StateIssue] = []
    let before = state.entriesAfter(earlier.filter { $0.id != fitting.id }, shopUnit: shopUnit, issues: &noIssues)
    var after = before
    var issues: [StateIssue] = []
    state.applyFitting(&after, fitting, shopUnit: shopUnit, issues: &issues, lineFilter: Self.isLive)
    let lines = fitting.lines.filter(Self.isLive)
    var out: [String: [Pin]] = [:]
    func add(_ l: Line, _ p: Pin) {
      var q = p
      q.lineId = l.id
      out[l.id, default: []].append(q)
    }
    func clauseText(_ l: Line) -> String {
      let ids = l.sourceClauseIds ?? []
      let ks = clauses.filter { ids.contains($0.id) }
      if ks.isEmpty { return l.quote ?? "" }
      return ks.map { note.substring(with: NSRange(location: $0.start, length: $0.end - $0.start)) }.joined(separator: " ")
    }
    func keys(_ l: Line) -> [String] {
      state.keysOf(part: l.part, side: l.side, op: l.op, basis: l.basis, basisResolved: l.basisResolved)
    }
    func unitOrShop(_ e: Entry) -> Unit { Unit(rawValue: e.inputUnit) ?? shopUnit }
    let sideWords = rules.words.sideWords

    for (idx, l) in lines.enumerated() {
      let fam = state.familyOf(l.op)
      let basis = StateEngine.effectiveBasis(l.basis, l.basisResolved)
      let lk = keys(l)
      let unit = Self.unitOf(l)
      let ctext = clauseText(l).lowercased()
      let quote = l.quote ?? ""
      let quoteNums = units.parseNumbers(quote)
      let distinct = Set(quoteNums.map(\.value))
      let twoAmounts = distinct.count >= 2 || quoteNums.contains(where: \.ambiguous)
      let place = sentences.whereOf(part: l.part, side: l.side)
      let manual = l.origin == "manual"

      // R21: negation or range in the clause, or no word of the op in it.
      if !manual && l.meaningConfirmed != true {
        let ctextRange = NSRange(location: 0, length: (ctext as NSString).length)
        let negation = l.op != "cancel" && (negatedFor(quote: l.quote ?? "", part: l.part, clauseLower: ctext)
          || units.parseNumbers(ctext).contains { $0.ambiguous && Self.rangeRe.firstMatch(in: ctext, range: ctextRange) != nil })
        let grounded = rules.groundExempt.contains(l.op) || basis == "same_as_before"
          || (rules.ops[l.op]?.words ?? []).contains { !rules.shorthandWords.contains($0) && Units.hasWord(ctext, $0) }
        if negation || !grounded {
          let family = fam == "NONE" ? [] : opsOf(family: fam).map { "op:\($0)" }
          add(l, pin("R21", [:], family + (negation ? ["drop_planned"] : []) + ["edit"]))
        }
      }
      // R23 before R22: left and right with two amounts asks for two lines, which also settles the amount.
      let lowerQuote = quote.lowercased()
      let lr = (sideWords["left"] ?? []).contains { Units.hasWord(lowerQuote, $0) }
        && (sideWords["right"] ?? []).contains { Units.hasWord(lowerQuote, $0) }
      let r23 = !manual && lr && distinct.count >= 2
      let r22 = !r23 && !manual && twoAmounts && l.amount == nil && basis != "same_as_before"
      if r22 { add(l, pin("R22", [:], quoteNums.indices.map { "num:\($0)" } + ["edit"])) }
      if r23 { add(l, pin("R23", [:], ["two_lines"])) }
      if !manual, let qs = l.quoteStart, qs >= 0, !clauses.isEmpty, (l.sourceClauseIds ?? []).isEmpty {
        var seen: Set<String> = []
        var labels: [String: String] = [:]
        var answers: [String] = []
        for (index, match) in Checker.quotePlaces(in: note as String, quote: quote).enumerated() {
          let context = clauses.filter { $0.start < match.end && match.start < $0.end }
            .map { note.substring(with: NSRange(location: $0.start, length: $0.end - $0.start)) }.joined(separator: " ")
          let words = jsTrim(context)
          let label = words.isEmpty ? match.text : words
          guard seen.insert(Checker.normQuote(label)).inserted else { continue }
          let answer = "place:\(index)"
          labels[answer] = label
          answers.append(answer)
        }
        if answers.count > 1 { add(l, pin("R24", labels, answers)) }
      }
      let needs = rules.ops[l.op]?.needsAmount ?? false
      if needs && l.amount == nil && basis != "same_as_before" && l.op != "cancel" && !r22 && !r23 { add(l, pin("R2")) }
      if let amount = l.amount, l.unit == "none" { add(l, pin("R3", ["amount": l.inputText ?? Self.jsNumber(amount)])) }
      if state.sidedOf(l.part) == "must" && l.side == .none { add(l, pin("R4")) }
      // R5: a unit change on a key held before.
      if let unit, let nm = l.nm, l.unitConfirmed != true {
        let old = lk.compactMap { before[$0] }
          .first { $0.inputUnit != "none" && $0.inputUnit != unit.rawValue && $0.signedNm != nil }
        if let old, let oldUnit = Unit(rawValue: old.inputUnit) {
          let oldText = Units.showNm(abs(old.signedNm!), oldUnit).text
          let amountTxt = l.inputText ?? Units.showNm(nm, unit).text
          var vars = ["old": oldText, "oldUnit": oldUnit.rawValue, "amount": amountTxt, "unit": unit.rawValue,
                      "converted": Units.showNm(nm, oldUnit).text]
          if oldText == amountTxt { vars["same"] = "1" }
          add(l, pin("R5", vars))
        }
      }
      // R7 and R8: against an earlier line of this fitting.
      if StateEngine.isMeasured(fam) && basis == "total", let nm = l.nm {
        for o in lines.prefix(idx) {
          guard StateEngine.effectiveBasis(o.basis, o.basisResolved) == "total", let onm = o.nm,
                StateEngine.isMeasured(state.familyOf(o.op)) else { continue }
          if !keys(o).contains(where: lk.contains) { continue }
          if o.op == l.op && onm != nm {
            add(l, pin("R7", ["where": place, "a": Units.amountText(onm, Self.unitOf(o) ?? shopUnit),
                              "b": Units.amountText(nm, unit ?? shopUnit), "other": o.id]))
            break
          }
          if state.familyOf(o.op) == fam && state.signOf(o.op) != state.signOf(l.op) {
            add(l, pin("R8", ["where": place, "opA": rules.ops[o.op]!.shown, "opB": rules.ops[l.op]!.shown.lowercased(), "other": o.id]))
            break
          }
        }
      }
      // R9: unstated on a key held before.
      if StateEngine.isMeasured(fam) && l.basis == "unstated" && l.basisResolved == nil, let nm = l.nm, let unit {
        if let old = lk.compactMap({ before[$0] }).first(where: { $0.signedNm != nil }) {
          let sum = abs(old.signedNm! + state.signOf(l.op) * nm)
          add(l, pin("R9", [
            "Where": Self.cap(place),
            "old": Units.amountText(abs(old.signedNm!), Unit(rawValue: old.inputUnit) ?? unit),
            "amount": l.inputText ?? Units.showNm(nm, unit).text, "unit": unit.rawValue, "sum": Units.amountText(sum, unit),
          ]))
        }
      }
      // R11: over the limit for the op (changes only).
      if basis != "finished", let nm = l.nm, let unit, let limit = rules.limits.r11Nm[l.op], nm > limit, l.rangeConfirmed != true {
        let other: Unit = unit == .in ? .cm : .in
        let asCm = unit == .in && l.amount != nil ? Int((l.amount! * 10_000_000 + 0.5).rounded(.down)) : Int.max
        let answers = ["keep_range"] + (asCm <= limit ? ["make_cm"] : []) + ["edit"]
        add(l, pin("R11", ["amount": l.inputText ?? l.amount.map(Self.jsNumber) ?? "", "unit": unit.rawValue,
                           "converted": Units.amountText(nm, other), "op": rules.ops[l.op]!.shown.lowercased()], answers))
      }
      // R12 and R28: cloth allowance for let out and lengthen.
      if l.op == "let_out" || l.op == "lengthen" {
        var anyAllowance = false
        for k in lk {
          let p = StateEngine.parseKey(k)
          guard let alw = allowanceNm(allowances, p.part, p.side.rawValue) else { continue }
          anyAllowance = true
          if let e = after[k], let s = e.signedNm, s > alw {
            add(l, pin("R12", ["Op": rules.ops[l.op]!.shown, "amount": Units.amountText(s, unitOrShop(e)),
                               "allowance": Units.amountText(alw, shopUnit)]))
            break
          }
        }
        if !anyAllowance && l.allowanceNoticeOk != true { add(l, pin("R28")) }
      }
      // R19: a cancel needs its target.
      if l.op == "cancel" && (l.cancelTargets ?? []).isEmpty {
        let targets = before.keys.filter { StateEngine.parseKey($0).part == l.part }.map { "target:\($0)" }
        add(l, pin("R19", [:], targets + ["none_of_these"]))
      }
      // R20: as before with nothing planned.
      if basis == "same_as_before" && l.op != "cancel" && lk.contains(where: { before[$0] == nil }) {
        add(l, pin("R20", ["where": place]))
      }
      // R25: a finished key and a change key at one place.
      for k in lk {
        let p = StateEngine.parseKey(k)
        let fin = after["\(p.part)|\(p.side.rawValue)|finished"]
        let chg = ["LENGTH", "WIDTH", "TAPER"].lazy.compactMap { after["\(p.part)|\(p.side.rawValue)|\($0)"] }.first
        if let fin, let chg {
          add(l, pin("R25", ["finished": Units.amountText(fin.signedNm!, unitOrShop(fin)),
                             "change": Units.amountText(abs(chg.signedNm!), unitOrShop(chg))], ["use_finished", "use_change"]))
          break
        }
      }
      // R26: over 500 in in all.
      if issues.contains(where: { lk.contains($0.key) }) { add(l, pin("R26", ["Where": Self.cap(place)])) }
      // R27: taper needs extent and scope.
      if l.op == "taper" && (l.extent == nil || l.measurementScope == nil) {
        add(l, pin("R27", [:], ["extent:whole", "extent:knee", "extent:other", "scope:total", "scope:each_seam", "scope:each_side"]))
      }
      // R18: the part is not on this garment.
      if garment != "other" && l.partConfirmed != true, let g = rules.garments[garment], !g.parts.contains(l.part) {
        add(l, pin("R18", ["Garment": Self.cap(g.plural), "part": rules.parts[l.part]?.shown ?? l.part]))
      }
    }

    // R10: left and right differ after this fitting (per part, family and exact pair).
    for fam in ["LENGTH", "WIDTH", "TAPER"] {
      var seen: [String] = []
      for e in after.values where e.family == fam && e.kind == .change && !seen.contains(e.part) { seen.append(e.part) }
      for part in seen {
        guard let le = after["\(part)|left|\(fam)"], let ri = after["\(part)|right|\(fam)"], le.signedNm != ri.signedNm
        else { continue }
        let d = Self.asymDigest(part: part, family: fam, left: le.signedNm!, right: ri.signedNm!)
        // A Yes to this exact pair, in this fitting or an earlier one, holds: the digest has both values (g02).
        if (fitting.asymOk ?? []).contains(d) || earlier.contains(where: { ($0.asymOk ?? []).contains(d) }) { continue }
        let vars = ["a": Units.amountText(abs(le.signedNm!), unitOrShop(le)),
                    "b": Units.amountText(abs(ri.signedNm!), unitOrShop(ri)), "digest": d]
        for l in lines where keys(l).contains(where: { $0 == le.key || $0 == ri.key }) { add(l, pin("R10", vars)) }
      }
    }

    // Order each line's pins by precedence (stable, like Array.sort).
    let rank = { (r: String) in rules.pinOrder.firstIndex(of: r) ?? -1 }
    for id in out.keys {
      out[id] = out[id]!.enumerated().sorted { (rank($0.element.rule), $0.offset) < (rank($1.element.rule), $1.offset) }.map(\.element)
    }
    for l in lines where out[l.id] == nil { out[l.id] = [] }

    // R6: clause coverage.
    var boxed: [String: Pin] = [:]
    for c in clauses where c.decision != "remark" {
      let inside = lines.filter { l in
        guard let qs = l.quoteStart, let qe = l.quoteEnd, qs >= 0 else { return false }
        return qs < c.end && c.start < qe
      }
      var covered = !inside.isEmpty
      if covered {
        let text = note.substring(with: NSRange(location: c.start, length: c.end - c.start))
        for n in units.parseNumbers(text) {
          let at = c.start + n.start
          let used = inside.contains { l in
            at >= l.quoteStart! && at < l.quoteEnd!
              && (l.amount == n.value || (l.amount == nil && (out[l.id] ?? []).contains { $0.rule == "R22" || $0.rule == "R23" }))
          }
          if !used { covered = false; break }
        }
      }
      if !covered {
        var p = pin("R6")
        p.clauseId = c.id
        boxed[c.id] = p
      }
    }

    var fittingPins: [Pin] = []
    if let sr = secondReader, sr.status == "differs", sr.kept != true {
      for d in sr.diffs where !d.kept { fittingPins.append(pin("R16", ["diff": d.text, "diffId": d.id])) }
    }
    let red = out.values.flatMap { $0 }.filter { $0.colour == "red" }.count + boxed.count
    return PinResult(lines: out, clauses: boxed, fitting: fittingPins, red: red, canConfirm: red == 0)
  }
}
