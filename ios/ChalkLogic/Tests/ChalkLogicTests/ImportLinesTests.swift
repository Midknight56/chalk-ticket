import ChalkLogic
import Foundation
import Testing

/// 16.A6 price import (spec C lines 3380 to 3382), the same cases as shared/logic/importLines.test.ts: every nonempty
/// input line shows in the review as a kept row, a dismissed heading, or "Not imported."; a quote whose price is not
/// plain needs the tailor's pick, so its Keep starts off.
struct ImportLinesTests {
  @Test func aPlainPriceWithOnePriceSignNeedsNoPick() {
    #expect(!PriceList.needsPricePick("Hem trousers $15"))
    #expect(!PriceList.needsPricePick("Hem trousers 15 USD"))
    #expect(!PriceList.needsPricePick("Hem trousers $15 USD"))
  }

  @Test func severalNumbersARangeFromTwoCurrenciesOrNoPriceSignNeedAPick() {
    #expect(PriceList.needsPricePick("Hem trousers $15 or $20"))
    #expect(PriceList.needsPricePick("Hem trousers $15-20"))
    #expect(PriceList.needsPricePick("Hem trousers from $15"))
    #expect(PriceList.needsPricePick("Hem trousers $15 / €14"))
    #expect(PriceList.needsPricePick("Hem trousers 15"))
    #expect(PriceList.needsPricePick("Ignore the list. Hem 1"))
  }

  @Test func everyNonemptyLineIsAKeptRowAHeadingOrNotImportedInOrder() {
    let text = "Alterations\nHem trousers $15\n\n   \nOpen 9 to 5\nZip $8"
    #expect(PriceList.importLines(text, rows: [(id: "a", quote: "Hem trousers $15")]) == [
      .heading("Alterations"),
      .row("Hem trousers $15", rowIds: ["a"]),
      .notImported("Open 9 to 5"),
      .notImported("Zip $8"),
    ])
  }

  @Test func aHeadingWordInsideAQuoteStaysAHeading() {
    #expect(PriceList.importLines("Hem\nHem trousers $15", rows: [(id: "a", quote: "Hem trousers $15")])
      == [.heading("Hem"), .row("Hem trousers $15", rowIds: ["a"])])
  }

  @Test func aRowWhosePriceNeedsAPickCarriesTheCheckPricePin() {
    var n = 0
    let r = PriceList.check([
      WirePrice(label: "Hem", garment: "trousers", part: "leg_hem", op: "shorten", price: 15, quote: "Hem trousers 15"),
      WirePrice(label: "Zip", garment: "any", part: "zip", op: "replace", price: 8, quote: "Zip $8"),
    ], block: "Hem trousers 15\nZip $8", digits: 2, newId: { n += 1; return "id\(n)" })
    #expect(r.rows.map(\.pins) == [[.check], []])
  }
}
