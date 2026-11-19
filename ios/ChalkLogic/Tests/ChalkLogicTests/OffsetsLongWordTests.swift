import ChalkLogic
import Foundation
import Testing

/// R-26 (spec C 16.A17): a quote after an emoji, with combining accents, gets the same UTF-16 offsets as web and Android
/// (shared/fixtures/offsets.json; offsets.test.ts, OffsetsTest.kt). R-40: a word of 280+ characters with no spaces is
/// cut into pieces of 280 or less, never inside a character, and the forced pieces carry manualReview (longWord.test.ts,
/// LongWordTest.kt).
struct OffsetsLongWordTests {
  let checker = Checker(rules)
  let chunker = Chunker(rules)

  func join(_ note: String, _ spans: [TextSpan]) -> String {
    let n = note as NSString
    return spans.map { n.substring(with: NSRange(location: $0.start, length: $0.end - $0.start)) }.joined()
  }

  @Test func quoteOffsetsAfterEmojiAndCombiningAccents() {
    for c in cases("offsets.json", "cases") {
      let name = c["name"] as! String
      let note = Chunker.normalizeNote(c["note"] as! String)
      let clauses = chunker.splitClauses(note).enumerated().map { Clause(id: "c\($0.offset)", start: $0.element.start, end: $0.element.end) }
      var n = 0
      let r = checker.checkRead(answer: decode(c["answer"]!, as: [WireLine].self), chunk: (note, 0), note: note, clauses: clauses,
                                garment: c["garment"] as! String, origin: "device", newId: { n += 1; return String(format: "%026d", n) })
      #expect(r.dropped.count == c["dropped"] as! Int, "\(name)")
      let want = (c["expect"] as! [[String: Any]]).map { "\($0["quote"]!) \($0["quoteStart"]!) \($0["quoteEnd"]!)" }
      #expect(r.lines.map { "\($0.quote ?? "") \($0.quoteStart ?? -1) \($0.quoteEnd ?? -1)" } == want, "\(name)")
      for l in r.lines {
        // Compared as UTF-16 units: Swift's == treats NFC and NFD as the same text.
        let a = l.quoteStart ?? 0, b = l.quoteEnd ?? 0
        let shown = (note as NSString).substring(with: NSRange(location: a, length: b - a))
        #expect(Array(shown.utf16) == Array((l.quote ?? "").utf16), "\(name)")
      }
    }
  }

  @Test func aLongWordAdvancesKeepsAllTextAndEveryPieceFits() {
    let note = Chunker.normalizeNote(String(repeating: "a", count: 700))
    let s = chunker.splitSentences(note)
    #expect(join(note, s) == note)
    #expect(s.count == 3)
    #expect(s.allSatisfy { $0.end - $0.start <= 280 })
    #expect(join(note, chunker.smallChunks(note)) == note)
  }

  @Test func aLongWordIsNeverCutInsideAnEmoji() {
    let note = Chunker.normalizeNote(String(repeating: "a", count: 279) + "\u{1F9F5}" + String(repeating: "b", count: 300))
    let n = note as NSString
    for p in chunker.splitSentences(note) {
      let first = n.character(at: p.start), last = n.character(at: p.end - 1)
      #expect(!(0xDC00...0xDFFF).contains(first), "piece starts inside a character at \(p.start)")
      #expect(!(0xD800...0xDBFF).contains(last), "piece ends inside a character at \(p.end)")
    }
    #expect(join(note, chunker.splitSentences(note)) == note)
  }

  @Test func forcedPiecesAreMarkedForManualReviewAndANormalCutIsNot() {
    let forced = chunker.splitSentences(Chunker.normalizeNote(String(repeating: "a", count: 600)))
    #expect(forced.allSatisfy { $0.manualReview == true })
    let spaced = chunker.splitSentences(Chunker.normalizeNote((0..<80).map { "w\($0)" }.joined(separator: " ")))
    #expect(spaced.count > 1)
    #expect(!spaced.contains { $0.manualReview == true })
  }
}
