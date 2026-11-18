import ChalkLogic
import Foundation
import Testing

/// C6 price list import (spec 5f), the same cases as shared/logic/priceList.test.ts.
@Suite struct PriceListTests {
  static let block = """
  ALTERATIONS 2026
  Hem trousers ........ $15
  Dress hem 30.00
  Take in waist (any garment) 20 / rush 30
  Open Mon to Fri 9 to 5
  """

  func ids() -> () -> String {
    var n = 0
    return { n += 1; return "01JD\(String(format: "%022d", n))" }
  }

  func w(_ label: String, _ garment: String, _ part: String, _ op: String, _ price: Double, _ quote: String) -> WirePrice {
    WirePrice(label: label, garment: garment, part: part, op: op, price: price, quote: quote)
  }

  @Test func cutsAtLineEndsIntoBlocksOfAtMost4000() {
    let text = (0..<300).map { "Service number \($0) costs \($0 + 1)" }.joined(separator: "\n")
    let blocks = PriceList.blocks(text)
    #expect(blocks.count > 1)
    #expect(blocks.allSatisfy { $0.count <= 4000 })
    #expect(blocks.joined(separator: "\n") == text)
  }

  @Test func readsMoneyNumbersWithoutSignsOrThousandsMarks() {
    #expect(PriceList.numbers(in: "Coat lining $1,250.50 or 300") == [1250.5, 300])
  }

  @Test func keepsGroundedRowsAndDropsTheRest() {
    let r = PriceList.check([
      w("Hem trousers", "trousers", "leg_hem", "shorten", 15, "Hem trousers ........ $15"),
      w("Dress hem", "dress", "hem", "shorten", 30, "dress hem 30.00"),
      w("Zip", "any", "any", "replace", 12, "Replace zip 12"),
      w("Wrong price", "dress", "hem", "shorten", 99, "Dress hem 30.00"),
    ], block: Self.block, digits: 2, newId: ids())
    #expect(r.rows.map { "\($0.label) \($0.priceMinor)" } == ["Hem trousers 1500", "Dress hem 3000"])
    #expect(r.dropped == 2)
  }

  @Test func twoNumbersGetCheckAndTheSameJobAtTwoPricesGetsTwoPrices() {
    let q = "Take in waist (any garment) 20 / rush 30"
    let r = PriceList.check([w("Take in waist", "any", "waist", "take_in", 20, q), w("Take in waist rush", "any", "waist", "take_in", 30, q)],
                            block: Self.block, digits: 2, newId: ids())
    #expect(r.rows.count == 2)
    #expect(r.rows.allSatisfy { $0.pins.contains(.check) && $0.pins.contains(.twoPrices) })
  }

  @Test func cutsALongLabelAtAWordEndAndAnEmptyLabelTakesTheQuote() {
    let r = PriceList.check([
      w("A very long label that goes on and on past the sixty character limit for sure", "any", "any", "other", 15, "Hem trousers ........ $15"),
      w("  ", "dress", "hem", "shorten", 30, "Dress hem 30.00"),
    ], block: Self.block, digits: 2, newId: ids())
    #expect(r.rows[0].label.count <= 60)
    #expect(!r.rows[0].label.hasSuffix(" "))
    #expect("A very long label that goes on and on past the sixty character limit".hasPrefix(r.rows[0].label))
    #expect(r.rows[1].label == "Dress hem 30.00")
  }

  @Test func aZeroDigitCurrencyHasNoMinorDigits() {
    let r = PriceList.check([w("Hem", "trousers", "leg_hem", "shorten", 1500, "Hem 1500")], block: "Hem 1500", digits: 0, newId: ids())
    #expect(r.rows[0].priceMinor == 1500)
  }
}
