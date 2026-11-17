import ChalkLogic
import Foundation
import HybridKit
import Testing
@testable import Chalk_Ticket

/// The by hand flow on the real store: fittings, approval, the paper going out of date, pickup and prices.
@MainActor
struct WorkTests {
  let folder = FileManager.default.temporaryDirectory.appending(path: "chalk-work-\(UUID().uuidString)")
  let defaults = UserDefaults(suiteName: "chalk-work-\(UUID().uuidString)")!

  func seeded() -> AppModel {
    let app = AppModel(folder: folder, defaults: defaults, availability: { .available })
    app.seedForScreens()
    return app
  }

  func ticket(_ app: AppModel, _ g: Garment) -> Ticket { app.tickets.first { $0.garment == g }! }

  @Test func seedSavesEveryFitting() {
    let app = seeded()
    #expect(app.lastError == nil, "\(app.lastError ?? "")")
    #expect(app.fittings(ticket(app, .trousers).id).count == 1)
    #expect(app.fittings(ticket(app, .dress).id).count == 2)
    #expect(app.fittings(ticket(app, .jacket).id).count == 1)
  }

  @Test func aLineTypedByHandSaves() {
    let app = seeded()
    let t = ticket(app, .jacket)
    var f = app.fittings(t.id)[0]
    f.lines.append(Line(id: ULID.make(), part: "sleeve_hem", op: "shorten", side: .both, nm: 15_000_000, unit: "cm",
                        basis: "total", status: "edited"))
    #expect(app.saveFitting(t, f), "\(app.lastError ?? "")")
    #expect(app.fittings(t.id)[0].lines.count == 1)
  }

  @Test func approvalWritesTheVersionAndTheTicketTogether() {
    let app = seeded()
    let shirt = ticket(app, .shirt)
    let v = app.versions(shirt.id)
    #expect(v.count == 1)
    #expect(shirt.currentVersionId == v[0].id)
    #expect(v[0].lines.map(\.cut) == ["turn_up"])
    // Shorten sleeves, both sides once: 22.00, plus 15 % tax.
    #expect(v[0].subtotalMinor == 2200)
    #expect(v[0].taxMinor == 330)
    #expect(v[0].totalMinor == 2530)
    #expect(v[0].approvalDigest.count == 64)
  }

  @Test func aLaterFittingPutsThePaperOutOfDate() {
    let app = seeded()
    let dress = ticket(app, .dress)
    #expect(dress.stale)
    #expect(dress.state == .fitted)
    // The hem moved from 4 to 5 cm, so the cut choice made for 4 cm no longer counts.
    let hem = app.currentState(dress.id).lines.first { $0.part == "hem" }!
    #expect(hem.nm == 50_000_000)
    #expect(app.cutChoice(dress, hem) == nil)
    let bust = app.currentState(dress.id).lines.first { $0.part == "bust" }!
    #expect(bust.nm == 15_000_000)
  }

  @Test func rushAndTaxOnTheDress() {
    let app = seeded()
    let dress = ticket(app, .dress)
    let v = app.versions(dress.id)[0]
    // 30.00 bust + 35.00 hem = 65.00; rush 25 % = 16.25; tax 15 % of 81.25 = 12.19 (half up).
    #expect(v.subtotalMinor == 6500)
    #expect(v.rushMinor == 1625)
    #expect(v.taxMinor == 1219)
    #expect(v.totalMinor == 9344)
  }

  @Test func pickupKeepsThePaidNoteAndLeavesTheQueue() {
    let app = seeded()
    let coat = ticket(app, .coat)
    #expect(coat.state == .pickedUp)
    #expect(coat.paidMinor == 5060)
    #expect(coat.pickedUpAt != nil)
    #expect(app.history.map(\.id) == [coat.id])
  }

  @Test func bothSidesArePricedTwiceOnlyWhenChargedEachSide() {
    let app = seeded()
    let shirt = ticket(app, .shirt)
    let line = app.currentState(shirt.id).lines[0]
    #expect(app.matchedPrice(shirt, line).minor == 2200)
    var row = app.priceRows.first { $0.label == "Shorten sleeves" }!
    row.chargeScope = "each_side"
    #expect(app.savePriceRow(row))
    #expect(app.matchedPrice(shirt, line).minor == 4400)
    app.removePriceRow(row)
    #expect(app.matchedPrice(shirt, line).minor == 0)
  }

  @Test func aPinAnswerGoesThroughTheSharedLogicAndSaves() throws {
    let app = seeded()
    let hem = ticket(app, .trousers)
    let f = app.fittings(hem.id)[0]
    let pins = app.pins(hem, f)
    let line = f.lines.first { $0.part == "leg_hem" }!
    #expect(pins.lines[line.id]?.first?.rule == "R4")
    let r = try Answers(app.rules).apply(fitting: f, pin: AnswerPin(rule: "R4", lineId: line.id), answer: "side_both", clauses: []) { "x" }
    #expect(app.saveFitting(hem, r.fitting))
    #expect(app.fittings(hem.id)[0].lines.first { $0.id == line.id }?.side == .both)
  }

  @Test func aCutChoiceIsStoredForEachSide() {
    let app = seeded()
    let shirt = ticket(app, .shirt)
    #expect(Set(shirt.cutChoices.map(\.key)) == ["sleeve_hem|left|LENGTH", "sleeve_hem|right|LENGTH"])
    #expect(shirt.cutChoices.allSatisfy { $0.instructionDigest == Approval.cutDigest($0.key, "shorten", 10_000_000) })
  }
}
