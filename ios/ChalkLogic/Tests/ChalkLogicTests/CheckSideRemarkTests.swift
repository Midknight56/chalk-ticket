import ChalkLogic
import Foundation
import Testing

/// A part with no side (a waist) drops the side word from the line; the tailor's own words go into the line's remark, so
/// the ticket reads "Take in the waist by 2 cm. (both sides)". Same cases as shared/logic/checkSideRemark.test.ts and
/// CheckSideRemarkTest.kt.
struct CheckSideRemarkTests {
  let checker = Checker(rules)
  let sentences = Sentences(rules)

  func read(_ note: String, part: String, op: String, garment: String = "trousers") -> Line {
    var n = 0
    let r = checker.checkRead(
      answer: [WireLine(part: part, op: op, side: "none", amount: 2, unit: "cm", basis: "unstated", quote: note)],
      chunk: (note, 0), note: note, clauses: [Clause(id: "c0", start: 0, end: (note as NSString).length)],
      garment: garment, origin: "device", newId: { n += 1; return String(format: "%026d", n) })
    #expect(r.lines.count == 1)
    return r.lines[0]
  }

  @Test func keepsBothSidesOnAWaistLine() {
    let l = read("take in the waist both sides 2 cm", part: "waist", op: "take_in")
    #expect(l.side == .none)
    #expect(l.remark == "both sides")
  }

  @Test func keepsThemAsTheTailorWroteThem() {
    #expect(read("Take in waist 2 cm, Left and Right", part: "waist", op: "take_in").remark == "Left and Right")
  }

  @Test func addsNoRemarkWhenTheNoteNamesNoSide() {
    #expect(read("take in the waist 2 cm", part: "waist", op: "take_in").remark == nil)
  }

  @Test func addsNoRemarkToAPartThatHasASide() {
    let l = read("shorten left leg 2 cm", part: "leg_hem", op: "shorten")
    #expect(l.side == .left)
    #expect(l.remark == nil)
  }

  @Test func theTicketLineReadsExactly() {
    let l = read("take in the waist both sides 2 cm", part: "waist", op: "take_in")
    #expect(sentences.sentence(part: l.part, side: l.side, op: l.op, kind: .change, nm: 20_000_000, unit: "cm", remark: l.remark)
      == "Take in the waist by 2 cm. (both sides)")
  }
}
