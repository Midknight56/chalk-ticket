import ChalkLogic
import SwiftUI
import UIKit

/// S10. The paper that goes on the garment. Number, garment, label and due date come from the version's snapshot.
struct PaperScreen: View {
  @Environment(AppModel.self) private var app
  var ticketId: String
  var versionId: String
  @State private var pdf: URL?
  @State private var pdfFailed = false
  @State private var checkedAt = Date()
  /// 16.A4: the name goes on the paper only when switched on here, off each time this step opens.
  @State private var includeName = false

  var body: some View {
    if let ticket = app.ticket(ticketId), let version = app.versions(ticketId).first(where: { $0.id == versionId }) {
      content(ticket, version)
    } else {
      Notice(text: T("s4.error"), error: true).padding(Tokens.edge)
    }
  }

  private func content(_ ticket: Ticket, _ version: Version) -> some View {
    let outOfDate = ticket.stale || version.id != ticket.currentVersionId
    let sheet = PaperSheet(version: version, outOfDate: outOfDate, checkedAt: checkedAt,
                           customerName: includeName ? app.customer(ticket.customerRef)?.name : nil)
    return ScrollView {
      VStack(alignment: .leading, spacing: Tokens.gap) {
        sheet
        if app.approvedOffline(ticket.id, version.id) {
          Text(T("s10.offlineApproval")).font(.footnote).foregroundStyle(Tokens.pinRed).accessibilityIdentifier("s10:offlineApproval")
        }
        if pdfFailed {
          Notice(text: T("s10.error"), error: true)
          Button(T("common.tryAgain")) { makePdf(sheet) }.buttonStyle(StitchButtonStyle(filled: false))
        }
        if outOfDate {
          NavigationLink(T("s10.approveAgain"), value: Route.approve(ticketId: ticket.id)).buttonStyle(StitchButtonStyle())
        } else {
          stateButton(ticket)
        }
        if app.customer(ticket.customerRef) != nil {
          Toggle(T("s10.includeName"), isOn: $includeName)
            .frame(minHeight: Tokens.touch)
            .accessibilityIdentifier("include-name")
            .onChange(of: includeName) { _, _ in makePdf(sheet) }
        }
        HStack(spacing: Tokens.gap) {
          Button(T("common.print")) { printPdf() }
            .buttonStyle(StitchButtonStyle(filled: false))
            .disabled(outOfDate || pdf == nil)
            .accessibilityIdentifier("print")
          if let pdf {
            ShareLink(item: pdf) { Text(T("s10.pdf")) }.buttonStyle(StitchButtonStyle(filled: false)).disabled(outOfDate)
          }
        }
        // The sheet's own out of date band may be scrolled away; the reason sits under the greyed Print too.
        if outOfDate { WhyLine(text: T("s10.outOfDate")) }
        NavigationLink(T("s9.copy"), value: Route.copy(ticketId: ticket.id)).buttonStyle(StitchButtonStyle(filled: false))
          .accessibilityIdentifier("open-copy")
      }
      .padding(Tokens.edge)
    }
    .background(Tokens.paper)
    .navigationTitle("\(T("s10.title")) \(version.ticketSnapshot.number)")
    .navigationBarTitleDisplayMode(.inline)
    .onAppear {
      checkedAt = Date()
      makePdf(sheet)
    }
  }

  @ViewBuilder
  private func stateButton(_ ticket: Ticket) -> some View {
    switch ticket.state {
    case .approved:
      Button(T("s10.startWork")) { app.setState(ticket, .inWork) }.buttonStyle(StitchButtonStyle())
    case .inWork:
      Button(T("s10.markReady")) { app.setState(ticket, .ready) }.buttonStyle(StitchButtonStyle())
    case .ready:
      NavigationLink(T("s10.pickedUp"), value: Route.pickup(ticketId: ticket.id)).buttonStyle(StitchButtonStyle())
    default:
      EmptyView()
    }
  }

  /// A PDF of the same sheet, sized to its content at a phone width, written to the caches folder for share and print.
  @MainActor
  private func makePdf(_ sheet: PaperSheet) {
    let renderer = ImageRenderer(content: sheet.frame(width: Tokens.Size.pdfWidth).padding(Tokens.Space.pdfMargin).background(Tokens.sheet))
    let url = FileManager.default.temporaryDirectory.appendingPathComponent("Ticket \(sheet.version.ticketSnapshot.number) v\(sheet.version.n).pdf")
    var ok = false
    renderer.render { size, draw in
      var box = CGRect(origin: .zero, size: size)
      guard let ctx = CGContext(url as CFURL, mediaBox: &box, nil) else { return }
      ctx.beginPDFPage(nil)
      draw(ctx)
      ctx.endPDFPage()
      ctx.closePDF()
      ok = true
    }
    pdf = ok ? url : nil
    pdfFailed = !ok
  }

  private func printPdf() {
    app.printStarted()
    guard let pdf else {
      app.printDone(false)
      return
    }
    let controller = UIPrintInteractionController.shared
    let info = UIPrintInfo.printInfo()
    info.outputType = .grayscale
    info.jobName = pdf.deletingPathExtension().lastPathComponent
    controller.printInfo = info
    controller.printingItem = pdf
    controller.present(animated: true) { _, done, error in app.printDone(done && error == nil) }
  }
}

/// The job ticket itself: clear at arm's length, black on white, the same on screen and on paper.
struct PaperSheet: View {
  var version: Version
  var outOfDate: Bool
  var checkedAt: Date
  var customerName: String?

  private struct PartGroup: Identifiable {
    var part: String
    var lines: [VersionLine]
    var id: String { part }
  }

  private var groups: [PartGroup] {
    var order: [String] = []
    var byPart: [String: [VersionLine]] = [:]
    for l in version.lines {
      if byPart[l.part] == nil { order.append(l.part) }
      byPart[l.part, default: []].append(l)
    }
    return order.map { PartGroup(part: $0, lines: byPart[$0]!) }
  }

  var body: some View {
    VStack(alignment: .leading, spacing: Tokens.Space.row) {
      if outOfDate {
        Text(T("s10.outOfDate"))
          .font(.headline.weight(.heavy))
          .foregroundStyle(.white)
          .frame(maxWidth: .infinity, alignment: .leading)
          .padding(Tokens.Space.row)
          .background(Tokens.pinRed)
      }
      let s = version.ticketSnapshot
      HStack(alignment: .firstTextBaseline) {
        Text(s.number).font(Tokens.Fonts.paperNumber)
        Spacer()
        VStack(alignment: .trailing) {
          Text(T("fixed.ready")).font(.caption.weight(.semibold))
          Text(DueText.short(s.dueDate)).font(.title3.weight(.bold))
          if s.rush { Text("Rush").font(.subheadline.weight(.heavy)) }
        }
      }
      Text([Garment(rawValue: s.garment)?.title ?? s.garment, s.label].filter { !$0.isEmpty }.joined(separator: ", "))
        .font(.title3.weight(.semibold))
      if let customerName { Text(customerName).font(.subheadline).accessibilityIdentifier("paper-customer-name") }
      Rectangle().fill(Tokens.sheetInk).frame(height: Tokens.Size.paperRule)
      Text(T("fixed.title")).font(.headline)
      HStack {
        Spacer()
        Text(T("s10.right")).font(.caption.weight(.bold)).frame(width: Self.column, alignment: .trailing)
        Text(T("s10.left")).font(.caption.weight(.bold)).frame(width: Self.column, alignment: .trailing)
      }
      ForEach(groups) { g in
        VStack(alignment: .leading, spacing: Tokens.Space.s) {
          Text((Words.shared?.parts[g.part]?.shown ?? g.part).capitalizedFirst).font(.headline)
          ForEach(g.lines) { line(for: $0) }
        }
        .padding(.vertical, Tokens.Space.xs)
        Rectangle().fill(Tokens.sheetRule).frame(height: Tokens.Size.hairRule)
      }
      if !version.remarks.isEmpty {
        Text(T("s10.notes")).font(.headline)
        ForEach(Array(version.remarks.enumerated()), id: \.offset) { _, r in Text(r) }
      }
      HStack {
        Text(T("s4.total")).font(.headline)
        Spacer()
        Text(Price.formatMoney(version.totalMinor, currency: version.currency)).font(.headline.monospacedDigit())
      }
      VStack(alignment: .leading, spacing: Tokens.Space.tight) {
        Text(T("s10.version", ["n": "\(version.n)", "code": version.code])).font(.system(.body, design: .monospaced).weight(.bold))
        Text(version.id).font(Tokens.Fonts.paperId)
        Text(T("s10.approvedAt", ["time": Self.time(version.approvedAt)]))
        if version.customerAgreedAt == nil { Text(T("s10.noAgreement")) }
        Text(T("s10.sr", ["state": T(version.secondReader == "agreed" ? "s10.sr.agrees"
          : version.secondReader == "differs" ? "s10.sr.differs" : "s10.sr.notRun")]))
        Text(T("s10.lastChecked", ["time": checkedAt.formatted(date: .abbreviated, time: .shortened)]))
      }
      .font(.footnote)
    }
    .foregroundStyle(Tokens.sheetInk)
    .padding(Tokens.Space.sheet)
    .background(Tokens.sheet)
    .overlay(Rectangle().stroke(Tokens.sheetInk, lineWidth: Tokens.Stroke.bold))
    .accessibilityElement(children: .combine)
  }

  private func line(for l: VersionLine) -> some View {
    VStack(alignment: .leading, spacing: Tokens.Space.hair) {
      HStack(alignment: .firstTextBaseline) {
        Text(l.sentence).font(.body).fixedSize(horizontal: false, vertical: true)
        Spacer(minLength: 8)
        if l.side == "none" {
          // A line with no side spans both columns.
          amountCell(amount(l), width: Self.column * 2)
        } else {
          amountCell(l.side == "right" || l.side == "both" ? amount(l) : "", width: Self.column)
          amountCell(l.side == "left" || l.side == "both" ? amount(l) : "", width: Self.column)
        }
      }
      if l.op == "shorten" && l.cut != "na" {
        Text(l.cut == "cut" ? T("s10.cutMark") : T("s10.noCut"))
          .font(.subheadline.weight(.heavy))
          .foregroundStyle(l.cut == "cut" ? Tokens.sheet : Tokens.sheetInk)
          .padding(.horizontal, Tokens.Space.m).padding(.vertical, Tokens.Space.tight)
          .background(l.cut == "cut" ? Tokens.sheetInk : Tokens.sheet)
          .overlay(Rectangle().stroke(Tokens.sheetInk, lineWidth: Tokens.Stroke.bold))
      }
    }
  }

  static let column: CGFloat = 84

  private func amountCell(_ text: String, width: CGFloat) -> some View {
    Text(text)
      .font(.system(.body, design: .monospaced).weight(.bold))
      .lineLimit(1)
      .minimumScaleFactor(0.7)
      .frame(width: width, alignment: .trailing)
  }

  private func amount(_ l: VersionLine) -> String {
    guard let nm = l.nm, let u = l.unit.flatMap(ChalkLogic.Unit.init(rawValue:)) else { return "" }
    return Units.amountText(nm, u)
  }

  static func time(_ stamp: String) -> String {
    let f = ISO8601DateFormatter()
    return f.date(from: stamp)?.formatted(date: .abbreviated, time: .shortened) ?? stamp
  }
}

/// S11. Close the ticket when the garment leaves. The amount is a note; the app takes no payment.
struct PickupScreen: View {
  @Environment(AppModel.self) private var app
  var ticketId: String
  @Binding var path: NavigationPath
  @State private var paid = ""
  @State private var remark = ""
  @State private var error = false

  var body: some View {
    let ticket = app.ticket(ticketId)
    let version = app.versions(ticketId).first { $0.id == ticket?.currentVersionId }
    let currency = version?.currency ?? app.shop?.currency ?? "CAD"
    let digits = Price.currencyDigits(currency)
    Form {
      Section {
        Text(ticket?.number ?? "").font(Tokens.Fonts.ticketNumber).monospaced()
        HStack {
          Text(T("s4.total"))
          Spacer()
          Text(Price.formatMoney(version?.totalMinor ?? 0, currency: currency)).monospacedDigit()
        }
      }
      Section(T("s11.paid")) {
        HStack(spacing: Tokens.Space.xs) {
          Text(Self.symbol(currency)).font(Tokens.Fonts.numberField).accessibilityHidden(true)
          TextField(T("s11.paid"), text: $paid).keyboardType(.decimalPad).font(Tokens.Fonts.numberField)
        }
        if error { Text(T("s11.err")).font(.footnote).foregroundStyle(Tokens.pinRed) }
      }
      Section(T("s7.remark")) {
        TextField(T("s7.remark"), text: $remark, axis: .vertical)
      }
      Section {
        Button(T("s11.now")) {
          guard let ticket else { return }
          let raw = paid.trimmingCharacters(in: .whitespaces)
          var minor: Int?
          if !raw.isEmpty {
            guard case .ok(let m) = Units.parsePriceField(raw, digits: digits) else {
              error = true
              return
            }
            minor = m
          }
          UINotificationFeedbackGenerator().notificationOccurred(.success)
          app.pickUp(ticket, paidMinor: minor, remark: remark)
          path = NavigationPath()
        }
        .buttonStyle(StitchButtonStyle())
        .listRowBackground(Color.clear)
      }
    }
    .scrollContentBackground(.hidden)
    .background(Tokens.paper)
    .navigationTitle(T("s11.title"))
    .navigationBarTitleDisplayMode(.inline)
    .onAppear {
      if paid.isEmpty { paid = ApproveScreen.plain(version?.totalMinor ?? 0, digits: digits) }
    }
  }

  /// The sign the total shows for this currency, so "Paid" reads the same as "Total".
  static func symbol(_ currency: String) -> String {
    let f = NumberFormatter()
    f.numberStyle = .currency
    f.locale = .current
    f.currencyCode = currency
    return f.currencySymbol ?? currency
  }
}
