import ChalkLogic
import Testing

struct PhoneBankChecksTests {
  private func checked(_ note: String, _ garment: String, _ answer: [WireLine]) -> [Line] {
    let clauses = Chunker(rules).splitClauses(note).enumerated().map { index, span in
      Clause(id: "c\(index)", start: span.start, end: span.end)
    }
    return Checker(rules).checkRead(
      answer: answer, chunk: (note, 0), note: note, clauses: clauses, garment: garment,
      origin: "device", newId: { "line" }
    ).lines
  }

  @Test func damageReportDoesNotAddARepair() {
    // fresh-note-02
    let lines = checked("Pickup 27/04 (no yr). Zip jammed; replace zip, please.", "coat", [
      WireLine(part: "zipper", op: "repair", side: "none", unit: "none", basis: "unstated", quote: "Zip jammed;"),
      WireLine(part: "zipper", op: "replace", side: "none", unit: "none", basis: "total", quote: "replace zip, please."),
    ])
    #expect(lines.map(\.op) == ["replace"])
  }

  @Test func negatedWorkDoesNotAddALine() {
    // fresh-note-09
    let lines = checked("5 Nov, try-on only. Please don't take in anything yet.", "skirt", [
      WireLine(part: "waist", op: "take_in", side: "none", unit: "none", basis: "unstated",
               quote: "Please don't take in anything yet."),
    ])
    #expect(lines.isEmpty)
  }

  @Test func keepingTheLeftSideLeavesOnlyRightSideWork() {
    // fresh-note-03
    let note = "Shouldr pad on right is torn / replace that pad; keep the left one."
    let lines = checked(note, "jacket", [
      WireLine(part: "shoulder", op: "replace", side: "right", unit: "none", basis: "total", quote: note),
    ])
    #expect(lines.map(\.side) == [.right])
  }

  @Test func smudgedAmountStaysBlank() throws {
    // fresh-note-05
    let lines = checked("ck slip: r¡ght sIeeve sh0rten 2.O cm? digit smudged.", "coat", [
      WireLine(part: "sleeve_hem", op: "shorten", side: "right", amount: 2, unit: "cm", basis: "finished",
               quote: "r¡ght sIeeve sh0rten 2.O cm?"),
    ])
    let line = try #require(lines.first)
    #expect(line.amount == nil)
    #expect(line.inputText == nil)
    #expect(line.nm == nil)
    #expect(line.unit == "none")
  }

  @Test func pickupRequestMakesNoLine() {
    let note = "Text [phone] when I can collect it"
    let lines = checked(note, "trousers", [
      WireLine(part: "other", op: "add", side: "none", unit: "cm", basis: "unstated", quote: note),
    ])
    #expect(lines.isEmpty)
  }

  @Test func barePartNameMakesNoLine() {
    // s3-note-one-word
    let lines = checked("Waistband", "jeans", [
      WireLine(part: "waist", op: "take_in", side: "none", amount: 10, unit: "cm", basis: "total", quote: "Waistband"),
    ])
    #expect(lines.isEmpty)
  }

  @Test(arguments: [
    ("Let out the waist: 1.8 cm total / 4.2 cm total", "Let out the waist: 1.8 cm total"),
    ("Let out waist 2 cm, 3 cm", "Let out waist 2 cm"),
  ])
  func twoTotalsLeaveAmountBlank(note: String, quote: String) throws {
    let lines = checked(note, "trousers", [
      WireLine(part: "waist", op: "let_out", side: "none", unit: "cm", basis: "unstated", quote: quote),
    ])
    let line = try #require(lines.first)
    #expect(line.amount == nil)
    #expect(line.inputText == nil)
    #expect(line.nm == nil)
    #expect(line.unit == "none")
  }

  @Test(arguments: [
    ("Waist in 2 cm, collect Friday", "waist", "take_in"),
    ("Pick up the sleeves 2 cm", "sleeve_hem", "shorten"),
    ("Phone pocket inside, left", "pocket", "add"),
    ("Call it 2 cm shorter", "leg_hem", "shorten"),
  ])
  func workBesideARequestStays(note: String, part: String, op: String) {
    let lines = checked(note, "trousers", [
      WireLine(part: part, op: op, side: "none", unit: "cm", basis: "unstated", quote: note),
    ])
    #expect(lines.count == 1)
  }

  @Test(arguments: ["Let out waist 2 cm, 3 buttons loose", "Let out waist 2 cm; 1 zip broken"])
  func countAfterASeparatorKeepsTheAmount(note: String) throws {
    let lines = checked(note, "trousers", [
      WireLine(part: "waist", op: "let_out", side: "none", unit: "cm", basis: "unstated", quote: "Let out waist 2 cm"),
    ])
    let line = try #require(lines.first)
    #expect(line.amount == 2)
  }
}
