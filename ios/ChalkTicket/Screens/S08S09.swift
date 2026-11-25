import ChalkLogic
import SwiftUI
import UIKit

/// S8. What changed between two fittings, with every unit change worked out.
struct CompareScreen: View {
  @Environment(AppModel.self) private var app
  var ticketId: String
  @State private var a = 0
  @State private var b = 0
  @Environment(\.dynamicTypeSize) private var size

  struct Row: Identifiable {
    var id: String
    var group: String
    var text: String
  }

  var body: some View {
    let confirmed = app.fittings(ticketId).filter { $0.status == "confirmed" }
    ScrollView {
      FlowPage {
      VStack(alignment: .leading, spacing: Tokens.gap) {
        if confirmed.count < 2 {
          Text(T("s8.empty")).foregroundStyle(Tokens.ink)
        } else {
          // At the largest text the two menus and the arrow cannot share a row: each word broke into single letters.
          let stacked = size.isAccessibilitySize
          (stacked ? AnyLayout(VStackLayout(alignment: .leading, spacing: Tokens.Space.m)) : AnyLayout(HStackLayout())) {
            Picker("A", selection: $a) { ForEach(confirmed, id: \.seq) { Text(T("s4.fittingRow", ["n": "\($0.seq)"])).tag($0.seq) } }
            SymbolIcon(Tokens.Icon.arrow).rotationEffect(.degrees(stacked ? 90 : 0)).accessibilityHidden(true)
            Picker("B", selection: $b) { ForEach(confirmed, id: \.seq) { Text(T("s4.fittingRow", ["n": "\($0.seq)"])).tag($0.seq) } }
          }
          .tint(Tokens.ink)
          let rows = compare(confirmed)
          ForEach(["changed", "new", "carried", "dropped"], id: \.self) { group in
            let mine = rows.filter { $0.group == group }
            if !mine.isEmpty {
              SectionTitle(text: T("s8.\(group)"))
              ForEach(mine) { r in
                Text(r.text).foregroundStyle(group == "dropped" ? Tokens.pinRed : Tokens.ink)
                  .frame(maxWidth: .infinity, alignment: .leading)
                  .padding(Tokens.Space.row)
                  .background(RoundedRectangle(cornerRadius: Tokens.Radius.box).fill(Tokens.card))
                  .overlay(RoundedRectangle(cornerRadius: Tokens.Radius.box).stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
              }
            }
          }
        }
      }
      }
    }
    .background(Tokens.paper)
    .taskHeader(T("s8.title"))
    .onAppear {
      if a == 0, confirmed.count >= 2 {
        a = confirmed[confirmed.count - 2].seq
        b = confirmed[confirmed.count - 1].seq
      }
    }
  }

  private func compare(_ fittings: [Fitting]) -> [Row] {
    let engine = StateEngine(app.rules)
    let s = Sentences(app.rules)
    var none: [StateIssue] = []
    let old = engine.entriesAfter(fittings, shopUnit: app.shopUnit, uptoSeq: min(a, b), issues: &none)
    let new = engine.entriesAfter(fittings, shopUnit: app.shopUnit, uptoSeq: max(a, b), issues: &none)
    func text(_ e: Entry) -> String {
      let l = engine.linesOf({ var m = EntryMap(); m[e.key] = e; return m }())[0]
      return s.sentence(l)
    }
    func amount(_ e: Entry) -> String {
      guard let nm = e.signedNm, let u = ChalkLogic.Unit(rawValue: e.inputUnit) else { return "" }
      let shown = Units.amountText(abs(nm), u)
      let shop = app.shopUnit
      return u == shop ? shown : "\(shown) (\(Units.amountText(abs(nm), shop)))"
    }
    var rows: [Row] = []
    for key in new.keys {
      let n = new[key]!
      if let o = old[key] {
        if o.signedNm == n.signedNm && o.op == n.op {
          rows.append(Row(id: key, group: "carried", text: text(n)))
        } else {
          rows.append(Row(id: key, group: "changed", text: "\(text(n))\n" + T("s8.changedRow", ["old": amount(o), "new": amount(n)])))
        }
      } else {
        rows.append(Row(id: key, group: "new", text: text(n)))
      }
    }
    for key in old.keys where new[key] == nil { rows.append(Row(id: key, group: "dropped", text: text(old[key]!))) }
    return rows
  }
}

/// S9. One last look in plain words with the price, then a deliberate act.
struct ApproveScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(\.accessibilityVoiceOverEnabled) private var voiceOver
  var ticketId: String
  @Binding var path: NavigationPath
  @State private var prices: [String: String] = [:]
  @State private var chosenRow: [String: String] = [:]
  @State private var agreed = false
  @State private var askApprove = false
  @State private var holding = false
  @State private var failed = false

  var body: some View {
    if let ticket = app.ticket(ticketId) {
      content(ticket)
    } else {
      Notice(text: T("s4.error"), error: true).padding(Tokens.edge)
    }
  }

  private func content(_ ticket: Ticket) -> some View {
    let state = app.currentState(ticketId)
    let lines = state.lines
    let s = Sentences(app.rules)
    let built = versionLines(ticket, lines)
    let subtotal = built.reduce(0) { $0 + $1.priceMinor }
    let totals = app.totals(ticket, subtotal: subtotal)
    let blocked = blockedReason(ticket, lines, totals)
    let currency = app.shop?.currency ?? "CAD"
    let last = app.fittings(ticketId).last { $0.status == "confirmed" }
    return ScrollView {
      FlowPage {
      VStack(alignment: .leading, spacing: Tokens.gap) {
        SectionTitle(text: T("fixed.title"))
        ForEach(Array(lines.enumerated()), id: \.offset) { _, l in
          CardBox {
            Text(s.sentence(l)).font(Tokens.text(.body, .medium)).foregroundStyle(Tokens.ink)
            if l.op == "shorten" && l.kind == .change {
              let choice = cutChoice(ticket, l)
              HStack {
                choiceChip(T("s9.cut"), chosen: choice == "cut") { setCut(ticket, l, "cut") }
                choiceChip(T("s9.turnUp"), chosen: choice == "turn_up") { setCut(ticket, l, "turn_up") }
              }
              if choice == "cut" { Text(T("fixed.cut")).font(Tokens.text(.footnote, .semibold)).foregroundStyle(Tokens.pinRed) }
            }
            priceField(ticket, l)
          }
        }
        CardBox {
          moneyRow(T("s4.subtotal"), totals.subtotalMinor, currency)
          if ticket.rush { moneyRow(T("s4.rush"), totals.rushMinor, currency) }
          moneyRow(T("s4.tax"), totals.taxMinor, currency)
          moneyRow(T("s4.total"), totals.totalMinor, currency).font(Tokens.text(.headline))
          if !totals.capOk { Text(T("s9.capTotal")).foregroundStyle(Tokens.pinRed) }
        }
        Text(Self.secondReaderWords(last?.secondReader)).font(Tokens.text(.subheadline)).foregroundStyle(Tokens.ink)
        // Second reader differences still open (16.A3): each one is kept or fixed in a new fitting.
        ForEach(app.second.openDiffs(ticket.id), id: \.diff.id) { open in
          CardBox {
            Text(open.diff.kind == "missing" ? T("s9.sr.missing") : T("pin.R16", ["diff": open.diff.text]))
              .font(Tokens.text(.subheadline, .semibold)).foregroundStyle(Tokens.pinRed)
            if !open.diff.quote.isEmpty && !open.diff.text.contains(open.diff.quote) {
              Text("\u{201C}\(open.diff.quote)\u{201D}").font(Tokens.text(.footnote)).foregroundStyle(Tokens.inkSoft)
            }
            HStack(spacing: Tokens.gap) {
              Button(T("ans.keep_mine")) { app.second.keep(ticket.id, open.fitting.id, open.diff.id) }
                .buttonStyle(StitchButtonStyle(filled: false))
                .accessibilityIdentifier("keep-\(open.diff.id)")
              NavigationLink(T("ans.fix_new_fitting"), value: Route.note(ticketId: ticket.id, fittingId: nil))
                .buttonStyle(StitchButtonStyle(filled: false))
            }
          }
          .accessibilityIdentifier("srdiff")
        }
        Toggle(T("s9.agreed"), isOn: $agreed).tint(Tokens.leaf).frame(minHeight: Tokens.touch)
        NavigationLink(T("s9.copy"), value: Route.copy(ticketId: ticket.id)).buttonStyle(StitchButtonStyle(filled: false))
          .accessibilityIdentifier("open-copy")
        // 16.A15 S9: at 50 versions the work goes on a linked ticket.
        if app.versions(ticket.id).count >= app.rules.limits.versionsPerTicket {
          Button(T("s4.linkedFull")) { if let n = app.linkedTicket(ticket) { path.append(n.id) } }
            .buttonStyle(StitchButtonStyle()).accessibilityIdentifier("s9:linked")
        }
      }
      }
    }
    .background(Tokens.paper)
    .pinnedBar {
      // The board: the reason a press is blocked, then Hold to approve, then the confirm button.
      if let blocked { Text(blocked).font(Tokens.text(.subheadline, .semibold)).foregroundStyle(Tokens.pinRed) }
      if failed { Notice(text: T("s9.error"), error: true) }
      if !voiceOver {
        HoldToApprove(enabled: blocked == nil) { press in approve(press, ticket, built, totals) }
      }
      Button(T("s9.confirmApprove")) { askApprove = true }
        .buttonStyle(StitchButtonStyle(filled: voiceOver))
        .disabled(blocked != nil)
    }
    .taskHeader(T("s9.title"))
    .confirmationDialog(T("s9.confirmAsk"), isPresented: $askApprove, titleVisibility: .visible) {
      Button(T("common.yes")) { approve(ULID.make(), ticket, built, totals) }
      Button(T("common.no"), role: .cancel) {}
    }
  }

  static func secondReaderWords(_ sr: Fitting.SecondReader?) -> String {
    switch sr?.status ?? "off" {
    // Spec 16.A3 over S9: equal complete readings say "matches"; only the differences not kept are counted.
    case "agreed": T("s9.sr.matches")
    case "differs": T("s9.sr.differs", ["n": "\(sr?.diffs.filter { !$0.kept }.count ?? 0)"])
    case "waiting": T("s9.sr.waiting")
    case "failed": T("s9.sr.failed")
    default: T("s9.sr.off")
    }
  }

  private func blockedReason(_ ticket: Ticket, _ lines: [StateLine], _ totals: Totals) -> String? {
    // 16.A15: fittings this device does not hold, or 50 versions, stop approval first.
    if let limit = app.approvalLimit(ticket) { return limit }
    if lines.isEmpty { return T("s4.empty") }
    for l in lines where l.op == "shorten" && l.kind == .change && cutChoice(ticket, l) == nil {
      return T("s9.blocked.cut", ["where": Sentences(app.rules).whereOf(part: l.part, side: l.side)])
    }
    if !totals.capOk { return T("s9.capTotal") }
    if app.second.blocks(ticket.id) { return T("s9.sr.keepConfirmed") }
    return nil
  }

  private func cutChoice(_ ticket: Ticket, _ l: StateLine) -> String? { app.cutChoice(ticket, l) }

  private func setCut(_ ticket: Ticket, _ l: StateLine, _ choice: String) {
    UIImpactFeedbackGenerator(style: .light).impactOccurred()
    app.setCut(ticket, l, choice)
  }

  private func choiceChip(_ title: String, chosen: Bool, action: @escaping () -> Void) -> some View {
    Button(title, action: action)
      .font(Tokens.text(.subheadline, chosen ? .bold : .regular))
      .padding(.horizontal, Tokens.Space.l).frame(minHeight: Tokens.touch)
      .background(Capsule().fill(chosen ? Tokens.tape : Tokens.card))
      .overlay(Capsule().stroke(Tokens.ink, lineWidth: chosen ? 2 : 1))
      .foregroundStyle(Tokens.ink)
      .accessibilityAddTraits(chosen ? .isSelected : [])
  }

  /// The price of one line: what the tailor typed, else the matched row or the row the tailor picked.
  private func price(_ ticket: Ticket, _ l: StateLine) -> (minor: Int, rowId: String?, choose: [PriceRow]) {
    let key = l.keys.joined(separator: ",")
    let digits = Price.currencyDigits(app.shop?.currency ?? "CAD")
    if let typed = prices[key], case .ok(let m) = Units.parsePriceField(typed, digits: digits) { return (m, nil, []) }
    let matched = app.matchedPrice(ticket, l)
    if let id = chosenRow[key], let r = matched.choose.first(where: { $0.id == id }) {
      return (Price.linePrice(side: l.side, priceMinor: r.priceMinor, chargeScope: r.chargeScope), r.id, matched.choose)
    }
    return matched
  }

  private func priceField(_ ticket: Ticket, _ l: StateLine) -> some View {
    let key = l.keys.joined(separator: ",")
    let p = price(ticket, l)
    let currency = app.shop?.currency ?? "CAD"
    return VStack(alignment: .leading, spacing: Tokens.Space.xs) {
      if p.choose.count > 1 && chosenRow[key] == nil {
        Text(T("s9.chooseRow")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.pinRed)
        HStack {
          ForEach(p.choose, id: \.id) { r in
            choiceChip("\(r.label ?? "") \(Price.formatMoney(r.priceMinor, currency: currency))", chosen: false) { chosenRow[key] = r.id }
          }
        }
      }
      HStack {
        Text(T("s13.col.price")).font(Tokens.text(.subheadline))
        Spacer()
        TextField(T("s13.col.price"), text: Binding(
          get: { prices[key] ?? Self.plain(p.minor, digits: Price.currencyDigits(currency)) },
          set: { prices[key] = $0 }))
          .multilineTextAlignment(.trailing)
          .keyboardType(.decimalPad)
          .font(Tokens.Fonts.numberSmall)
          .frame(maxWidth: Tokens.Size.priceField)
      }
    }
  }

  static func plain(_ minor: Int, digits: Int) -> String {
    let d = (0..<digits).reduce(1) { a, _ in a * 10 }
    return digits == 0 ? "\(minor)" : String(format: "%d.%0\(digits)d", minor / d, minor % d)
  }

  private func moneyRow(_ label: String, _ minor: Int, _ currency: String) -> some View {
    HStack {
      Text(label)
      Spacer()
      Text(Price.formatMoney(minor, currency: currency)).font(Tokens.Fonts.amountRow)
    }
    .foregroundStyle(Tokens.ink)
  }

  private func versionLines(_ ticket: Ticket, _ lines: [StateLine]) -> [VersionLine] {
    app.versionLines(ticket, lines) { l in
      let p = price(ticket, l)
      return (p.minor, p.rowId)
    }
  }

  private func approve(_ press: String, _ ticket: Ticket, _ lines: [VersionLine], _ totals: Totals) {
    guard let v = app.approveOnce(press: press, ticket, lines: lines, totals: totals, agreedAt: agreed ? Dates.stamp() : nil) else {
      failed = true
      return
    }
    UINotificationFeedbackGenerator().notificationOccurred(.success)
    path.removeLast()
    path.append(Route.paper(ticketId: ticket.id, versionId: v.id))
  }
}

/// "Hold to approve": a press held 1.2 seconds draws a chalk stroke across; letting go early cancels. Each press has
/// its own id, so a press that fires done twice still makes one version (T-48).
struct HoldToApprove: View {
  static let seconds = 1.2
  var enabled: Bool
  var done: (_ press: String) -> Void
  @State private var progress: CGFloat = 0
  @State private var pressing = false
  @State private var press = ULID.make()

  var body: some View {
    // The board: an ink button with paper words and a hand icon; the held press draws a tape chalk stroke across.
    // Off, it takes the shared off look: a dashed outline, the card fill, quiet words, no fade.
    let look = ButtonLook.look(filled: false, enabled: enabled)
    let shape = RoundedRectangle(cornerRadius: Tokens.corner)
    IconLabel(T("s9.hold"), icon: Tokens.Icon.hold)
      .font(Tokens.text(.headline)).foregroundStyle(enabled ? Tokens.paper : Tokens.inkSoft)
      .fixedSize(horizontal: false, vertical: true)
      .padding(.horizontal, Tokens.edge).padding(.vertical, Tokens.pad)
      .frame(maxWidth: .infinity, minHeight: Tokens.Size.stitchButton)
      .background {
        ZStack {
          shape.fill(enabled ? Tokens.ink : Tokens.card)
          if progress > 0 {
            GeometryReader { geo in
              Path { p in
                p.move(to: CGPoint(x: 12, y: geo.size.height * 0.62))
                p.addLine(to: CGPoint(x: 12 + (geo.size.width - 24) * progress, y: geo.size.height * 0.48))
              }
              .stroke(Tokens.tape, style: StrokeStyle(lineWidth: Tokens.Stroke.chalk, lineCap: .round))
            }
          }
        }
      }
      .overlay(shape.strokeBorder(enabled ? Tokens.ink : Tokens.inkSoft, style: StrokeStyle(lineWidth: Tokens.Stroke.bold, dash: look.dash)))
      .contentShape(shape)
    .onLongPressGesture(minimumDuration: Self.seconds, maximumDistance: 30) {
      guard enabled else { return }
      done(press)
    } onPressingChanged: { down in
      guard enabled else { return }
      if down { press = ULID.make() }
      pressing = down
      withAnimation(down ? .linear(duration: Self.seconds) : .easeOut(duration: 0.2)) { progress = down ? 1 : 0 }
    }
    .accessibilityElement(children: .combine)
    .accessibilityIdentifier("hold-approve")
  }
}
