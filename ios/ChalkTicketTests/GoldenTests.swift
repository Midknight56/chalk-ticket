import ChalkLogic
import Foundation
import HybridKit
import HybridKitTesting
import Testing
@testable import Chalk_Ticket

/// The 47 labelled notes (spec 9g, 16.A14), the same run as web/tests/unit/golden.test.ts. A stored model answer
/// (shared/fixtures/model-answers) goes through the real read, check, merge and pin code on the scripted model; the
/// lines and the pins must equal the labels. This scores the code apart from any model.
@MainActor
struct GoldenTests {
  static let fixtures = Bundle.main.url(forResource: "shared", withExtension: nil)!.appending(path: "fixtures")
  static var ids: [String] {
    let names = (try? FileManager.default.contentsOfDirectory(atPath: fixtures.appending(path: "golden").path)) ?? []
    return names.filter { $0.hasSuffix(".json") }.map { String($0.dropLast(5)) }.sorted()
  }

  static func read(_ dir: String, _ id: String) -> [String: Any] {
    let data = try! Data(contentsOf: fixtures.appending(path: "\(dir)/\(id).json"))
    return try! JSONSerialization.jsonObject(with: data) as! [String: Any]
  }

  func app(_ fake: FakeBackend) -> AppModel {
    let name = "chalk-golden-\(UUID().uuidString)"
    let app = AppModel(folder: FileManager.default.temporaryDirectory.appending(path: name), defaults: UserDefaults(suiteName: name)!,
                       availability: { .deviceNotEligible }, backend: fake)
    app.remote.set(KitConfig.cloudEnabledKey, "true")
    app.config.markFetched()
    app.startShop(unit: .cm, currency: "USD")
    return app
  }

  func ticket(_ app: AppModel, garment: String, customer: String?) -> Ticket {
    var ref: String?
    if let customer {
      let now = Dates.stamp()
      let c = Customer(id: ULID.make(), name: customer, phone: nil, email: nil, createdAt: now, updatedAt: now)
      app.saveCustomer(c)
      ref = c.id
    }
    let t = app.makeTicket(number: app.newNumber(), garment: Garment(rawValue: garment)!, label: "", due: "2026-11-20", rush: false,
                           customerRef: ref)
    app.saveTicket(t)
    return t
  }

  func run(_ id: String) async -> [String] {
    let gold = Self.read("golden", id)
    let answers = Self.read("model-answers", id)["fittings"] as! [[String: Any]]
    let fake = FakeBackend([], availability: .deviceNotEligible)
    let app = app(fake)
    let t = ticket(app, garment: gold["garment"] as! String, customer: gold["customer"] as? String)
    let fittings = gold["fittings"] as! [[String: Any]]
    var bad: [String] = []
    for (i, fit) in fittings.enumerated() {
      let at = "\(id) fitting \(i + 1)"
      let first = app.newFitting(t, note: fit["note"] as! String)
      app.saveFitting(t, first)
      let wire = try! JSONSerialization.data(withJSONObject: ["lines": answers[i]["lines"]!])
      fake.push(.answer(String(decoding: wire, as: UTF8.self), source: .inCloud))
      app.read.start(t.id, first.id)
      for _ in 0..<200 {
        if let ask = app.read.ask { ask.answer(.send); break }
        try? await Task.sleep(for: .milliseconds(10))
      }
      await app.read.wait(first.id)
      if let e = app.read.errors[first.id] { bad.append("\(at): the read failed, \(e)"); break }
      var f = app.fittings(t.id).first { $0.id == first.id }!

      // Lines, field by field, in order.
      let expect = fit["expect"] as! [String: Any]
      let want = expect["lines"] as! [[String: Any]]
      let lines = f.lines.filter { $0.status != "rejected" }
      if lines.count != want.count { bad.append("\(at): \(lines.count) lines, want \(want.count)") }
      for (j, w) in want.enumerated() where j < lines.count {
        let l = lines[j]
        let ok = (w["part"] as! [String]).contains(l.part) && w["op"] as! String == l.op && w["side"] as! String == l.side.rawValue
          && w["unit"] as! String == l.unit && (w["basis"] as! [String]).contains(l.basis) && (w["amount"] as? Double) == l.amount
        if !ok { bad.append("\(at) line \(j + 1): got \(l.part) \(l.op) \(l.side.rawValue) \(l.unit) \(l.basis) \(l.amount.map { "\($0)" } ?? "nil") want \(w)") }
      }

      // Pins: every rule that fired on a line or the fitting, and R6 for a boxed sentence.
      let p = app.pins(t, f)
      var rules = Set(p.lines.values.flatMap { $0 }.map(\.rule) + p.fitting.map(\.rule))
      if !p.clauses.isEmpty { rules.insert("R6") }
      let wantPins = Set(expect["pins"] as! [String])
      if rules != wantPins { bad.append("\(at) pins: got \(rules.sorted()) want \(wantPins.sorted())") }
      if p.clauses.count != expect["boxed"] as! Int { bad.append("\(at) boxed: got \(p.clauses.count) want \(expect["boxed"]!)") }

      if i < fittings.count - 1 {
        // The tailor answers the labelled pins (R21 op chip, R27 extent and scope) before the next fitting, one chip at a
        // time through the real answer code.
        let said = fit["answers"] as? [String: String] ?? [:]
        let clauses = (f.review?.clauses ?? []).map { (id: $0.id, start: $0.start, end: $0.end) }
        for (lineId, pins) in p.lines {
          for pin in pins {
            guard let words = said[pin.rule], let l = f.lines.first(where: { $0.id == lineId }) else { continue }
            let taps: [String] = switch pin.rule {
            case "R10": ["asym_yes"]
            case "R21": ["op:\(l.op)"]
            case "R27": ["extent:knee", words.range(of: "total", options: .caseInsensitive) != nil ? "scope:total" : "scope:each_side"]
            case "R19": pin.answers.first { $0.hasPrefix("target:") }.map { [$0] } ?? []
            default: []
            }
            for tap in taps {
              if let r = try? Answers(app.rules).apply(fitting: f, pin: AnswerPin(rule: pin.rule, vars: pin.vars, lineId: lineId),
                                                       answer: tap, clauses: clauses, newId: { ULID.make() }) {
                f = r.fitting
              }
            }
          }
        }
        app.saveFitting(t, f)
        f = app.fittings(t.id).first { $0.id == f.id }!
        if !app.pins(t, f).canConfirm { bad.append("\(at): a red pin blocks the next fitting"); break }
        _ = app.confirmFitting(t, f)
      }
    }
    return bad
  }

  @Test func thereAre47EachWithAModelAnswerPerFitting() {
    #expect(Self.ids.count == 47)
    for id in Self.ids {
      #expect((Self.read("model-answers", id)["fittings"] as! [Any]).count == (Self.read("golden", id)["fittings"] as! [Any]).count, "\(id)")
    }
  }

  @Test func g15MasksTheCustomerNameAndThePhoneBeforeAnythingElse() {
    let app = app(FakeBackend([], availability: .deviceNotEligible))
    let t = ticket(app, garment: "trousers", customer: "Avery Stone")
    let note = (Self.read("golden", "g15")["fittings"] as! [[String: Any]])[0]["note"] as! String
    #expect(app.newFitting(t, note: note).noteText == "Mrs [customer] [phone] take in waist 2 cm")
  }

  @Test func everyLabelledLineAndPinMatchesTheCode() async {
    var bad: [String] = []
    for id in Self.ids { bad += await run(id) }
    #expect(bad.isEmpty, "\(bad.count) differences:\n\(bad.joined(separator: "\n"))")
  }
}
