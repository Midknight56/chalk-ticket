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
  @State private var pdfRequest = UUID()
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
    let outOfDate = app.paperOutOfDate(ticket, version)
    let secondReader = app.secondReaderStatus(ticket.id, version)
    let sheet = PaperSheet(version: version, outOfDate: outOfDate, checkedAt: checkedAt,
                           customerName: includeName ? app.customer(ticket.customerRef)?.name : nil,
                           secondReader: secondReader)
    return ScrollView {
      VStack(alignment: .leading, spacing: Tokens.gap) {
        sheet
        if app.approvedOffline(ticket.id, version.id) {
          Text(T("s10.offlineApproval")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.pinRed).accessibilityIdentifier("s10:offlineApproval")
        }
        if pdfFailed {
          Notice(text: T("s10.error"), error: true)
          Button(T("common.tryAgain")) { makePdf(ticket, version) }.buttonStyle(StitchButtonStyle(filled: false))
        }
        if app.customer(ticket.customerRef) != nil {
          Toggle(T("s10.includeName"), isOn: $includeName)
            .frame(minHeight: Tokens.touch)
            .accessibilityIdentifier("include-name")
            .onChange(of: includeName) { _, _ in makePdf(ticket, version) }
        }
        NavigationLink(T("s9.copy"), value: Route.copy(ticketId: ticket.id)).buttonStyle(StitchButtonStyle(filled: false))
          .accessibilityIdentifier("open-copy")
      }
      .padding(Tokens.edge)
    }
    .background(Tokens.paper)
    .pinnedBar {
      // The board: Print is the stitched button; Save as PDF and the next state sit under it.
      if outOfDate {
        NavigationLink(T("s10.approveAgain"), value: Route.approve(ticketId: ticket.id)).buttonStyle(StitchButtonStyle())
      }
      Button(T("common.print")) { printPage(ticket, version) }
        .buttonStyle(StitchButtonStyle(filled: !outOfDate))
        .disabled(outOfDate)
        .accessibilityIdentifier("print")
      // The sheet's own out of date band may be scrolled away; the reason sits under the greyed Print too.
      if outOfDate { WhyLine(text: T("s10.outOfDate")) }
      ButtonPair {
        if let pdf {
          ShareLink(item: pdf) { Text(T("s10.pdf")) }.buttonStyle(StitchButtonStyle(filled: false)).disabled(outOfDate)
        }
      } second: {
        if !outOfDate { stateButton(ticket) }
      }
    }
    .taskHeader("\(T("s10.title")) \(version.ticketSnapshot.number)")
    .onAppear {
      checkedAt = Date()
      makePdf(ticket, version)
    }
    .onChange(of: secondReader) { _, _ in makePdf(ticket, version) }
  }

  @ViewBuilder
  private func stateButton(_ ticket: Ticket) -> some View {
    switch ticket.state {
    case .approved:
      Button(T("s10.startWork")) { app.setState(ticket, .inWork) }.buttonStyle(StitchButtonStyle(filled: false))
    case .inWork:
      Button(T("s10.markReady")) { app.setState(ticket, .ready) }.buttonStyle(StitchButtonStyle(filled: false))
    case .ready:
      NavigationLink(T("s10.pickedUp"), value: Route.pickup(ticketId: ticket.id)).buttonStyle(StitchButtonStyle(filled: false))
    default:
      EmptyView()
    }
  }

  /// The shared job ticket page (C12) as A6 PDF pages in the caches folder, for Share.
  @MainActor
  private func makePdf(_ ticket: Ticket, _ version: Version) {
    let request = UUID()
    pdfRequest = request
    pdf = nil
    pdfFailed = false
    let url = FileManager.default.temporaryDirectory.appendingPathComponent("Ticket \(version.ticketSnapshot.number) v\(version.n).pdf")
    guard let html = app.ticketHtml(ticket, version, includeName: includeName, checked: checkedAt) else {
      pdfFailed = true
      return
    }
    TicketPrint.pdf(html, to: url, shouldWrite: { pdfRequest == request }) { made in
      guard pdfRequest == request else { return }
      pdf = made
      pdfFailed = made == nil
    }
  }

  /// Print, counted (4h): the filled shared page goes to the print system.
  private func printPage(_ ticket: Ticket, _ version: Version) {
    app.printTicket(ticket, version, includeName: includeName, checked: checkedAt)
  }
}

/// The job ticket itself: clear at arm's length, black on white, the same on screen and on paper.
struct PaperSheet: View {
  var version: Version
  var outOfDate: Bool
  var checkedAt: Date
  var customerName: String?
  var secondReader: String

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
          .font(Tokens.text(.headline, .heavy))
          .foregroundStyle(.white)
          .frame(maxWidth: .infinity, alignment: .leading)
          .padding(Tokens.Space.row)
          .background(Tokens.pinRed)
      }
      let s = version.ticketSnapshot
      HStack(alignment: .firstTextBaseline) {
        Text(s.number).font(Tokens.Fonts.paperNumber).lineLimit(1).minimumScaleFactor(0.5)
        Spacer(minLength: Tokens.Space.m)
        VStack(alignment: .trailing) {
          Text(T("fixed.ready")).font(Tokens.text(.caption, .semibold))
          Text(DueText.short(s.dueDate)).font(Tokens.text(.title3, .bold))
          if s.rush { Text("Rush").font(Tokens.text(.subheadline, .heavy)) }
        }
      }
      Text([Garment(rawValue: s.garment)?.title ?? s.garment, s.label].filter { !$0.isEmpty }.joined(separator: ", "))
        .font(Tokens.text(.title3, .semibold))
      if let customerName { Text(customerName).font(Tokens.text(.subheadline)).accessibilityIdentifier("paper-customer-name") }
      Rectangle().fill(Tokens.sheetInk).frame(height: Tokens.Size.paperRule)
      Text(T("fixed.title")).font(Tokens.text(.headline))
      HStack {
        Spacer()
        Text(T("s10.right")).font(Tokens.text(.caption, .bold)).frame(width: Self.column, alignment: .trailing)
        Text(T("s10.left")).font(Tokens.text(.caption, .bold)).frame(width: Self.column, alignment: .trailing)
      }
      ForEach(groups) { g in
        VStack(alignment: .leading, spacing: Tokens.Space.s) {
          Text((Words.shared?.parts[g.part]?.shown ?? g.part).capitalizedFirst).font(Tokens.text(.headline))
          ForEach(g.lines) { line(for: $0) }
        }
        .padding(.vertical, Tokens.Space.xs)
        Rectangle().fill(Tokens.sheetRule).frame(height: Tokens.Size.hairRule)
      }
      if !version.remarks.isEmpty {
        Text(T("s10.notes")).font(Tokens.text(.headline))
        ForEach(Array(version.remarks.enumerated()), id: \.offset) { _, r in Text(r) }
      }
      HStack {
        Text(T("s4.total")).font(Tokens.text(.headline))
        Spacer()
        Text(Price.formatMoney(version.totalMinor, currency: version.currency)).font(Tokens.text(.headline).monospaced())
      }
      VStack(alignment: .leading, spacing: Tokens.Space.tight) {
        Text(T("s10.version", ["n": "\(version.n)", "code": version.code])).font(Tokens.text(.body, .bold).monospaced())
        Text(T("s10.approvedAt", ["time": Self.time(version.approvedAt)]))
        if version.customerAgreedAt == nil { Text(T("s10.noAgreement")) }
        Text(AppModel.secondReaderTicketWords(secondReader))
        Text(T("s10.lastChecked", ["time": checkedAt.formatted(date: .abbreviated, time: .shortened)]))
      }
      .font(Tokens.text(.footnote))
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
        Text(l.sentence).font(Tokens.text(.body)).fixedSize(horizontal: false, vertical: true)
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
          .font(Tokens.text(.subheadline, .heavy))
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
      .font(Tokens.text(.body, .bold).monospaced())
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
        if error { Text(T("s11.err")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.pinRed) }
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
    .taskHeader(T("s11.title"))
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
