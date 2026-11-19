import ChalkLogic
import Foundation
import Testing

/// The same checks as the web's read tests, for the parts that need no model.
struct ModelReadTests {
  let template = try! String(contentsOf: sharedURL.appending(path: "prompts/read.txt"), encoding: .utf8)

  @Test func promptHoldsGarmentEarlierLinesAndNoteAndKeepsADollarSign() {
    let p = ModelRead.prompt(template, garment: "trousers", earlier: ["leg_hem shorten left 2 cm"], text: "Hem $5 extra")
    #expect(p.contains("Garment: trousers"))
    #expect(p.contains("Do not repeat them:\nleg_hem shorten left 2 cm\nNote:"))
    #expect(p.contains("<<<\nHem $5 extra\n>>>"))
    #expect(ModelRead.prompt(template, garment: "skirt", earlier: [], text: "x").contains("Do not repeat them:\nnone\nNote:"))
  }

  /// shared/fixtures/earlier.json: the same cases web and Android run.
  @Test func earlierRowsMatchTheSharedFixture() {
    for c in cases("earlier.json", "cases") {
      let unit = c["unit"] as! String
      let lines = (c["lines"] as! [[String: Any]]).map { l in
        StateLine(part: l["part"] as! String, side: Side(rawValue: l["side"] as! String)!, op: l["op"] as! String, kind: .change,
                  nm: l["nm"] as? Int, unit: (l["unit"] as? String) ?? unit)
      }
      let rows = ModelRead.earlierRows(lines, chunk: c["chunk"] as! String, cap: c["cap"] as! Int, rules: rules)
      let got = rows.isEmpty ? "none" : rows.joined(separator: "\n")
      #expect(got == c["want"] as! String, "\(c["name"]!)")
    }
  }

  /// Spec line 1315 (CH-IOS-GAPS 18.11): one row per earlier line as `part op side amount unit`, at most 4 (small)
  /// or 12 (whole); first the lines whose part words are in the chunk, then the newest others.
  @Test func earlierLinesAreShortRowsCappedWithTheChunksPartsFirst() {
    func l(_ part: String, _ op: String, _ side: Side, nm: Int?) -> StateLine {
      StateLine(part: part, side: side, op: op, kind: .change, nm: nm, unit: nm == nil ? "none" : "cm")
    }
    let waist = l("waist", "take_in", .none, nm: 20_000_000)
    let others = (0..<13).map { l("button", "replace_\($0)", .none, nm: nil) }
    let state = [waist] + others
    #expect(ModelRead.earlierRows([waist], chunk: "", cap: 4, rules: rules) == ["waist take_in none 2 cm"])
    let small = ModelRead.earlierRows(state, chunk: "Take in the waist 1 cm.", cap: 4, rules: rules)
    #expect(small == ["waist take_in none 2 cm", "button replace_10 none", "button replace_11 none", "button replace_12 none"])
    #expect(ModelRead.earlierRows(state, chunk: "Shorten hem.", cap: 12, rules: rules).count == 12)
    #expect(ModelRead.earlierRows(state, chunk: "Shorten hem.", cap: 12, rules: rules).first == "button replace_1 none")
  }

  func draft() -> Fitting {
    var f = Fitting(id: "f1", seq: 1, status: "draft", lines: [])
    f.readBy = "none"
    f.dropped = []
    f.review = .init(noteDigest: "d", clauses: [
      ClauseReview(id: "c1", start: 0, end: 18, decision: "pending", lineIds: []),
      ClauseReview(id: "c2", start: 20, end: 41, decision: "pending", lineIds: []),
    ])
    return f
  }

  func line(_ id: String, clause: String) -> Line {
    var l = Line(id: id, part: "waist", op: "take_in", side: .none, unit: "cm", basis: "unstated", status: "proposed", origin: "cloud")
    l.sourceClauseIds = [clause]
    return l
  }

  @Test func mergeAddsLinesLinksClausesAndKeepsDropped() {
    let r = ReadResult(lines: [line("a", clause: "c2")], dropped: [Dropped(reason: "quote_not_in_note", quote: String(repeating: "q", count: 300))],
                       readBy: "cloud", models: ["m"])
    let f = ModelRead.merge(draft(), r, now: "2026-11-17T16:00:00.000Z")
    #expect(f.lines.map(\.id) == ["a"])
    #expect(f.review?.clauses.map(\.lineIds) == [[], ["a"]])
    #expect(f.dropped?.first?.quote.count == 280)
    #expect(f.readBy == "cloud")
    #expect(f.readAt == "2026-11-17T16:00:00.000Z")
  }

  @Test func aSecondReadByTheOtherSideIsMixedAndDroppedStopsAtForty() {
    var f = draft()
    f.readBy = "device"
    f.dropped = Array(repeating: Dropped(reason: "duplicate", quote: "x"), count: 39)
    let r = ReadResult(lines: [], dropped: [Dropped(reason: "bad_shape", quote: "y"), Dropped(reason: "bad_shape", quote: "z")],
                       readBy: "cloud", models: [])
    let out = ModelRead.merge(f, r, now: "t")
    #expect(out.readBy == "mixed")
    #expect(out.dropped?.count == 40)
    #expect(out.dropped?.last?.quote == "y")
    #expect(ModelRead.readBy(["device", "cloud"]) == "mixed")
    #expect(ModelRead.readBy(["device"]) == "device")
  }

  @Test func chainsStepDownAndTheSecondReaderSkipsTheFirstModel() {
    #expect(ModelRead.readChain(read: ["a"], stepDown: ["a", "b", "c"]) == ["a", "b", "c"])
    #expect(ModelRead.secondChain(read: ["a"], second: ["b"], stepDown: ["a", "b", "c"]) == ["b", "c"])
    #expect(ModelRead.secondChain(read: ["a"], second: ["a"], stepDown: ["a"]) == ["a"])
  }

  @Test func errorKeys() {
    #expect(ModelRead.errorKey("rate_limited") == "err.quota")
    #expect(ModelRead.errorKey("server_busy") == "err.quota")
    #expect(ModelRead.errorKey("offline") == "s6.waitingCloud")
    // Spec 5c: App Check refused asks for an update.
    #expect(ModelRead.errorKey("app_check") == "err.appCheck")
    // A failed read never shows as "Nothing was read": every other kind but quota and offline says the read failed.
    for kind in ["bad_output", "unauthenticated", "other", "declined", ""] {
      #expect(ModelRead.errorKey(kind) == "s6.readFailed", "\(kind)")
    }
  }

  /// 16.A1 step 12, web `useNewLines`: a new read replaces only the model's untouched proposals. Lines the tailor
  /// added, edited, confirmed or removed stay, and so do their clause marks; old dropped quotes give way to the new.
  @Test func useNewLinesReplacesOnlyUntouchedProposals() {
    var f = draft()
    var manual = line("manual", clause: "c1")
    manual.origin = "manual"
    var edited = line("edited", clause: "c1")
    edited.status = "edited"
    var removed = line("removed", clause: "c2")
    removed.status = "rejected"
    let untouched = line("untouched", clause: "c2")
    f.lines = [manual, edited, removed, untouched]
    f.review?.clauses[0].lineIds = ["manual", "edited"]
    f.review?.clauses[1].lineIds = ["removed", "untouched"]
    f.dropped = [Dropped(reason: "duplicate", quote: "old")]
    let r = ReadResult(lines: [line("new", clause: "c2")], dropped: [Dropped(reason: "bad_shape", quote: "new")], readBy: "cloud", models: [])
    let out = ModelRead.useNewLines(f, r, now: "t")
    #expect(out.lines.map(\.id) == ["manual", "edited", "removed", "new"])
    #expect(out.review?.clauses.map(\.lineIds) == [["manual", "edited"], ["removed", "new"]])
    #expect(out.dropped?.map(\.quote) == ["new"])
  }
}

/// 22.7 (spec 5c "Other failures", lines 1409 to 1414; web fail-words 4460112): each read failure says its own sentence.
struct FailWordsTests {
  @Test func eachFailureKindHasItsOwnWords() {
    #expect(ModelRead.errorKey("timeout") == "err.timeout")
    #expect(ModelRead.errorKey("device_busy") == "err.deviceBusy")
    #expect(ModelRead.errorKey("device_quota") == "err.deviceQuota")
    #expect(ModelRead.errorKey("device_missing") == "err.deviceMissing")
    #expect(ModelRead.errorKey("rate_limited") == "err.quota")
    #expect(ModelRead.errorKey("bad_output") == "s6.readFailed")
  }
}
