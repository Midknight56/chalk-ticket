import ChalkLogic
import Foundation
import Testing

/// T-01, T-02: the boundary values of spec 6b and 16.A5 in `shared/fixtures/units.json`.
@Suite struct UnitsTests {
  let units = Units(rules)

  @Test func nanometres() throws {
    for c in cases("units.json", "nm") {
      let text = c["text"] as! String
      let unit = Unit(rawValue: c["unit"] as! String)!
      guard case let .ok(value) = units.parseAmountField(text) else {
        Issue.record("\(text) did not parse")
        continue
      }
      let got = Units.nmOf(value, unit)
      #expect(got.nm == (c["nm"] as! NSNumber).intValue, "\(text) \(unit)")
      #expect(got.exact == ((c["exact"] as? Bool) ?? true), "\(text) exact")
    }
  }

  @Test func showing() {
    for c in cases("units.json", "show") {
      let got = Units.showNm((c["nm"] as! NSNumber).intValue, Unit(rawValue: c["unit"] as! String)!)
      #expect(got.text == c["text"] as! String, "\(c)")
      #expect(got.approx == c["approx"] as! Bool, "\(c)")
    }
  }

  @Test func findingNumbers() {
    for c in cases("units.json", "parseNumbers") {
      let text = c["text"] as! String
      let found = units.parseNumbers(text)
      let expect = c["expect"] as! [[String: Any]]
      #expect(found.map(\.value) == expect.map { ($0["value"] as! NSNumber).doubleValue }, "\(text)")
      #expect(found.map(\.ambiguous) == expect.map { $0["ambiguous"] as! Bool }, "\(text)")
    }
  }

  @Test func unitAfterANumber() {
    for c in cases("units.json", "unitAfter") {
      let text = c["text"] as! String
      let end = units.parseNumbers(text).first?.end ?? 0
      #expect(units.unitAfter(text, end)?.rawValue ?? "none" == c["unit"] as! String, "\(text)")
    }
  }

  @Test func sides() {
    for c in cases("units.json", "sideIn") {
      #expect(units.sideIn(c["text"] as! String).rawValue == c["side"] as! String, "\(c)")
    }
  }

  @Test func amountFields() {
    for c in cases("units.json", "field") {
      let text = c["text"] as! String
      switch units.parseAmountField(text) {
      case let .ok(v):
        #expect(c["ok"] as! Bool, "\(text) should fail")
        #expect(Double(v.num) / Double(v.den) == (c["value"] as? NSNumber)?.doubleValue, "\(text)")
      case .failed:
        #expect(!(c["ok"] as! Bool), "\(text) should pass")
      }
    }
  }

  @Test func prices() {
    for c in cases("units.json", "price") {
      let text = c["text"] as! String
      let got = Units.parsePriceField(text, digits: c["digits"] as! Int)
      if c["ok"] as! Bool {
        #expect(got == .ok((c["minor"] as! NSNumber).intValue), "\(text)")
      } else if case .ok = got {
        Issue.record("\(text) should fail")
      }
    }
  }
}
