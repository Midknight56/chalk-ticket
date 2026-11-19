import Foundation

/// The customer copy's fixed instructions (16.A6, the same as web/src/data/copy.ts): a code built table in English,
/// Spanish or French. The model only adds a short explanation beside it; a failed explanation never hides these rows.
public enum CopyLang: String, CaseIterable, Sendable { case en, es, fr }

public struct CopyLine: Equatable, Sendable {
  public var part: String
  public var side: String
  public var op: String
  public var kind: String
  public var nm: Int?
  public var unit: String?
  public var cut: String?
  public var sentence: String

  public init(part: String, side: String, op: String, kind: String, nm: Int?, unit: String?, cut: String?, sentence: String) {
    self.part = part
    self.side = side
    self.op = op
    self.kind = kind
    self.nm = nm
    self.unit = unit
    self.cut = cut
    self.sentence = sentence
  }
}

public struct CopyRow: Equatable, Sendable {
  public var part: String
  public var op: String
  public var side: String
  public var amount: String
  public var warning: String?

  public init(part: String, op: String, side: String, amount: String, warning: String? = nil) {
    self.part = part
    self.op = op
    self.side = side
    self.amount = amount
    self.warning = warning
  }
}

public struct CopyDict: Decodable, Sendable {
  public var fields: [String: String]
  public var parts: [String: String]
  public var ops: [String: String]
  public var sides: [String: String]
  public var fixed: [String: String]
  /// A person has read the translation (the review receipt). A table without the field counts as not reviewed.
  public var reviewed: Bool = false
  /// The copy's due date shape ("{weekday}, {d} {month}") and its word lists, weekdays Monday first. English has none.
  public var date: String? = nil
  public var weekdays: [String]? = nil
  public var months: [String]? = nil

  /// "Check this translation." in the table's own language while no review receipt exists (spec C line 3383).
  public var checkNote: String? { reviewed ? nil : fixed["checkTranslation"] }

  enum CodingKeys: String, CodingKey { case fields, parts, ops, sides, fixed, reviewed, date, weekdays, months }

  public init(fields: [String: String], parts: [String: String], ops: [String: String], sides: [String: String], fixed: [String: String],
              reviewed: Bool) {
    self.fields = fields
    self.parts = parts
    self.ops = ops
    self.sides = sides
    self.fixed = fixed
    self.reviewed = reviewed
  }

  public init(from decoder: any Decoder) throws {
    let c = try decoder.container(keyedBy: CodingKeys.self)
    fields = try c.decode([String: String].self, forKey: .fields)
    parts = try c.decode([String: String].self, forKey: .parts)
    ops = try c.decode([String: String].self, forKey: .ops)
    sides = try c.decode([String: String].self, forKey: .sides)
    fixed = try c.decode([String: String].self, forKey: .fixed)
    reviewed = try c.decodeIfPresent(Bool.self, forKey: .reviewed) ?? false
    date = try c.decodeIfPresent(String.self, forKey: .date)
    weekdays = try c.decodeIfPresent([String].self, forKey: .weekdays)
    months = try c.decodeIfPresent([String].self, forKey: .months)
  }
}

public struct CopyTable: Sendable {
  let dicts: [CopyLang: CopyDict]

  public init(rules: Rules) throws {
    let s = rules.strings
    let en = CopyDict(
      fields: ["part": "Part", "action": "Work", "side": "Side", "amount": "Amount", "change": "Change", "finished": "Finished"],
      parts: rules.parts.mapValues(\.shown),
      ops: rules.ops.mapValues(\.shown),
      sides: ["left": s["side.left"] ?? "", "right": s["side.right"] ?? "", "both": s["side.both"] ?? "", "none": ""],
      fixed: Dictionary(uniqueKeysWithValues: s.filter { $0.key.hasPrefix("fixed.") }.map { (String($0.key.dropFirst(6)), $0.value) }),
      // English is the code owned original, not a translation.
      reviewed: true)
    let load = { (lang: String) in
      try JSONDecoder().decode(CopyDict.self, from: Data(contentsOf: rules.shared.appending(path: "rules/strings.\(lang).json")))
    }
    dicts = [.en: en, .es: try load("es"), .fr: try load("fr")]
  }

  public func dict(_ lang: CopyLang) -> CopyDict { dicts[lang]! }

  public func rows(_ lines: [CopyLine], _ lang: CopyLang) -> [CopyRow] {
    let d = dict(lang)
    return lines.map { l in
      CopyRow(part: d.parts[l.part] ?? l.part,
              op: l.kind == "finished" ? d.fields["finished"] ?? "" : d.ops[l.op] ?? l.op,
              side: l.side == "none" ? "" : d.sides[l.side] ?? l.side,
              amount: l.nm.flatMap { nm in l.unit.flatMap(Unit.init(rawValue:)).map { Units.amountText(nm, $0) } } ?? "",
              warning: l.cut == "cut" ? d.fixed["cut"] : l.cut == "turn_up" ? d.fixed["turn_up"] : nil)
    }
  }
}
