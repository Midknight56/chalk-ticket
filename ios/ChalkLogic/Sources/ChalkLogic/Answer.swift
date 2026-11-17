import Foundation

// Port of shared/logic/answer.ts: one tap on a pin answer and what it stores. Pure: the input is never changed.
// Answers that need a screen return `ui` and leave the fitting as it was.

public struct AnswerPin: Sendable {
  public var rule: String
  public var vars: [String: String]
  public var lineId: String?
  public var clauseId: String?
  public init(rule: String, vars: [String: String] = [:], lineId: String? = nil, clauseId: String? = nil) {
    self.rule = rule
    self.vars = vars
    self.lineId = lineId
    self.clauseId = clauseId
  }
}

public struct AnswerResult: Sendable {
  public var fitting: Fitting
  /// edit_line, add_line, edit_cloth, approve, new_fitting, renumber.
  public var ui: String?
  /// The clause the answer marked as a remark.
  public var remarkClauseId: String?
}

public enum AnswerError: Error, Equatable { case noAnswer(String, String), needsLine(String), needsClause }

public struct Answers: Sendable {
  let rules: Rules
  let units: Units
  let state: StateEngine
  public init(_ rules: Rules) {
    self.rules = rules
    units = Units(rules)
    state = StateEngine(rules)
  }

  static let scopes = ["total": "total_reduction", "each_seam": "each_seam", "each_side": "each_side"]
  static let measured = ["LENGTH", "WIDTH", "TAPER"]

  func nmFor(_ l: Line, _ unit: Unit) -> Int? {
    let text = l.inputText ?? l.amount.map(Pins.jsNumber) ?? ""
    guard case .ok(let v) = units.parseAmountField(text) else { return nil }
    return Units.nmOf(v, unit).nm
  }

  /// The place of the n-th copy of `part` in the text, in UTF-16 units; -1 when there is none.
  static func nthIndex(_ text: String, _ part: String, _ n: Int) -> Int {
    let t = text as NSString
    var at = t.range(of: part).location
    var i = 0
    while i < n && at != NSNotFound {
      let from = at + 1
      at = from > t.length ? NSNotFound : t.range(of: part, range: NSRange(location: from, length: t.length - from)).location
      i += 1
    }
    return at == NSNotFound ? -1 : at
  }

  func keys(_ l: Line) -> [String] {
    state.keysOf(part: l.part, side: l.side, op: l.op, basis: l.basis, basisResolved: l.basisResolved)
  }

  public func apply(fitting input: Fitting, pin: AnswerPin, answer: String, clauses: [(id: String, start: Int, end: Int)],
                    newId: () -> String) throws -> AnswerResult {
    var f = input
    f.remarks = input.remarks ?? []
    f.removedKeys = input.removedKeys ?? []
    f.asymOk = input.asymOk ?? []
    let screen = { (ui: String) in AnswerResult(fitting: input, ui: ui) }
    let lineIndex = f.lines.firstIndex { $0.id == pin.lineId }
    func need() throws -> Int {
      guard let lineIndex else { throw AnswerError.needsLine(pin.rule) }
      return lineIndex
    }
    func edit(_ patch: (inout Line) -> Void) throws {
      let i = try need()
      patch(&f.lines[i])
      f.lines[i].status = "edited"
    }
    func reject(_ id: String?) { if let i = f.lines.firstIndex(where: { $0.id == id }) { f.lines[i].status = "rejected" } }
    func addKey(_ k: String) { if !f.removedKeys!.contains(k) { f.removedKeys!.append(k) } }
    let bad = AnswerError.noAnswer(pin.rule, answer)
    let colon = answer.firstIndex(of: ":")
    let head = colon.map { String(answer[..<$0]) } ?? answer
    let arg = colon.map { String(answer[answer.index(after: $0)...]) } ?? ""
    let done = { AnswerResult(fitting: f, ui: nil) }

    switch pin.rule {
    case "R2", "R20":
      if answer == "type_amount" { return screen("edit_line") }
      if answer == "remove" { f.lines[try need()].status = "rejected"; return done() }
    case "R3":
      if answer == "unit_cm" || answer == "unit_in" {
        let unit: Unit = answer == "unit_cm" ? .cm : .in
        let nm = nmFor(f.lines[try need()], unit)
        try edit { $0.unit = unit.rawValue; $0.nm = nm }
        return done()
      }
    case "R4":
      if ["side_left", "side_right", "side_both"].contains(answer) {
        try edit { $0.side = Side(rawValue: String(answer.dropFirst(5)))! }
        return done()
      }
    case "R5":
      if answer == "keep_unit" { f.lines[try need()].unitConfirmed = true; return done() }
      if answer == "swap_unit", let unit = Unit(rawValue: pin.vars["oldUnit"] ?? "") {
        let nm = nmFor(f.lines[try need()], unit)
        try edit { $0.unit = unit.rawValue; $0.nm = nm; $0.unitConfirmed = true }
        return done()
      }
      if answer == "edit" { return screen("edit_line") }
    case "R6":
      guard let c = clauses.first(where: { $0.id == pin.clauseId }) else { throw AnswerError.needsClause }
      if answer == "add_line" { return screen("add_line") }
      if answer == "remark" {
        let text = ((f.noteText ?? "") as NSString).substring(with: NSRange(location: c.start, length: c.end - c.start))
          .trimmingCharacters(in: .whitespacesAndNewlines)
        if !f.remarks!.contains(text) { f.remarks!.append(text) }
        return AnswerResult(fitting: f, ui: nil, remarkClauseId: c.id)
      }
    case "R7", "R8":
      if answer == "keep_a" { reject(f.lines[try need()].id); return done() }
      if answer == "keep_b" { _ = try need(); reject(pin.vars["other"]); return done() }
      if answer == "edit" && pin.rule == "R8" { return screen("edit_line") }
    case "R9":
      if answer == "basis_total" || answer == "basis_additional" {
        f.lines[try need()].basisResolved = answer == "basis_total" ? "total" : "additional"
        return done()
      }
    case "R10":
      if answer == "asym_yes" {
        let d = pin.vars["digest"] ?? ""
        if !f.asymOk!.contains(d) { f.asymOk!.append(d) }
        return done()
      }
    case "R11":
      if answer == "keep_range" { f.lines[try need()].rangeConfirmed = true; return done() }
      if answer == "make_cm" {
        let nm = nmFor(f.lines[try need()], .cm)
        try edit { $0.unit = "cm"; $0.nm = nm }
        return done()
      }
      if answer == "edit" { return screen("edit_line") }
    case "R12":
      if answer == "edit" { return screen("edit_line") }
      if answer == "edit_cloth" { return screen("edit_cloth") }
    case "R13":
      if answer == "approve" { return screen("approve") }
    case "R16":
      if answer == "fix_new_fitting" { return screen("new_fitting") }
      if answer == "keep_mine" { return AnswerResult(fitting: input, ui: nil) }
    case "R17":
      if answer == "renumber" { return screen("renumber") }
    case "R18":
      if answer == "part_ok" { f.lines[try need()].partConfirmed = true; return done() }
      if answer == "edit" { return screen("edit_line") }
    case "R19":
      if head == "target" && !arg.isEmpty {
        let i = try need()
        f.lines[i].cancelTargets = (f.lines[i].cancelTargets ?? []).filter { $0 != arg } + [arg]
        addKey(arg)
        return done()
      }
      if answer == "none_of_these" { f.lines[try need()].status = "rejected"; return done() }
    case "R21":
      if head == "op" && !arg.isEmpty { try edit { $0.op = arg; $0.meaningConfirmed = true }; return done() }
      if answer == "drop_planned" {
        try edit {
          $0.amount = nil
          $0.nm = nil
          $0.inputText = nil
          $0.op = "cancel"
          $0.unit = "none"
          $0.meaningConfirmed = true
        }
        return done()
      }
      if answer == "edit" { return screen("edit_line") }
    case "R22":
      if answer == "edit" { return screen("edit_line") }
      let i = try need()
      let quote = f.lines[i].quote ?? ""
      let nums = units.parseNumbers(quote)
      guard head == "num", let k = Int(arg), k >= 0, k < nums.count else { throw bad }
      let n = nums[k]
      let unit = f.lines[i].unit != "none" ? f.lines[i].unit : (units.unitAfter(quote, n.end)?.rawValue ?? "none")
      try edit {
        $0.amount = n.value
        $0.inputText = n.text
        $0.valueConfirmed = true
        $0.unit = unit
        if let u = Unit(rawValue: unit) { $0.nm = Units.nmOf(Rational(num: n.num, den: n.den), u).nm }
      }
      return done()
    case "R23":
      guard answer == "two_lines" else { throw bad }
      let i = try need()
      let l = f.lines[i]
      let quote = l.quote ?? ""
      let q = quote.lowercased()
      let nq = q as NSString
      let nums = units.parseNumbers(quote)
      func at(_ list: [String]) -> Int {
        list.map { w in Units.hasWord(q, w) ? nq.range(of: w).location : Int.max }.min() ?? Int.max
      }
      var made: [Line] = []
      for side in [Side.left, .right] {
        let from = at(rules.words.sideWords[side.rawValue] ?? [])
        guard let n = nums.first(where: { $0.start > from }) ?? nums.filter({ $0.start < from }).last else { continue }
        let unit = l.unit != "none" ? l.unit : (units.unitAfter(quote, n.end)?.rawValue ?? "none")
        var nl = l
        nl.id = newId()
        nl.side = side
        nl.amount = n.value
        nl.inputText = n.text
        nl.unit = unit
        nl.status = "edited"
        nl.nm = Unit(rawValue: unit).map { Units.nmOf(Rational(num: n.num, den: n.den), $0).nm }
        made.append(nl)
      }
      f.lines[i].status = "rejected"
      f.lines.insert(contentsOf: made, at: i + 1)
      return done()
    case "R24":
      let i = try need()
      let quote = f.lines[i].quote ?? ""
      let start = head == "place" ? Int(arg).map { Self.nthIndex(f.noteText ?? "", quote, $0) } ?? -1 : -1
      guard start >= 0 else { throw bad }
      let end = start + (quote as NSString).length
      f.lines[i].quoteStart = start
      f.lines[i].quoteEnd = end
      f.lines[i].sourceClauseIds = clauses.filter { $0.start < end && start < $0.end }.map(\.id)
      return done()
    case "R25":
      guard answer == "use_finished" || answer == "use_change" else { throw bad }
      let finished = answer == "use_finished"
      let places = keys(f.lines[try need()]).map { k -> String in let p = StateEngine.parseKey(k); return "\(p.part)|\(p.side.rawValue)" }
      func drop(_ k: String) -> Bool {
        let tail = StateEngine.parseKey(k).tail
        return finished ? Self.measured.contains(tail) : tail == "finished"
      }
      for p in places {
        for tail in finished ? Self.measured : ["finished"] {
          if finished && tail != "LENGTH"
            && !f.lines.contains(where: { $0.status != "rejected" && keys($0).contains("\(p)|\(tail)") }) { continue }
          addKey("\(p)|\(tail)")
        }
      }
      for j in f.lines.indices where f.lines[j].status != "rejected" {
        let hit = keys(f.lines[j]).contains { k in
          let p = StateEngine.parseKey(k)
          return places.contains("\(p.part)|\(p.side.rawValue)") && drop(k)
        }
        if hit { f.lines[j].status = "rejected" }
      }
      return done()
    case "R26":
      if answer == "edit" { return screen("edit_line") }
    case "R27":
      if head == "extent" {
        if arg == "other" { return screen("edit_line") }
        if arg == "whole" || arg == "knee" { try edit { $0.extent = arg }; return done() }
      }
      if head == "scope", let s = Self.scopes[arg] { try edit { $0.measurementScope = s }; return done() }
    case "R28":
      if answer == "ok" { f.lines[try need()].allowanceNoticeOk = true; return done() }
      if answer == "add_cloth" { return screen("edit_cloth") }
    default:
      break
    }
    throw bad
  }
}
