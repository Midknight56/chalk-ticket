import ChalkLogic
import HybridKit
import SwiftUI

/// Launch flags for screen tests. `-screen S4` opens a screen; `-seed` (debug builds only) fills an empty
/// install with a shop, one customer and four tickets.
enum Launch {
  /// Screen runs are for debug builds only: a release build ignores the flags.
  static var screen: String? {
    #if DEBUG
    let args = ProcessInfo.processInfo.arguments
    guard let i = args.firstIndex(of: "-screen"), i + 1 < args.count else { return nil }
    return args[i + 1]
    #else
    return nil
    #endif
  }

  static var seed: Bool {
    #if DEBUG
    ProcessInfo.processInfo.arguments.contains("-seed")
    #else
    false
    #endif
  }
}

extension Launch {
  /// Opens the screen a screen test names, on the Queue stack, with the seeded ticket that shows it best.
  @MainActor
  static func open(_ screen: String, ticket first: Ticket, app: AppModel, path: inout NavigationPath) {
    func find(_ g: Garment) -> Ticket? { app.tickets.first { $0.garment == g } ?? first }
    switch screen {
    case "S4":
      path.append(find(.trousers)!.id)
    case "S5":
      let t = find(.jacket)!
      path.append(t.id)
      path.append(Route.note(ticketId: t.id, fittingId: app.fittings(t.id).last?.id))
    case "S5e":
      // A new fitting with nothing typed: the read is greyed.
      let t = find(.jacket)!
      path.append(t.id)
      path.append(Route.note(ticketId: t.id, fittingId: nil))
    case "S6e":
      // A fitting with no note and no lines: Confirm lines is greyed with nothing to confirm. (A typed note gets its
      // clauses when made, and a clause with no line is a red pin.) Its own skirt ticket, so no other screen finds it.
      let label = "Black wool skirt"
      var t = app.tickets.first { $0.label == label }
      if t == nil {
        let made = app.makeTicket(number: app.newNumber(), garment: .skirt, label: label, due: Dates.today(), rush: false, customerRef: nil)
        app.saveTicket(made)
        app.saveFitting(made, app.newFitting(made, note: ""))
        t = app.ticket(made.id)
      }
      if let t, let f = app.fittings(t.id).last {
        path.append(t.id)
        path.append(Route.review(ticketId: t.id, fittingId: f.id))
      }
    case "S6", "S7":
      let t = find(.trousers)!
      path.append(t.id)
      if let f = app.fittings(t.id).last { path.append(Route.review(ticketId: t.id, fittingId: f.id)) }
    case "S6r":
      // The draft note's review with its read started, as after "Read note".
      let t = find(.jacket)!
      path.append(t.id)
      if let f = app.fittings(t.id).last {
        path.append(Route.review(ticketId: t.id, fittingId: f.id))
        app.read.start(t.id, f.id)
      }
    case "S8":
      let t = find(.dress)!
      path.append(t.id)
      path.append(Route.compare(ticketId: t.id))
    case "S9", "S9d":
      let t = find(.dress)!
      path.append(t.id)
      path.append(Route.approve(ticketId: t.id))
    case "S10", "S10o":
      let t = find(screen == "S10" ? .shirt : .dress)!
      path.append(t.id)
      if let v = app.versions(t.id).last { path.append(Route.paper(ticketId: t.id, versionId: v.id)) }
    case "S18":
      let t = find(.shirt)!
      path.append(t.id)
      path.append(Route.copy(ticketId: t.id))
    case "S11":
      let t = find(.shirt)!
      path.append(t.id)
      path.append(Route.pickup(ticketId: t.id))
    default:
      break
    }
  }
}

#if DEBUG
extension AppModel {
  /// A shop, one customer, price rows and five tickets: one being read (S6 with pins), one with a draft note (S5),
  /// one approved then changed by a later fitting (S8, S9, S10 out of date), one ready (S10, S11), one picked up (S12).
  func seedForScreens() {
    if shop == nil { startShop(unit: .cm, currency: "CAD") }
    if Launch.screen == "S14" { seedLedger() }
    if Launch.screen == "S13p" { seedFoundPrices() }
    if Launch.screen == "S9d", let t = tickets.first(where: { $0.garment == .dress }),
       var f = fittings(t.id).last(where: { $0.status == "confirmed" }) {
      var sr = Fitting.SecondReader(status: "differs", diffs: [
        .init(id: ULID.make(), kind: "meaning", key: "waist", text: "Let out the waist 2 cm: \u{201C}waist 2 cm\u{201D}", quote: "waist 2 cm"),
      ])
      sr.model = "gemini-4-hydrogen"
      f.secondReader = sr
      saveFitting(t, f)
    }
    if Launch.screen == "S17" { read.noteSent("Trousers. Note: shorten hem 2 cm each leg, take in waist 1 cm.") }
    guard tickets.isEmpty else { return }
    if var s = shop {
      s.taxPct = 15
      s.rushPct = 25
      s.shopName = "Harbour Alterations"
      saveShop(s)
    }
    let now = Dates.stamp()
    let customer = Customer(id: ULID.make(), name: "Sam Okafor", phone: "902 555 0144", email: nil, createdAt: now, updatedAt: now)
    _ = saveCustomer(customer)
    for (label, garment, part, op, minor, scope) in [
      ("Hem trousers", "trousers", "leg_hem", "shorten", 1800, "both"), ("Take in waist", "any", "waist", "take_in", 2500, "whole_garment"),
      ("Dress hem", "dress", "hem", "shorten", 3500, "whole_garment"), ("Shorten sleeves", "any", "sleeve_hem", "shorten", 2200, "both"),
      ("Take in bust", "dress", "bust", "take_in", 3000, "whole_garment"),
    ] {
      savePriceRow(PriceRow(id: ULID.make(), label: label, garment: garment, part: part, op: op, priceMinor: minor,
                            currency: shop?.currency, chargeScope: scope))
    }
    let day = { (offset: Int) in Dates.today(now: Date().addingTimeInterval(Double(offset) * 86_400)) }
    func line(_ part: String, _ op: String, _ side: Side, _ cm: Double?, status: String = "confirmed") -> Line {
      var l = Line(id: ULID.make(), part: part, op: op, side: side, nm: cm.map { Int($0 * 10_000_000) }, unit: cm == nil ? "none" : "cm",
                   basis: "total", status: status, origin: "manual")
      l.amount = cm
      l.inputText = cm.map { Pins.jsNumber($0) }
      l.meaningConfirmed = true
      return l
    }
    func fitting(_ t: Ticket, _ note: String, _ lines: [Line], confirm: Bool) {
      var f = newFitting(t, note: note)
      f.lines = lines
      f.readBy = "manual"
      saveFitting(t, f)
      if confirm, let t2 = ticket(t.id) { _ = confirmFitting(t2, f) }
    }
    func approveNow(_ id: String, cut: String? = nil) {
      let lines = currentState(id).lines
      if let cut {
        for l in lines where l.op == "shorten" { if let t = ticket(id) { setCut(t, l, cut) } }
      }
      guard let t = ticket(id) else { return }
      let built = versionLines(t, lines) { l in let p = matchedPrice(t, l); return (p.minor, p.rowId) }
      _ = approve(t, lines: built, totals: totals(t, subtotal: built.reduce(0) { $0 + $1.priceMinor }), agreedAt: now)
    }

    // Being read: a note typed, two lines added by hand; the hem has no side yet and the waist has no amount.
    let hem = makeTicket(number: newNumber(), garment: .trousers, label: "Navy wool, hem", due: day(-1), rush: false,
                         customerRef: customer.id)
    saveTicket(hem)
    var hemLine = line("leg_hem", "shorten", .none, 2.5, status: "proposed")
    hemLine.quote = "hem up 2.5"
    hemLine.quoteStart = 0
    hemLine.quoteEnd = 10
    fitting(hem, "hem up 2.5, take in waist a bit. cuffs stay", [hemLine, line("waist", "take_in", .none, nil, status: "proposed")],
            confirm: false)

    // Approved at fitting 1, then fitting 2 moved the hem: the paper is out of date.
    let dress = makeTicket(number: newNumber(), garment: .dress, label: "Green silk, take in", due: day(2), rush: true,
                           customerRef: nil)
    saveTicket(dress)
    fitting(dress, "take in bust 1.5, hem up 4", [line("bust", "take_in", .none, 1.5), line("hem", "shorten", .none, 4)], confirm: true)
    approveNow(dress.id, cut: "cut")
    fitting(dress, "hem up 5 not 4", [line("hem", "shorten", .none, 5)], confirm: true)

    // A draft note only.
    let jacket = makeTicket(number: newNumber(), garment: .jacket, label: "Grey tweed, sleeves", due: day(5), rush: false,
                            customerRef: nil)
    saveTicket(jacket)
    saveFitting(jacket, newFitting(jacket, note: "sleeves up 1.5 both, keep buttons"))

    // Approved and ready for pickup.
    // It has a customer, so S10 and S18 show the Include customer name switch (22.6).
    let shirt = makeTicket(number: newNumber(), garment: .shirt, label: "White cotton", due: day(1), rush: false, customerRef: customer.id)
    saveTicket(shirt)
    fitting(shirt, "sleeves up 1 both", [line("sleeve_hem", "shorten", .both, 1)], confirm: true)
    approveNow(shirt.id, cut: "turn_up")
    if let t = ticket(shirt.id) { setState(t, .ready) }

    // Picked up last week.
    let coat = makeTicket(number: newNumber(), garment: .coat, label: "Camel wool", due: day(-6), rush: false, customerRef: nil)
    saveTicket(coat)
    fitting(coat, "sleeves up 2 both", [line("sleeve_hem", "shorten", .both, 2)], confirm: true)
    approveNow(coat.id, cut: "cut")
    if let t = ticket(coat.id) { setState(t, .pickedUp, paidMinor: 5060) }
  }
}
#endif

extension AppModel {
  /// S14 picture: three runs in the ledger, once per install.
  func seedLedger() {
    let l = ledger
    Task {
      guard await l.store.entries().isEmpty else { return }
      let now = Date()
      await l.record(LedgerEntry(feature: "c1_read", source: .onDevice, ok: true, milliseconds: 2140, at: now.addingTimeInterval(-600)))
      await l.record(LedgerEntry(feature: "c5_second", source: .inCloud, ok: true, modelName: "gemini-3.5-flash-lite", milliseconds: 1830, bytesUp: 912, at: now.addingTimeInterval(-300)))
      await l.record(LedgerEntry(feature: "c7_copy", source: .inCloud, ok: true, modelName: "gemini-3.5-flash-lite", milliseconds: 1410, bytesUp: 640, at: now))
    }
  }
}

extension AppModel {
  /// S13 picture: found rows waiting for review, with both pins, a heading and a line not imported (16.A6).
  func seedFoundPrices() {
    let block = "Alterations\nHem trousers ........ $15\nTake in waist (any garment) 20 / rush 30\nOpen 9 to 5"
    let rows = PriceList.check([
      WirePrice(label: "Hem trousers", garment: "trousers", part: "leg_hem", op: "shorten", price: 15, quote: "Hem trousers ........ $15"),
      WirePrice(label: "Take in waist", garment: "any", part: "waist", op: "take_in", price: 20, quote: "Take in waist (any garment) 20 / rush 30"),
      WirePrice(label: "Take in waist rush", garment: "any", part: "waist", op: "take_in", price: 30, quote: "Take in waist (any garment) 20 / rush 30"),
    ], block: block, digits: 2, newId: { ULID.make() }).rows
    prices.foundLines = PriceList.importLines(block, rows: rows.map { (id: $0.id, quote: $0.quote) })
    prices.found = rows.map { FoundRow(row: $0) }
  }
}

