import ChalkLogic
import Foundation
import Testing

struct CheckLegsTests {
  static var fixtureCases: [[String: Any]] { cases("check_legs.json", "cases") }

  @Test(arguments: fixtureCases.map { $0["name"] as! String })
  func eachSideTakesItsOwnPartOfTheNote(_ name: String) throws {
    let c = try #require(Self.fixtureCases.first { $0["name"] as? String == name })
    let note = Chunker.normalizeNote(c["note"] as! String)
    let clauses = Chunker(rules).splitClauses(note).enumerated().map { i, span in
      Clause(id: "c\(i)", start: span.start, end: span.end)
    }
    var nextId = 0
    let result = Checker(rules).checkRead(
      answer: decode(c["answer"]!, as: [WireLine].self), chunk: (note, 0), note: note, clauses: clauses,
      garment: "trousers", origin: "device"
    ) {
      nextId += 1
      let id = String(nextId)
      return String(repeating: "0", count: 26 - id.count) + id
    }

    let expected = c["expect"] as! [[String: Any]]
    #expect(result.dropped.count == c["dropped"] as! Int, "\(name)")
    try #require(result.lines.count == expected.count, "\(name)")

    var fitting = Fitting(id: "f1", seq: 1, status: "draft", lines: result.lines)
    fitting.noteText = note
    let pinClauses = clauses.map { PinClause(id: $0.id, start: $0.start, end: $0.end) }
    let pins = Pins(rules).pinsFor(fitting: fitting, earlier: [], clauses: pinClauses, garment: "trousers",
                                  allowances: [], shopUnit: .cm)
    for (index, (line, fields)) in zip(result.lines, expected).enumerated() {
      let start = try #require(line.quoteStart)
      let end = try #require(line.quoteEnd)
      let noteText = note as NSString
      try #require(start >= 0 && end >= start && end <= noteText.length)
      let written = noteText.substring(with: NSRange(location: start, length: end - start))
      #expect(line.quote == written, "\(name), line \(index)")

      var actual = try JSONSerialization.jsonObject(with: JSONEncoder().encode(line)) as! [String: Any]
      actual["amount"] = actual["amount"] ?? NSNull()
      actual["asked"] = pins.lines[line.id, default: []].contains { $0.rule == "R21" }
      for (key, value) in fields.sorted(by: { $0.key < $1.key }) {
        #expect((actual[key] as? NSObject) == (value as? NSObject), "\(name), line \(index), \(key)")
      }
    }
  }
}
