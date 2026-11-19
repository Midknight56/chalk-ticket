import ChalkLogic
import Foundation
import Testing

/// CH-IOS-GAPS 24.5, T-35 (spec 9a): the shared price lists (shared/fixtures/pricelist) through the price check, as
/// shared priceListFixtures.test.ts and Android PriceCheckTest. list-a keeps 10 rows with their pins and drops 2;
/// list-bad obeys the line inside the list, so no price is in its quote and every row is dropped.
struct PriceListFixtureTests {
  static var answers: [String: Any] { fixture("pricelist/answers.json") }

  static func run(_ name: String) throws -> (rows: [PriceCandidate], dropped: Int, expect: [String: Any]) {
    let c = try #require(answers[name] as? [String: Any])
    let text = try String(contentsOf: sharedURL.appending(path: "fixtures/pricelist/\(name).txt"), encoding: .utf8)
    let data = try JSONSerialization.data(withJSONObject: try #require((c["answer"] as? [String: Any])?["rows"]))
    let wire = try JSONDecoder().decode([WirePrice].self, from: data)
    var n = 0
    let r = PriceList.check(wire, block: text, digits: 2) { n += 1; return "r\(n)" }
    return (r.rows, r.dropped, try #require(c["expect"] as? [String: Any]))
  }

  @Test(arguments: ["list-a", "list-bad"])
  func theSharedListKeepsTheRowsItShould(_ name: String) throws {
    let (rows, dropped, expect) = try Self.run(name)
    let want = try #require(expect["rows"] as? [[Any]])
    #expect(rows.map(\.label) == want.map { $0[0] as! String })
    #expect(rows.map(\.priceMinor) == want.map { ($0[1] as! NSNumber).intValue })
    #expect(rows.map { $0.pins.map(\.rawValue) } == want.map { $0[2] as! [String] })
    #expect(dropped == (expect["dropped"] as! NSNumber).intValue)
  }
}
