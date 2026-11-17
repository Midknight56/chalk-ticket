import Foundation

// Port of shared/logic/sentences.ts. The ticket's words in English, built by code, never by a model.

public struct Sentences: Sendable {
  let rules: Rules

  public init(_ rules: Rules) { self.rules = rules }

  /// Fills {name} and the one and many form {name|one|many}: "one" when the value is 1, else "many".
  public static func fill(_ template: String, _ vars: [String: String]) -> String {
    let forms = try! NSRegularExpression(pattern: "\\{(\\w+)\\|([^|{}]*)\\|([^|{}]*)\\}")
    let counted = Mask.replace(forms, in: template) { m in
      let parts = m.dropFirst().dropLast().split(separator: "|", omittingEmptySubsequences: false).map(String.init)
      guard let v = vars[parts[0]] else { return m }
      return Double(v) == 1 ? parts[1] : parts[2]
    }
    let re = try! NSRegularExpression(pattern: "\\{(\\w+)\\}")
    return Mask.replace(re, in: counted) { m in vars[String(m.dropFirst().dropLast())] ?? m }
  }

  public func whereOf(part: String, side: Side) -> String {
    let p = rules.parts[part]
    let shown = p?.shown ?? part
    if side == .left || side == .right { return "\(side.rawValue) \(shown)" }
    if side == .both, let plural = p?.plural { return Self.fill(rules.strings["sentence.both"] ?? "both {plural}", ["plural": plural]) }
    return shown
  }

  public func amountOf(nm: Int, unit: Unit) -> String {
    let s = Units.showNm(nm, unit)
    let about = s.approx && !s.text.hasPrefix("less") ? (rules.strings["sentence.about"] ?? "") : ""
    return "\(about)\(s.text) \(unit.rawValue)"
  }

  public func sentence(part: String, side: Side, op: String, kind: EntryKind, nm: Int?, unit: String,
                       remark: String? = nil) -> String {
    let place = whereOf(part: part, side: side)
    var amount = ""
    if let nm, let u = Unit(rawValue: unit) { amount = amountOf(nm: nm, unit: u) }
    let key: String
    if kind == .finished { key = "sentence.finished" }
    else if op == "move" && !amount.isEmpty { key = "sentence.moveBy" }
    else { key = "sentence.\(op)" }
    let base = rules.strings[key] ?? key
    // "Shorten the both leg hems" is not English: "the" is dropped before "both".
    let shown = rules.parts[part]?.shown ?? part
    let template = side == .both && place != shown ? base.replacingOccurrences(of: "the {where}", with: "{where}") : base
    let text = Self.fill(template, ["where": place, "amount": amount])
    if let remark { return "\(text) (\(remark))" }
    return text
  }

  public func sentence(_ l: StateLine) -> String {
    sentence(part: l.part, side: l.side, op: l.op, kind: l.kind, nm: l.nm, unit: l.unit, remark: l.remark)
  }
}
