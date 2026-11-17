import ChalkLogic
import Foundation
import Testing

func decode<T: Decodable>(_ value: Any, as: T.Type) -> T {
  try! JSONDecoder().decode(T.self, from: JSONSerialization.data(withJSONObject: value))
}

struct StateTests {
  let state = StateEngine(rules)

  @Test(arguments: cases("state.json", "cases").map { $0["name"] as! String })
  func stateCase(_ name: String) {
    let c = cases("state.json", "cases").first { $0["name"] as! String == name }!
    let fittings = decode(c["fittings"]!, as: [Fitting].self)
    let s = state.compute(fittings, shopUnit: Unit(rawValue: c["shopUnit"] as! String)!)
    let got: [[String: AnyHashable]] = s.lines.map { l in
      var o: [String: AnyHashable] = ["part": l.part, "side": l.side.rawValue, "op": l.op, "kind": l.kind.rawValue, "unit": l.unit]
      if let nm = l.nm { o["nm"] = nm; o["text"] = l.text }
      return o
    }
    let want = (c["expect"] as! [[String: Any]]).map { $0.mapValues { v -> AnyHashable in
      if let n = v as? NSNumber { return n.intValue }
      return v as! String
    } }
    #expect(got == want, "\(c["name"]!)")
  }

  @Test func stopsAtTheGivenSeq() {
    let c = cases("state.json", "cases")[0]
    let s = state.compute(decode(c["fittings"]!, as: [Fitting].self), shopUnit: .cm, uptoSeq: 1)
    #expect(s.lines[0].nm == 20_000_000)
  }

  @Test func keepsTheSourceLine() {
    let c = cases("state.json", "cases")[0]
    let s = state.compute(decode(c["fittings"]!, as: [Fitting].self), shopUnit: .cm)
    #expect(s.entries["waist|none|WIDTH"]?.sourceLineId == "b")
    #expect(s.entries["waist|none|WIDTH"]?.sourceFittingId == "f2")
  }

  @Test func flagsASumOver500InAndNeverClamps() {
    let f = Fitting(id: "f1", seq: 1, status: "confirmed", lines: [
      Line(id: "a", part: "hem", op: "shorten", side: .none, nm: 12_700_000_000, unit: "in", basis: "total", status: "confirmed"),
      Line(id: "b", part: "hem", op: "shorten", side: .none, nm: 25_400_000, unit: "in", basis: "additional", status: "confirmed"),
    ])
    let s = state.compute([f], shopUnit: .in)
    #expect(s.issues == [StateIssue(rule: "R26", key: "hem|none|LENGTH", lineId: "b")])
    #expect(s.entries["hem|none|LENGTH"]?.signedNm == -12_725_400_000)
  }

  @Test func keysOfExpandsBothOnlyOnSidedParts() {
    #expect(state.keysOf(part: "leg_hem", side: .both, op: "shorten", basis: "total") == ["leg_hem|left|LENGTH", "leg_hem|right|LENGTH"])
    #expect(state.keysOf(part: "waist", side: .both, op: "take_in", basis: "total") == ["waist|none|WIDTH"])
    #expect(state.keysOf(part: "zipper", side: .none, op: "replace", basis: "unstated") == ["zipper|none|replace"])
    #expect(state.keysOf(part: "hem", side: .none, op: "shorten", basis: "finished") == ["hem|none|finished"])
  }
}
