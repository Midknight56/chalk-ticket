import ChalkLogic
import Foundation
import Testing

/// One tap on a pin answer: `shared/fixtures/answers.json`, the same cases the web and Android run.
struct AnswerTests {
  let answers = Answers(rules)

  @Test(arguments: cases("answers.json", "cases").map { $0["name"] as! String })
  func answerCase(_ name: String) throws {
    let c = cases("answers.json", "cases").first { $0["name"] as! String == name }!
    var raw = c["fitting"] as! [String: Any]
    let note = raw["noteText"] as! String
    let ns = note as NSString
    let clauses = Chunker(rules).splitClauses(note).enumerated().map { (id: "c\($0.offset)", start: $0.element.start, end: $0.element.end) }
    raw["lines"] = (raw["lines"] as! [[String: Any]]).map { r -> [String: Any] in
      var l = r
      let quote = r["quote"] as! String
      let start = r["quoteStart"] as? Int ?? ns.range(of: quote).location
      let end = r["quoteEnd"] as? Int ?? start + (quote as NSString).length
      l["quoteStart"] = start
      l["quoteEnd"] = end
      if l["sourceClauseIds"] == nil { l["sourceClauseIds"] = clauses.filter { $0.start < end && start < $0.end }.map(\.id) }
      if l["status"] == nil { l["status"] = "proposed" }
      if l["origin"] == nil { l["origin"] = "device" }
      return l
    }
    let fitting = decode(raw, as: Fitting.self)
    let pinRaw = c["pin"] as! [String: Any]
    let clauseId = (c["clauseText"] as? String).map { text in clauses.first { ns.substring(with: NSRange(location: $0.start, length: $0.end - $0.start)) == text }!.id }
    let pin = AnswerPin(rule: pinRaw["rule"] as! String, vars: pinRaw["vars"] as? [String: String] ?? [:],
                        lineId: pinRaw["lineId"] as? String, clauseId: clauseId)
    var n = 0
    let r = try answers.apply(fitting: fitting, pin: pin, answer: c["answer"] as! String, clauses: clauses) { n += 1; return "n\(n)" }
    let e = c["expect"] as! [String: Any]
    let ui = e["ui"] as? String
    #expect(r.ui == ui)
    if ui != nil { #expect(r.fitting == fitting) }
    for (id, want) in e["lines"] as! [String: [String: Any]] {
      let line = try #require(r.fitting.lines.first { $0.id == id }, "line \(id)")
      let got = try JSONSerialization.jsonObject(with: JSONEncoder().encode(line)) as! [String: Any]
      for (k, v) in want { #expect((got[k] as AnyObject?)?.isEqual(v) == true, "\(id).\(k): \(String(describing: got[k])) is not \(v)") }
    }
    if let want = e["remarks"] as? [String] { #expect(r.fitting.remarks == want) }
    if let want = e["asymOk"] as? [String] { #expect(r.fitting.asymOk == want) }
    if let want = e["removedKeys"] as? [String] { #expect(r.fitting.removedKeys == want) }
    if e["clauseDecision"] != nil { #expect(r.remarkClauseId == clauseId) }
    for (id, keys) in (c["absent"] ?? e["absent"]) as? [String: [String]] ?? [:] {
      let line = try #require(r.fitting.lines.first { $0.id == id })
      let got = try JSONSerialization.jsonObject(with: JSONEncoder().encode(line)) as! [String: Any]
      for k in keys { #expect(got[k] == nil, "\(id).\(k) should be gone") }
    }
  }

  @Test func anUnknownAnswerIsRefused() {
    let f = Fitting(id: "f", seq: 1, status: "draft", lines: [])
    #expect(throws: AnswerError.self) {
      try answers.apply(fitting: f, pin: AnswerPin(rule: "R3"), answer: "unit_mm", clauses: []) { "x" }
    }
  }

  @Test func asymYesTwiceStoresTheDigestOnce() throws {
    var f = Fitting(id: "f", seq: 1, status: "draft", lines: [])
    f.asymOk = ["d"]
    let r = try answers.apply(fitting: f, pin: AnswerPin(rule: "R10", vars: ["digest": "d"]), answer: "asym_yes", clauses: []) { "x" }
    #expect(r.fitting.asymOk == ["d"])
  }
}

/// The second reader compare: `shared/fixtures/compare.json`.
struct CompareTests {
  let comparer = Comparer(rules)
  func ids() -> () -> String { var n = 0; return { n += 1; return "d\(n)" } }
  func lines(_ v: Any?) -> [Line]? { (v is NSNull || v == nil) ? nil : decode(v!, as: [Line].self) }

  @Test(arguments: cases("compare.json", "cases").map { $0["name"] as! String })
  func compareCase(_ name: String) {
    let c = cases("compare.json", "cases").first { $0["name"] as! String == name }!
    let r = comparer.compareReadings(lines(c["a"])!, lines(c["b"]), newId: ids())
    #expect(r.status == c["status"] as! String)
    let want = (c["diffs"] as! [[String: Any]]).map { d in
      "\(d["kind"]!)|\(d["a"] as? String ?? "null")|\(d["b"] as? String ?? "null")|\(d["quote"]!)"
    }
    #expect(r.diffs.map { "\($0.kind)|\($0.aLineId ?? "null")|\($0.bLineId ?? "null")|\($0.quote)" } == want)
    #expect(r.diffs.allSatisfy { !$0.kept })
    #expect(Set(r.diffs.map(\.id)).count == r.diffs.count)
  }

  @Test func extraKeepsTheSuggestedLine() {
    let c = cases("compare.json", "cases").first { ($0["name"] as! String).hasPrefix("a key only in B") }!
    let r = comparer.compareReadings(lines(c["a"])!, lines(c["b"]), newId: ids())
    #expect(r.diffs[0].candidate?.id == "b2")
  }

  @Test func keptIsPerDifference() {
    let c = cases("compare.json", "cases").first { ($0["name"] as! String).hasPrefix("one side differs") }!
    var b = lines(c["b"])!
    var extra = b[0]
    extra.id = "b3"
    extra.part = "waist"
    extra.op = "take_in"
    extra.side = .none
    b.append(extra)
    let two = comparer.compareReadings(lines(c["a"])!, b, newId: ids())
    #expect(two.diffs.count == 2)
    let once = Comparer.keepDiff(two.diffs, two.diffs[0].id)
    #expect(!Comparer.allKept(once))
    #expect(Comparer.allKept(Comparer.keepDiff(once, two.diffs[1].id)))
    #expect(!two.diffs[0].kept)
  }
}

/// Approval checks: forks, cut choices (R14) and stale (R13).
struct ApproveTests {
  let state = StateEngine(rules)

  func line(side: Side = .both, op: String = "shorten", basis: String = "total", nm: Int = 20_000_000) -> Line {
    var l = Line(id: "l", part: "leg_hem", op: op, side: side, nm: nm, unit: "cm", basis: basis, status: "confirmed", origin: "device")
    l.amount = Double(nm) / 10_000_000
    return l
  }

  @Test func forks() {
    let one = Approval.findForks([Linked(id: "f1"), Linked(id: "f2", basedOn: "f1"), Linked(id: "f3", basedOn: "f2")])
    #expect(!one.forked)
    #expect(one.heads == ["f3"])
    let two = Approval.findForks([Linked(id: "f1"), Linked(id: "f2", basedOn: "f1"), Linked(id: "f3", basedOn: "f1"), Linked(id: "f4", basedOn: "f3")])
    #expect(two.forked)
    #expect(two.heads.sorted() == ["f2", "f4"])
    #expect(two.branches["f4"] == ["f4", "f3", "f1"])
    #expect(two.base == "f1")
    let roots = Approval.findForks([Linked(id: "a"), Linked(id: "b")])
    #expect(roots.forked)
    #expect(roots.base == nil)
    let merged = Approval.findForks([Linked(id: "f1"), Linked(id: "f2", basedOn: "f1"), Linked(id: "f3", basedOn: "f1"),
                                     Linked(id: "f5", basedOn: "f2", mergedFrom: ["f3"])])
    #expect(!merged.forked)
    #expect(merged.heads == ["f5"])
    #expect(!Approval.findForks([]).forked)
  }

  @Test func cutChoices() {
    #expect(Approval.cutsNeeded([line()], [], state: state) == ["leg_hem|left|LENGTH", "leg_hem|right|LENGTH"])
    let both = ["left", "right"].map { s in
      CutChoiceRecord(key: "leg_hem|\(s)|LENGTH", choice: "cut", nm: 20_000_000,
                      instructionDigest: Approval.cutDigest("leg_hem|\(s)|LENGTH", "shorten", 20_000_000))
    }
    #expect(Approval.cutsNeeded([line()], both, state: state).isEmpty)
    let old = [CutChoiceRecord(key: "leg_hem|left|LENGTH", choice: "cut", nm: 10_000_000,
                               instructionDigest: Approval.cutDigest("leg_hem|left|LENGTH", "shorten", 10_000_000))]
    #expect(Approval.cutsNeeded([line(side: .left)], old, state: state) == ["leg_hem|left|LENGTH"])
    #expect(Approval.cutsNeeded([line(op: "lengthen"), line(basis: "finished", nm: 700_000_000)], [], state: state).isEmpty)
    #expect(Approval.cutDigest("leg_hem|left|LENGTH", "shorten", 5) == Digest.sha256Hex("leg_hem|left|LENGTH|shorten|5"))
  }

  @Test func chooseCutReplacesTheOldChoiceForTheKey() {
    let key = "leg_hem|left|LENGTH"
    let old = [CutChoiceRecord(key: key, choice: "turn_up", nm: 10_000_000, instructionDigest: Approval.cutDigest(key, "shorten", 10_000_000))]
    let r = Approval.chooseCut(old, key: key, op: "shorten", nm: 20_000_000, choice: "cut")
    #expect(r == [CutChoiceRecord(key: key, choice: "cut", nm: 20_000_000, instructionDigest: Approval.cutDigest(key, "shorten", 20_000_000))])
  }

  @Test func stale() {
    #expect(Approval.isStale(1, [(1, "confirmed"), (2, "confirmed")]))
    #expect(!Approval.isStale(1, [(1, "confirmed"), (2, "draft")]))
    #expect(!Approval.isStale(0, [(1, "confirmed")]))
  }
}
