import ChalkLogic
import Foundation
import Testing

struct ChunkTests {
  let chunker = Chunker(rules)

  @Test func cases_() {
    for c in cases("chunk.json", "cases") {
      let note = Chunker.normalizeNote(c["note"] as! String)
      let ns = note as NSString
      let sentences = chunker.splitSentences(note)
      #expect(sentences.count == c["sentences"] as! Int, "\(c["name"]!)")
      #expect(chunker.smallChunks(note).count == c["smallChunks"] as! Int, "\(c["name"]!)")
      if let want = c["clauses"] as? [String] {
        let got = chunker.splitClauses(note).map { ns.substring(with: NSRange(location: $0.start, length: $0.end - $0.start)) }
        #expect(got == want, "\(c["name"]!)")
      }
      for s in sentences { #expect(ns.substring(with: NSRange(location: s.start, length: s.end - s.start)) == s.text) }
    }
  }

  @Test func twelveChunksAtATime() {
    let note = Chunker.normalizeNote((0..<25).map { "word\($0)" }.joined(separator: "\n"))
    #expect(chunker.smallChunks(note).count == 13)
  }

  @Test func wholeShape() {
    let note = Chunker.normalizeNote("Waist 2 cm. Hem 1 cm.")
    #expect(Chunker.wholeChunk(note) == [TextSpan(text: note, start: 0, end: (note as NSString).length)])
    #expect(Chunker.wholeChunk("").isEmpty)
  }

  @Test func normalizesToNFCAndLF() {
    #expect(Chunker.normalizeNote("Cafe\u{301}\r\nx") == "Caf\u{E9}\nx")
  }

  @Test func aDotBetweenDigitsNeverEndsASentence() {
    #expect(chunker.splitSentences("Hem 1. 5 cm").count == 1)
    #expect(chunker.splitSentences("Hem 1.5 Cm").count == 1)
  }
}

struct CheckTests {
  let checker = Checker(rules)
  let chunker = Chunker(rules)

  func ids() -> () -> String {
    var n = 0
    return { n += 1; return String(repeating: "0", count: 26 - String(n).count) + String(n) }
  }

  @Test func cases_() {
    checkCases(in: "check.json")
  }

  @Test func symbolSpacesKeepTheNoteSpan() {
    checkCases(in: "check-symbol-spaces.json")
  }

  private func checkCases(in file: String) {
    for c in cases(file, "cases") {
      let name = c["name"] as! String
      let note = Chunker.normalizeNote(c["note"] as! String)
      let clauses = chunker.splitClauses(note).enumerated().map { Clause(id: "c\($0.offset)", start: $0.element.start, end: $0.element.end) }
      let r = checker.checkRead(answer: decode(c["answer"]!, as: [WireLine].self), chunk: (note, 0), note: note, clauses: clauses,
                                garment: c["garment"] as! String, origin: "device", newId: ids())
      #expect(r.dropped.count == c["dropped"] as! Int, "\(name)")
      let expect = c["expect"] as! [[String: Any]]
      #expect(r.lines.count == expect.count, "\(name)")
      for (i, e) in expect.enumerated() where i < r.lines.count {
        let l = r.lines[i]
        let got = try! JSONSerialization.jsonObject(with: JSONEncoder().encode(l)) as! [String: Any]
        for (k, v) in e {
          switch k {
          case "places": #expect(r.places[l.id] == v as? Int, "\(name) places")
          case "sourceClauseIds": #expect((l.sourceClauseIds ?? []).count == v as? Int, "\(name) clauses")
          default:
            if v is NSNull { #expect(got[k] == nil, "\(name) \(k)") }
            else { #expect((got[k] as? NSObject) == (v as? NSObject), "\(name) \(k): \(String(describing: got[k])) vs \(v)") }
          }
        }
        #expect(l.status == "proposed")
        #expect(l.origin == "device")
      }
    }
  }

  /// The same quote twice takes the next unused place, so two equal clauses give two lines.
  @Test func aRepeatedQuoteTakesTheNextPlace() {
    let note = "Take in waist 2 cm. Take in waist 2 cm."
    let w = WireLine(part: "waist", op: "take_in", side: "none", amount: 2, unit: "cm", basis: "unstated", quote: "take in waist 2 cm")
    let r = checker.checkRead(answer: [w, w], chunk: (note, 0), note: note, clauses: [], garment: "trousers", origin: "device",
                              newId: ids())
    #expect(r.lines.map(\.quoteStart) == [0, 20])
    #expect(r.dropped.isEmpty)
  }

  @Test func storedQuoteIsTheNoteBetweenTheOffsets() {
    let note = "Shorten LEFT leg 1.5 cm"
    let r = checker.checkRead(
      answer: [WireLine(part: "leg_hem", op: "shorten", side: "left", amount: 1.5, unit: "cm", basis: "unstated",
                        quote: "shorten left leg 1.5 cm.")],
      chunk: (note, 0), note: note, clauses: [Clause(id: "c0", start: 0, end: (note as NSString).length)],
      garment: "trousers", origin: "cloud", newId: ids())
    let l = r.lines[0]
    #expect(l.quote == note)
    #expect(l.side == .left)
    #expect(l.nm == 15_000_000)
  }
}

struct PinsTests {
  let pins = Pins(rules)
  let chunker = Chunker(rules)

  /// The fixture builder of pins.test.ts: places each quote in the note and finds its clauses.
  func build(_ raw: [String: Any]) -> (Fitting, [PinClause]) {
    let note = raw["noteText"] as! String
    let ns = note as NSString
    let remarkClauses = raw["remarkClauses"] as? [String] ?? []
    let clauses = chunker.splitClauses(note).enumerated().map { i, k in
      PinClause(id: "c\(i)", start: k.start, end: k.end, decision: remarkClauses.contains(k.text) ? "remark" : "pending")
    }
    var lines: [[String: Any]] = []
    for var r in raw["lines"] as! [[String: Any]] {
      let quote = r["quote"] as! String
      let noPlace = r.removeValue(forKey: "noPlace") as? Bool ?? false
      let occurrence = r.removeValue(forKey: "occurrence") as? Int ?? 0
      var start = ns.range(of: quote, options: .literal).location
      for _ in 0..<occurrence {
        start = ns.range(of: quote, options: .literal, range: NSRange(location: start + 1, length: ns.length - start - 1)).location
      }
      if start == NSNotFound { start = -1 }
      let end = start + (quote as NSString).length
      var line: [String: Any] = ["status": "proposed", "origin": "device", "quoteStart": start, "quoteEnd": end,
                                 "sourceClauseIds": noPlace ? [] : clauses.filter { $0.start < end && start < $0.end }.map(\.id)]
      for (k, v) in r { line[k] = v }
      lines.append(line)
    }
    var f = raw
    f["lines"] = lines
    f["asymOk"] = (raw["asymOk"] as? [String] ?? []).map { $0.hasPrefix("@asym:") ? Digest.sha256Hex(String($0.dropFirst(6))) : $0 }
    f.removeValue(forKey: "remarkClauses")
    return (decode(f, as: Fitting.self), clauses)
  }

  func run(_ c: [String: Any]) -> (PinResult, Fitting, [PinClause]) {
    let earlier = (c["earlier"] as! [[String: Any]]).map { build($0).0 }
    let (fitting, clauses) = build(c["current"] as! [String: Any])
    let ticket = c["ticket"] as! [String: Any]
    let r = pins.pinsFor(fitting: fitting, earlier: earlier, clauses: clauses, garment: ticket["garment"] as! String,
                         allowances: decode(ticket["allowances"]!, as: [PinAllowance].self),
                         shopUnit: Unit(rawValue: c["shopUnit"] as! String)!)
    return (r, fitting, clauses)
  }

  @Test(arguments: cases("pins.json", "cases").map { $0["name"] as! String })
  func pinCase(_ name: String) {
    let c = cases("pins.json", "cases").first { $0["name"] as! String == name }!
    let (r, fitting, clauses) = run(c)
    let got = Dictionary(uniqueKeysWithValues: fitting.lines.map { ($0.id, (r.lines[$0.id] ?? []).map(\.rule)) })
    #expect(got == (c["expectDistinctWords"] ?? c["expect"]) as! [String: [String]])
    let note = (fitting.noteText ?? "") as NSString
    let boxed = clauses.filter { r.clauses[$0.id] != nil }.map { note.substring(with: NSRange(location: $0.start, length: $0.end - $0.start)) }
    #expect(boxed == c["boxed"] as! [String])
    for (lineId, vars) in c["vars"] as? [String: [String: String]] ?? [:] {
      let have = r.lines[lineId]?.first?.vars ?? [:]
      for (k, v) in vars { #expect(have[k] == v, "\(lineId).\(k)") }
    }
    for (lineId, answers) in c["answers"] as? [String: [String]] ?? [:] {
      #expect(r.lines[lineId]?.first?.answers == answers)
    }
  }

  /// R7 and R8 name the other line, so "Keep the first" can reject it.
  @Test func twoLinesAtOnePlaceNameTheOtherLine() {
    for prefix in ["R7:", "R8:"] {
      let c = cases("pins.json", "cases").first { ($0["name"] as! String).hasPrefix(prefix) }!
      let (r, _, _) = run(c)
      #expect(r.lines["b"]?.first?.vars["other"] == "a", "\(prefix)")
    }
  }

  /// A clause no line reads is boxed (R6).
  @Test func aClauseWithNoLineIsBoxed() {
    let note = "Shorten hem 2 cm. Replace zipper."
    var line = Line(id: "a", part: "hem", op: "shorten", side: .none, nm: 20_000_000, unit: "cm", basis: "unstated",
                    status: "proposed", origin: "device")
    line.amount = 2
    line.quote = "Shorten hem 2 cm"
    line.quoteStart = 0
    line.quoteEnd = 16
    line.sourceClauseIds = ["c0"]
    var f = Fitting(id: "f1", seq: 1, status: "draft", lines: [line])
    f.noteText = note
    let clauses = chunker.splitClauses(note).enumerated().map { PinClause(id: "c\($0.offset)", start: $0.element.start, end: $0.element.end) }
    let r = pins.pinsFor(fitting: f, earlier: [], clauses: clauses, garment: "trousers", allowances: [], shopUnit: .cm)
    #expect(r.clauses.keys.sorted() == ["c1"])
    #expect(!r.canConfirm)
  }

  @Test func countsRedPinsAndBlocksConfirm() {
    let c = cases("pins.json", "cases").first { ($0["name"] as! String).hasPrefix("R2 and R3") }!
    let (r, _, _) = run(c)
    #expect(r.red == 2)
    #expect(!r.canConfirm)
  }

  @Test func asymDigest() {
    #expect(Pins.asymDigest(part: "leg_hem", family: "LENGTH", left: -15_000_000, right: -20_000_000)
      == Digest.sha256Hex("leg_hem|LENGTH|-15000000|-20000000"))
  }
}

/// Decision D10, the cases of pins.test.ts: a negation word counts only in its own piece and for the part it names.
struct NegationPieceTests {
  let pins = Pins(rules)

  @Test func aPieceThatNamesAnotherPartDoesNotNegateTheLine() {
    #expect(!pins.negatedFor(quote: "sleeves up 1.5 both", part: "sleeve_hem", clauseLower: "sleeves up 1.5 both, keep buttons"))
    #expect(!pins.negatedFor(quote: "sleeves up 1.5 both", part: "sleeve_hem", clauseLower: "shorten sleeves 2 cm, do not touch the cuffs"))
    #expect(!pins.negatedFor(quote: "take in seat 1 cm", part: "seat", clauseLower: "take in seat 1 cm and keep the waistband"))
  }

  @Test func aPieceThatNamesThisPartOrNoPartOrTheQuoteStillNegates() {
    #expect(pins.negatedFor(quote: "sleeves up 1.5 both", part: "sleeve_hem", clauseLower: "sleeves up 1.5 both, keep the sleeves as they are"))
    #expect(pins.negatedFor(quote: "take in seat 1 cm", part: "seat", clauseLower: "take in seat 1 cm, but not yet"))
    #expect(pins.negatedFor(quote: "do not shorten the right sleeve", part: "sleeve_hem", clauseLower: "do not shorten the right sleeve"))
  }
}
