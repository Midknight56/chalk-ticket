import Foundation

// Port of shared/logic/compare.ts: the second reader compare. A is the first reading, B the second reader's.
// Compared per expanded key on operation, signed amount, unit, basis, extent, measurement scope and presence of
// an amount.

public struct ReadingDiff: Equatable, Sendable {
  public var id: String
  /// extra, missing, meaning, incomplete, amount, unit.
  public var kind: String
  public var key: String
  public var quote: String
  public var aLineId: String?
  public var bLineId: String?
  /// The second reader's line, for "extra" and the other kinds where B has one.
  public var candidate: Line?
  public var kept: Bool
}

public struct CompareResult: Equatable, Sendable {
  /// agreed, differs, failed.
  public var status: String
  public var diffs: [ReadingDiff]
}

public struct Comparer: Sendable {
  let rules: Rules
  let state: StateEngine
  public init(_ rules: Rules) {
    self.rules = rules
    state = StateEngine(rules)
  }

  static func live(_ l: Line) -> Bool { l.status != "rejected" }
  static func norm(_ s: String?) -> String { (s ?? "").trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }
  static func hasAmount(_ l: Line) -> Bool { l.amount != nil && l.unit != "none" }

  func classify(_ a: Line, _ b: Line) -> String? {
    if a.op != b.op { return "meaning" }
    let ea = StateEngine.effectiveBasis(a.basis, a.basisResolved)
    if ea != StateEngine.effectiveBasis(b.basis, b.basisResolved) { return "meaning" }
    if Self.norm(a.extent) != Self.norm(b.extent) || Self.norm(a.measurementScope) != Self.norm(b.measurementScope) { return "meaning" }
    let needs = (rules.ops[a.op]?.needsAmount ?? false) && ea != "same_as_before"
    let ha = Self.hasAmount(a), hb = Self.hasAmount(b)
    if !ha || !hb { return needs || ha != hb ? "incomplete" : nil }
    if a.nm == b.nm { return nil }
    return a.amount == b.amount && a.unit != b.unit ? "unit" : "amount"
  }

  /// Every key of the lines, first line wins, in insertion order like a JavaScript Map.
  func keyMap(_ lines: [Line]) -> (keys: [String], map: [String: Line]) {
    var keys: [String] = []
    var map: [String: Line] = [:]
    for l in lines {
      for k in state.keysOf(part: l.part, side: l.side, op: l.op, basis: l.basis, basisResolved: l.basisResolved) where map[k] == nil {
        keys.append(k)
        map[k] = l
      }
    }
    return (keys, map)
  }

  /// A finished key and a change key at the same place: the basis is opposite.
  func partner(_ key: String, _ other: [String], _ used: Set<String>) -> String? {
    let p = StateEngine.parseKey(key)
    let measured = ["LENGTH", "WIDTH", "TAPER"]
    for k in other where !used.contains(k) {
      let o = StateEngine.parseKey(k)
      if o.part != p.part || o.side != p.side { continue }
      if (p.tail == "finished" && measured.contains(o.tail)) || (o.tail == "finished" && measured.contains(p.tail)) { return k }
    }
    return nil
  }

  public func compareReadings(_ a: [Line], _ b: [Line]?, newId: () -> String) -> CompareResult {
    guard let b else { return CompareResult(status: "failed", diffs: []) }
    let A = keyMap(a.filter(Self.live)), B = keyMap(b.filter(Self.live))
    var out: [ReadingDiff] = []
    var seen = Set<String>()
    var usedB = Set<String>()
    func push(_ kind: String, _ key: String, _ la: Line?, _ lb: Line?) {
      let sig = "\(kind)|\(la?.id ?? "")|\(lb?.id ?? "")"
      if seen.contains(sig) { return }
      seen.insert(sig)
      out.append(ReadingDiff(id: newId(), kind: kind, key: key, quote: (lb ?? la)!.quote ?? "", aLineId: la?.id, bLineId: lb?.id,
                             candidate: lb, kept: false))
    }
    for k in A.keys {
      let la = A.map[k]!
      if let lb = B.map[k] {
        usedB.insert(k)
        if let kind = classify(la, lb) { push(kind, k, la, lb) }
        continue
      }
      if let p = partner(k, B.keys, usedB) {
        usedB.insert(p)
        push("meaning", k, la, B.map[p]!)
      } else {
        push("missing", k, la, nil)
      }
    }
    for k in B.keys where !usedB.contains(k) {
      usedB.insert(k)
      push("extra", k, nil, B.map[k]!)
    }
    return CompareResult(status: out.isEmpty ? "agreed" : "differs", diffs: out)
  }

  /// "Keep mine" on one difference. Returns new values; the input is not changed.
  public static func keepDiff(_ diffs: [ReadingDiff], _ id: String) -> [ReadingDiff] {
    diffs.map { d in var d = d; if d.id == id { d.kept = true }; return d }
  }

  /// The overall kept value is derived from every difference.
  public static func allKept(_ diffs: [ReadingDiff]) -> Bool { diffs.allSatisfy(\.kept) }
}
