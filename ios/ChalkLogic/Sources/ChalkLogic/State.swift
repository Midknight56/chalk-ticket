import Foundation

// Port of shared/logic/types.ts and shared/logic/state.ts. Parts and ops stay strings: the
// lists live in shared/rules and grow there.

/// One line of a fitting. Optional fields are left out, never null.
public struct Line: Codable, Equatable, Sendable {
  public var id: String
  public var part: String
  public var op: String
  public var side: Side
  public var amount: Double?
  public var inputText: String?
  public var valueConfirmed: Bool?
  public var nm: Int?
  /// "cm", "in" or "none".
  public var unit: String
  /// total, additional, finished, same_as_before, unstated.
  public var basis: String
  public var basisResolved: String?
  public var quote: String?
  public var quoteStart: Int?
  public var quoteEnd: Int?
  public var remark: String?
  public var unitConfirmed: Bool?
  public var rangeConfirmed: Bool?
  public var partConfirmed: Bool?
  public var meaningConfirmed: Bool?
  public var allowanceNoticeOk: Bool?
  public var cancelTargets: [String]?
  public var extent: String?
  public var measurementScope: String?
  public var sourceClauseIds: [String]?
  /// proposed, confirmed, edited, rejected.
  public var status: String
  /// device, cloud, manual, or unknown (the backend did not report the side, R40).
  public var origin: String?

  public init(id: String, part: String, op: String, side: Side, nm: Int? = nil, unit: String, basis: String,
              status: String, origin: String? = "manual") {
    self.id = id
    self.part = part
    self.op = op
    self.side = side
    self.nm = nm
    self.unit = unit
    self.basis = basis
    self.status = status
    self.origin = origin
    // A line with no place in the note: an empty quote at -1, as the web writes it.
    quote = ""
    quoteStart = -1
    quoteEnd = -1
  }
}

public struct ClauseReview: Codable, Equatable, Sendable {
  public var id: String
  public var start: Int
  public var end: Int
  /// pending, work_shown, remark.
  public var decision: String
  public var lineIds: [String]

  public init(id: String, start: Int, end: Int, decision: String, lineIds: [String]) {
    self.id = id
    self.start = start
    self.end = end
    self.decision = decision
    self.lineIds = lineIds
  }
}

public struct Fitting: Codable, Equatable, Sendable {
  public struct Review: Codable, Equatable, Sendable {
    public var noteDigest: String
    public var clauses: [ClauseReview]

    public init(noteDigest: String, clauses: [ClauseReview]) {
      self.noteDigest = noteDigest
      self.clauses = clauses
    }
  }

  public struct SecondReader: Codable, Equatable, Sendable {
    public struct Diff: Codable, Equatable, Sendable {
      public var id: String
      /// extra, missing, meaning, incomplete, amount, unit.
      public var kind: String
      public var key: String
      public var text: String
      public var quote: String
      public var kept: Bool
      public var candidate: Line?
      public var confirmedLineId: String?

      public init(id: String, kind: String, key: String, text: String, quote: String, kept: Bool = false, candidate: Line? = nil,
                  confirmedLineId: String? = nil) {
        self.id = id
        self.kind = kind
        self.key = key
        self.text = text
        self.quote = quote
        self.kept = kept
        self.candidate = candidate
        self.confirmedLineId = confirmedLineId
      }
    }

    /// off, waiting, agreed, differs, failed.
    public var status: String
    public var model: String?
    public var at: String?
    public var kept: Bool?
    public var sameModel: Bool?
    public var diffs: [Diff]

    public init(status: String, diffs: [Diff] = []) {
      self.status = status
      self.diffs = diffs
    }
  }

  public var schemaVersion: Int?
  public var id: String
  public var seq: Int
  public var basedOn: String?
  public var mergedFrom: [String]?
  /// draft or confirmed.
  public var status: String
  public var noteText: String?
  /// device, cloud, mixed, manual, none.
  public var readBy: String?
  public var readAt: String?
  public var lines: [Line]
  public var remarks: [String]?
  public var dropped: [Dropped]?
  public var removedKeys: [String]?
  public var asymOk: [String]?
  public var secondReader: SecondReader?
  public var review: Review?
  /// web, android, ios.
  public var createdOn: String?
  public var confirmedAt: String?
  public var createdAt: String?
  public var updatedAt: String?

  public init(id: String, seq: Int, status: String, lines: [Line]) {
    self.id = id
    self.seq = seq
    self.status = status
    self.lines = lines
  }
}

public enum EntryKind: String, Codable, Sendable { case change, finished, job }

public struct Entry: Equatable, Sendable {
  public var key: String
  public var part: String
  public var side: Side
  public var family: String
  public var op: String
  public var kind: EntryKind
  public var signedNm: Int?
  public var inputAmount: Double?
  /// "cm", "in" or "none".
  public var inputUnit: String
  public var mixed = false
  public var sourceFittingId: String
  public var sourceLineId: String
  public var remark: String?
  public var extent: String?
  public var measurementScope: String?
}

public struct StateLine: Equatable, Sendable {
  public var part: String
  public var side: Side
  public var op: String
  public var kind: EntryKind
  public var nm: Int?
  public var unit: String
  public var text: String?
  public var approx: Bool?
  public var keys: [String]
  public var sourceLineIds: [String]
  public var remark: String?
  public var extent: String?
  public var measurementScope: String?

  public init(part: String, side: Side, op: String, kind: EntryKind, nm: Int? = nil, unit: String, text: String? = nil, approx: Bool? = nil,
              keys: [String] = [], sourceLineIds: [String] = [], remark: String? = nil, extent: String? = nil, measurementScope: String? = nil) {
    self.part = part
    self.side = side
    self.op = op
    self.kind = kind
    self.nm = nm
    self.unit = unit
    self.text = text
    self.approx = approx
    self.keys = keys
    self.sourceLineIds = sourceLineIds
    self.remark = remark
    self.extent = extent
    self.measurementScope = measurementScope
  }
}

public struct StateIssue: Equatable, Sendable {
  public var rule: String
  public var key: String
  public var lineId: String

  public init(rule: String, key: String, lineId: String) {
    self.rule = rule
    self.key = key
    self.lineId = lineId
  }
}

/// A map that keeps insertion order, like a JavaScript `Map`: setting an old key keeps its place.
public struct EntryMap: Sendable, Equatable {
  public private(set) var keys: [String] = []
  private var store: [String: Entry] = [:]

  public init() {}

  public subscript(key: String) -> Entry? {
    get { store[key] }
    set {
      if let newValue {
        if store[key] == nil { keys.append(key) }
        store[key] = newValue
      } else if store.removeValue(forKey: key) != nil {
        keys.removeAll { $0 == key }
      }
    }
  }

  public var values: [Entry] { keys.compactMap { store[$0] } }
  public var count: Int { keys.count }
}

public struct ComputedState: Sendable {
  public var entries: EntryMap
  public var lines: [StateLine]
  public var issues: [StateIssue]
}

public struct StateEngine: Sendable {
  let rules: Rules

  public init(_ rules: Rules) { self.rules = rules }

  public func familyOf(_ op: String) -> String { rules.ops[op]?.family ?? "NONE" }
  public func signOf(_ op: String) -> Int { rules.ops[op]?.sign ?? 0 }
  public func sidedOf(_ part: String) -> String { rules.parts[part]?.sided ?? "may" }
  public static func isMeasured(_ family: String) -> Bool { ["LENGTH", "WIDTH", "TAPER"].contains(family) }

  /// The key sides a line stands for: `both` is left and right on a part that can have a side.
  public func sidesOf(_ part: String, _ side: Side) -> [Side] {
    if side == .both { return sidedOf(part) == "never" ? [.none] : [.left, .right] }
    if sidedOf(part) == "never" { return [.none] }
    return [side]
  }

  public static func effectiveBasis(_ basis: String, _ resolved: String?) -> String {
    let b = resolved ?? basis
    return b == "unstated" ? "total" : b
  }

  /// The keys of a line: part|side|family, part|side|op (JOB) or part|side|finished.
  public func keysOf(part: String, side: Side, op: String, basis: String, basisResolved: String? = nil) -> [String] {
    let fam = familyOf(op)
    if fam == "NONE" { return [] }
    let tail = Self.effectiveBasis(basis, basisResolved) == "finished" ? "finished" : fam == "JOB" ? op : fam
    return sidesOf(part, side).map { "\(part)|\($0.rawValue)|\(tail)" }
  }

  public static func parseKey(_ key: String) -> (part: String, side: Side, tail: String) {
    let p = key.split(separator: "|", omittingEmptySubsequences: false).map(String.init)
    return (p[0], Side(rawValue: p[1]) ?? .none, p[2])
  }

  public static func isLive(_ l: Line) -> Bool { l.status == "confirmed" || l.status == "edited" }

  /// Applies one fitting's lines to `entries` (used for Before and After by the pins).
  public func applyFitting(_ entries: inout EntryMap, _ f: Fitting, shopUnit: Unit, issues: inout [StateIssue],
                           lineFilter: (Line) -> Bool = StateEngine.isLive) {
    for k in f.removedKeys ?? [] { entries[k] = nil }
    for l in f.lines {
      if !lineFilter(l) || l.op == "cancel" { continue }
      let fam = familyOf(l.op)
      let basis = Self.effectiveBasis(l.basis, l.basisResolved)
      if basis == "same_as_before" { continue }
      let unit = l.unit
      for key in keysOf(part: l.part, side: l.side, op: l.op, basis: l.basis, basisResolved: l.basisResolved) {
        let side = Self.parseKey(key).side
        var base = Entry(key: key, part: l.part, side: side, family: fam, op: l.op, kind: .change, inputUnit: unit,
                         sourceFittingId: f.id, sourceLineId: l.id, remark: l.remark, extent: l.extent,
                         measurementScope: l.measurementScope)
        if basis == "finished" {
          guard let nm = l.nm else { continue }
          base.kind = .finished
          base.signedNm = nm
          base.inputAmount = l.amount
          entries[key] = base
          continue
        }
        if fam == "JOB" {
          base.kind = .job
          if let nm = l.nm {
            base.signedNm = nm
            base.inputAmount = l.amount
          }
          entries[key] = base
          continue
        }
        guard let nm = l.nm, unit != "none" else { continue }
        let delta = signOf(l.op) * nm
        if basis == "additional", let old = entries[key], let oldNm = old.signedNm {
          let sum = oldNm + delta
          let sameUnit = old.inputUnit == unit && !old.mixed
          base.signedNm = sum
          base.inputUnit = sameUnit ? unit : shopUnit.rawValue
          base.mixed = !sameUnit
          base.op = Self.opFor(fam, sum)
          entries[key] = base
        } else {
          base.signedNm = delta
          base.inputAmount = l.amount
          entries[key] = base
        }
        if abs(entries[key]!.signedNm!) > rules.limits.maxNm {
          issues.append(StateIssue(rule: "R26", key: key, lineId: l.id))
        }
      }
    }
    for e in entries.values where e.kind == .change && e.signedNm == 0 { entries[e.key] = nil }
  }

  static func opFor(_ fam: String, _ signed: Int) -> String {
    if fam == "LENGTH" { return signed < 0 ? "shorten" : "lengthen" }
    if fam == "WIDTH" { return signed < 0 ? "take_in" : "let_out" }
    return "taper"
  }

  /// The entries after the confirmed fittings up to `uptoSeq` (all when nil).
  public func entriesAfter(_ fittings: [Fitting], shopUnit: Unit, uptoSeq: Int? = nil, issues: inout [StateIssue]) -> EntryMap {
    var entries = EntryMap()
    let list = fittings.filter { $0.status == "confirmed" && (uptoSeq == nil || $0.seq <= uptoSeq!) }
      .enumerated().sorted { ($0.element.seq, $0.offset) < ($1.element.seq, $1.offset) }.map(\.element)
    for f in list { applyFitting(&entries, f, shopUnit: shopUnit, issues: &issues) }
    return entries
  }

  static let sideOrder: [Side] = [.left, .right, .both, .none]
  static let kindOrder = ["LENGTH", "WIDTH", "TAPER", "finished", "JOB"]

  public func linesOf(_ entries: EntryMap) -> [StateLine] {
    let raw: [StateLine] = entries.values.map { e in
      var line = StateLine(part: e.part, side: e.side, op: e.kind == .change ? Self.opFor(e.family, e.signedNm!) : e.op,
                           kind: e.kind, unit: e.inputUnit, keys: [e.key], sourceLineIds: [e.sourceLineId],
                           remark: e.remark, extent: e.extent, measurementScope: e.measurementScope)
      if let signed = e.signedNm, let unit = Unit(rawValue: e.inputUnit) {
        let nm = abs(signed)
        let shown = Units.showNm(nm, unit)
        line.nm = nm
        line.text = shown.text
        line.approx = shown.approx
      }
      return line
    }
    var out: [StateLine] = []
    var used = Set<Int>()
    for (i, l) in raw.enumerated() {
      if used.contains(i) { continue }
      if l.side == .left {
        let twin = raw.indices.first { j in
          let r = raw[j]
          return !used.contains(j) && r.side == .right && r.part == l.part && r.kind == l.kind && r.op == l.op
            && r.nm == l.nm && r.unit == l.unit && r.remark == l.remark && r.extent == l.extent
            && r.measurementScope == l.measurementScope && kindKey(r) == kindKey(l)
        }
        if let j = twin {
          used.insert(j)
          used.insert(i)
          var both = l
          both.side = .both
          both.keys = l.keys + raw[j].keys
          both.sourceLineIds = l.sourceLineIds + raw[j].sourceLineIds
          out.append(both)
          continue
        }
      }
      used.insert(i)
      out.append(l)
    }
    let partIdx = { (p: String) in rules.enums.PARTS.firstIndex(of: p) ?? -1 }
    let sortKey = { (l: StateLine) in
      (partIdx(l.part), Self.sideOrder.firstIndex(of: l.side) ?? -1, Self.kindOrder.firstIndex(of: kindKey(l)) ?? -1)
    }
    return out.enumerated().sorted { a, b in
      let ka = sortKey(a.element)
      let kb = sortKey(b.element)
      return ka != kb ? ka < kb : a.offset < b.offset
    }.map(\.element)
  }

  func kindKey(_ l: StateLine) -> String {
    switch l.kind {
    case .finished: "finished"
    case .job: "JOB"
    case .change: familyOf(l.op)
    }
  }

  public func compute(_ fittings: [Fitting], shopUnit: Unit, uptoSeq: Int? = nil) -> ComputedState {
    var issues: [StateIssue] = []
    let entries = entriesAfter(fittings, shopUnit: shopUnit, uptoSeq: uptoSeq, issues: &issues)
    return ComputedState(entries: entries, lines: linesOf(entries), issues: issues)
  }
}
