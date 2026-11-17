import Foundation

// Port of shared/logic/approve.ts: R13 (stale), R14 (cut or turn up) and the fork check. Parent links decide
// order. A device clock never picks the winning instruction.

public struct Linked: Equatable, Sendable {
  public var id: String
  public var basedOn: String?
  public var mergedFrom: [String]?
  public init(id: String, basedOn: String? = nil, mergedFrom: [String]? = nil) {
    self.id = id
    self.basedOn = basedOn
    self.mergedFrom = mergedFrom
  }
}

public struct ForkResult: Equatable, Sendable {
  public var forked: Bool
  /// Records no other record builds on or merged. One head = one chain.
  public var heads: [String]
  /// For each head: its chain from the head back to the first record.
  public var branches: [String: [String]]
  /// The newest record every branch shares, or nil when the branches share none.
  public var base: String?
}

public struct CutChoiceRecord: Codable, Equatable, Sendable {
  public var key: String
  /// cut or turn_up.
  public var choice: String
  public var nm: Int
  public var instructionDigest: String
  public init(key: String, choice: String, nm: Int, instructionDigest: String) {
    self.key = key
    self.choice = choice
    self.nm = nm
    self.instructionDigest = instructionDigest
  }
}

public enum Approval {
  public static func findForks(_ records: [Linked]) -> ForkResult {
    let byId = Dictionary(records.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
    var used = Set<String>()
    for r in records {
      if let b = r.basedOn { used.insert(b) }
      for m in r.mergedFrom ?? [] { used.insert(m) }
    }
    let heads = records.filter { !used.contains($0.id) }.map(\.id)
    var branches: [String: [String]] = [:]
    for h in heads {
      var chain: [String] = []
      var seen = Set<String>()
      var at = byId[h]
      while let a = at, !seen.contains(a.id) {
        seen.insert(a.id)
        chain.append(a.id)
        at = a.basedOn.flatMap { byId[$0] }
      }
      branches[h] = chain
    }
    var base: String?
    if heads.count > 1 {
      let chains = heads.map { branches[$0]! }
      base = chains[0].first { id in chains.dropFirst().allSatisfy { $0.contains(id) } }
    }
    return ForkResult(forked: heads.count > 1, heads: heads, branches: branches, base: base)
  }

  /// The instruction a cut choice was made for. A new amount needs a new choice.
  public static func cutDigest(_ key: String, _ op: String, _ nm: Int) -> String { Digest.sha256Hex("\(key)|\(op)|\(nm)") }

  /// R14: the keys of shorten state lines that still need "Cut" or "Turn up, keep cloth".
  public static func cutsNeeded(_ lines: [Line], _ choices: [CutChoiceRecord], state: StateEngine) -> [String] {
    var out: [String] = []
    for l in lines {
      guard l.op == "shorten", StateEngine.effectiveBasis(l.basis, l.basisResolved) != "finished", let nm = l.nm else { continue }
      for k in state.keysOf(part: l.part, side: l.side, op: l.op, basis: l.basis, basisResolved: l.basisResolved) {
        let ok = choices.contains { $0.key == k && $0.nm == nm && $0.instructionDigest == cutDigest(k, l.op, nm) }
        if !ok { out.append(k) }
      }
    }
    return out
  }

  /// R14: "Cut" or "Turn up, keep cloth" for one key, tied to the exact instruction.
  public static func chooseCut(_ choices: [CutChoiceRecord], key: String, op: String, nm: Int, choice: String) -> [CutChoiceRecord] {
    choices.filter { $0.key != key } + [CutChoiceRecord(key: key, choice: choice, nm: nm, instructionDigest: cutDigest(key, op, nm))]
  }

  /// R13: a fitting confirmed after the approved one makes the approval stale.
  public static func isStale(_ approvedFittingSeq: Int, _ fittings: [(seq: Int, status: String)]) -> Bool {
    approvedFittingSeq > 0 && fittings.contains { $0.status == "confirmed" && $0.seq > approvedFittingSeq }
  }
}
