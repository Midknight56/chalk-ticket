import ChalkLogic
import Foundation
import Testing
@testable import Chalk_Ticket

/// Spec R27 (line 3274) and 16.A2 Taper (line 3293), as web taper.test.tsx: a taper line keeps `extent` (whole,
/// knee, or other text) and `measurementScope`; the pin chips read "Whole part", "From knee", "Other"; S7 saves the
/// stored values, keeps them on an edit, and only a taper line has them.
@MainActor
struct TaperTests {
  let app = AppModel(folder: FileManager.default.temporaryDirectory.appending(path: "chalk-taper-\(UUID().uuidString)"))

  @Test func g07ThePinChipsUseTheExtentWords() {
    let line = Line(id: "l", part: "leg_hem", op: "taper", side: .both, nm: nil, unit: "cm", basis: "unstated", status: "proposed", origin: "manual")
    let pin = Pin(rule: "R27")
    let words = ["extent:whole", "extent:knee", "extent:other"].map { PinAnswers.label($0, pin, line: line, rules: app.rules, units: app.units) }
    #expect(words == ["Whole part", "From knee", "Other"])
  }

  @Test func g34OtherTextAndTotalAreSavedAsTheStoredValues() {
    #expect(LineEditor.taperValues(op: "taper", choice: "other", other: " from mid thigh ", scope: "total_reduction")
      == TaperValues(extent: "from mid thigh", scope: "total_reduction"))
    #expect(LineEditor.taperValues(op: "taper", choice: "knee", other: "", scope: "each_side") == TaperValues(extent: "knee", scope: "each_side"))
  }

  @Test func anEditKeepsTheLinesOwnValues() {
    #expect(LineEditor.taperChoice("knee") == TaperChoice(choice: "knee", other: ""))
    #expect(LineEditor.taperChoice("whole") == TaperChoice(choice: "whole", other: ""))
    #expect(LineEditor.taperChoice("from mid thigh") == TaperChoice(choice: "other", other: "from mid thigh"))
    #expect(LineEditor.taperChoice(nil) == TaperChoice(choice: "", other: ""))
    let back = LineEditor.taperChoice("from mid thigh")
    #expect(LineEditor.taperValues(op: "taper", choice: back.choice, other: back.other, scope: "each_seam").extent == "from mid thigh")
  }

  @Test func onlyATaperLineHasThem() {
    #expect(LineEditor.taperValues(op: "shorten", choice: "knee", other: "", scope: "each_side") == TaperValues(extent: nil, scope: nil))
    #expect(LineEditor.taperValues(op: "taper", choice: "other", other: "  ", scope: "") == TaperValues(extent: nil, scope: nil))
  }
}
