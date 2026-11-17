import ChalkLogic
import Foundation
import Testing

struct PriceTests {
  let fx = fixture("prices.json")
  var rows: [PriceRow] { decode(fx["rows"]!, as: [PriceRow].self) }

  @Test func halfUp() {
    for c in fx["halfUp"] as! [[String: Any]] {
      #expect(Price.halfUp(c["x"] as! Int, (c["pct"] as! NSNumber).doubleValue) == c["expect"] as! Int, "\(c)")
    }
  }

  @Test func totals() {
    for c in fx["totals"] as! [[String: Any]] {
      let t = Price.totals(c["subtotal"] as! Int, rush: c["rush"] as! Bool, rushPct: (c["rushPct"] as! NSNumber).doubleValue,
                           taxPct: (c["taxPct"] as! NSNumber).doubleValue, limits: rules.limits)
      let e = c["expect"] as! [String: Int]
      let got: [Int] = [t.subtotalMinor, t.rushMinor, t.taxMinor, t.totalMinor]
      let want: [Int] = [e["subtotalMinor"]!, e["rushMinor"]!, e["taxMinor"]!, e["totalMinor"]!]
      #expect(got == want)
      #expect(t.capOk)
    }
  }

  @Test func match() {
    for c in fx["match"] as! [[String: Any]] {
      let m = Price.matchRow(rows, garment: c["garment"] as! String, part: c["part"] as! String, op: c["op"] as! String)
      switch m {
      case .row(let r):
        let want = c["expect"] as? String
        #expect(r.id == want, "\(c)")
      case .none: #expect(c["expect"] is NSNull, "\(c)")
      case .choose: Issue.record("asked to choose: \(c)")
      }
    }
  }

  @Test func choose() {
    for c in fx["choose"] as! [[String: Any]] {
      let m = Price.matchRow(decode(c["rows"]!, as: [PriceRow].self), garment: c["garment"] as! String,
                             part: c["part"] as! String, op: c["op"] as! String)
      guard case .choose(let top) = m else { Issue.record("no choice: \(m)"); continue }
      let want = c["expect"] as! [String]
      #expect(top.map(\.id) == want)
    }
  }

  @Test func linePrice() {
    for c in fx["linePrice"] as! [[String: Any]] {
      #expect(Price.linePrice(side: Side(rawValue: c["side"] as! String)!, priceMinor: c["priceMinor"] as! Int,
                              chargeScope: c["chargeScope"] as! String) == c["expect"] as! Int, "\(c)")
    }
  }

  @Test func digits() {
    for c in fx["digits"] as! [[String: Any]] {
      #expect(Price.currencyDigits(c["currency"] as! String) == c["expect"] as! Int, "\(c)")
    }
  }

  @Test func capCatchesAHugeTotal() {
    #expect(!Price.totals(2_000_000_000, rush: false, rushPct: 0, taxPct: 0, limits: rules.limits).capOk)
  }
}
