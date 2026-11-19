import ChalkLogic
import Foundation
import Testing

/// CH-IOS-GAPS 28.3, R-34 (spec C 16.A6): "2 legs 18", "from 18" and "18 to 25" are not preselected: the row gets the
/// Check price pin, so its Keep starts off. Fixture shared/fixtures/price-pick.json (web pricePick.test.ts, Android
/// PricePickTest).
struct PricePickTests {
  @Test func eachQuoteNeedsThePickWritten() {
    for c in cases("price-pick.json", "cases") {
      let quote = c["quote"] as! String
      #expect(PriceList.needsPricePick(quote) == (c["pick"] as! Bool), "\(quote)")
    }
  }

  @Test func eachRowGetsTheCheckPinWritten() throws {
    for c in cases("price-pick.json", "rows") {
      let data = try JSONSerialization.data(withJSONObject: c["row"]!)
      let wire = try JSONDecoder().decode(WirePrice.self, from: data)
      let r = PriceList.check([wire], block: c["block"] as! String, digits: 2) { "x" }
      try #require(r.rows.count == 1, "\(c["block"]!)")
      #expect(r.rows[0].pins.contains(.check) == (c["check"] as! Bool), "\(c["block"]!)")
    }
  }
}
