import ChalkLogic
import Foundation
import Testing

/// CH-IOS-GAPS 28.4, T-22 (spec C 5c): PlanRead gives the shape and mode written for every row of the plan, as web
/// planRead.test.ts and Android PlanReadTest. "Not this time" with a ready model gives ONLY_ON_DEVICE for that read only.
struct PlanReadTests {
  static var rows: [[String: Any]] { cases("plan-read.json", "cases") }

  @Test func theTableHasEveryRow() {
    #expect(Self.rows.count == 40)
  }

  @Test func everyRowGivesThePlanWritten() throws {
    for c in Self.rows {
      let gate = try #require(PlanRead.Gate(rawValue: c["gate"] as! String))
      let preview = try #require(PlanRead.Preview(rawValue: c["preview"] as! String))
      let got = PlanRead.plan(gate: gate, cloudOn: c["cloud"] as! Bool, online: c["online"] as! Bool, preview: preview)
      let e = c["expect"] as! [String: Any]
      let want = PlanRead.Plan(kind: PlanRead.Kind(rawValue: e["kind"] as! String)!,
                               shape: (e["shape"] as? String).flatMap(PlanRead.Shape.init(rawValue:)),
                               mode: (e["mode"] as? String).flatMap(PlanRead.Mode.init(rawValue:)),
                               setDeviceOnly: e["setDeviceOnly"] as! Bool, storeConsent: e["storeConsent"] as! Bool)
      #expect(got == want, "\(c["gate"]!) cloud \(c["cloud"]!) online \(c["online"]!) \(c["preview"]!)")
    }
  }

  @Test func notThisTimeIsForThatReadOnly() {
    #expect(PlanRead.plan(gate: .ready, cloudOn: true, online: true, preview: .notNow).mode == .onlyOnDevice)
    #expect(PlanRead.plan(gate: .ready, cloudOn: true, online: true, preview: .send).mode == .preferOnDevice)
  }
}
