import ChalkLogic
import SwiftUI

/// S18. Customer copy: what will be done, in the customer's language. The instructions are a fixed code table; a
/// language chip asks the model for the explanation beside it, and a failed explanation never hides the table.
struct CustomerCopyScreen: View {
  @Environment(AppModel.self) private var app
  var ticketId: String
  @State private var lang = CopyLang.en
  @State private var made: [CopyLang: CopyState] = [:]
  @State private var pdf: URL?
  /// 16.A4: the name goes on the copy only when switched on here, off each time this step opens.
  @State private var includeName = false
  @State private var sharing: SharedFile?

  struct SharedFile: Identifiable {
    var url: URL
    var id: String { url.path }
  }

  enum CopyState: Equatable {
    case writing
    case done(CopyResult)
  }

  var body: some View {
    if let ticket = app.ticket(ticketId) {
      content(ticket)
    } else {
      Notice(text: T("s4.error"), error: true).padding(Tokens.edge).background(Tokens.paper)
    }
  }

  private func content(_ ticket: Ticket) -> some View {
    let version = ticket.stale ? nil : app.versions(ticket.id).first { $0.id == ticket.currentVersionId }
    let (lines, sent) = copyLines(ticket, version)
    let card = CopyCard(number: ticket.number, due: DueText.short(ticket.dueDate, lang: lang, dict: app.copyTable.dict(lang)), approved: version != nil,
                        rows: app.copyTable.rows(lines, lang), dict: app.copyTable.dict(lang), lang: lang,
                        english: lines.map(\.sentence), state: lang == .en ? nil : made[lang],
                        customerName: includeName ? app.customer(ticket.customerRef)?.name : nil)
    return ScrollView {
      VStack(alignment: .leading, spacing: Tokens.gap) {
        HStack(spacing: Tokens.Space.m) {
          ForEach(CopyLang.allCases, id: \.self) { l in
            Chip(title: T("lang.\(l.rawValue)"), chosen: lang == l) { choose(l, sent) }
              .accessibilityIdentifier("lang-\(l.rawValue)")
          }
        }
        // The tailor's word for the label the card carries in the customer's language (22.1).
        if card.dict.checkNote != nil {
          Notice(text: T("s18.checkTranslation")).accessibilityIdentifier("copy-check-screen")
        }
        card
        if app.customer(ticket.customerRef) != nil {
          Toggle(T("s10.includeName"), isOn: $includeName)
            .frame(minHeight: Tokens.touch)
            .accessibilityIdentifier("include-name")
        }
        HStack(spacing: Tokens.gap) {
          Button(T("common.print")) { printCopy(card) }
            .buttonStyle(StitchButtonStyle())
            .accessibilityIdentifier("print-copy")
          // Spec C S18 controls "Print", "Share" (Platform: Same): the same card, as a PDF, through the share sheet.
          Button(T("common.share")) { sharing = card.pdf().map(SharedFile.init) }
            .buttonStyle(StitchButtonStyle(filled: false))
            .accessibilityIdentifier("share-copy")
        }
      }
      .padding(Tokens.edge)
    }
    .background(Tokens.paper)
    .navigationTitle(T("s18.title"))
    .navigationBarTitleDisplayMode(.inline)
    .sheet(item: $sharing) { ShareSheet(url: $0.url) }
  }

  /// The approved version's lines, or the open state's lines with their code built sentences; and the sentences that
  /// go to the model (a remark line has none).
  private func copyLines(_ ticket: Ticket, _ version: Version?) -> ([CopyLine], [String]) {
    if let version {
      let lines = version.lines.map {
        CopyLine(part: $0.part, side: $0.side, op: $0.op, kind: $0.kind, nm: $0.nm, unit: $0.unit, cut: $0.cut, sentence: $0.sentence)
      }
      return (lines, version.lines.filter { ($0.remark ?? "").isEmpty }.map(\.sentence))
    }
    let s = Sentences(app.rules)
    let state = app.currentState(ticket.id).lines
    let lines = state.map {
      CopyLine(part: $0.part, side: $0.side.rawValue, op: $0.op, kind: $0.kind.rawValue, nm: $0.nm, unit: $0.unit == "none" ? nil : $0.unit,
               cut: nil, sentence: s.sentence($0))
    }
    return (lines, zip(state, lines).filter { ($0.0.remark ?? "").isEmpty }.map(\.1.sentence))
  }

  private func choose(_ l: CopyLang, _ sentences: [String]) {
    lang = l
    guard l != .en, made[l] == nil, !sentences.isEmpty else { return }
    made[l] = .writing
    Task {
      let r = await app.copy.makeCopy(sentences, l)
      made[l] = .done(r)
    }
  }

  /// Print counts print_start, then print_end or print_fail, as the web does; a cancel counts nothing more.
  @MainActor
  private func printCopy(_ card: CopyCard) {
    app.printStarted()
    guard let url = card.pdf() else {
      app.printDone(.failed)
      return
    }
    let controller = UIPrintInteractionController.shared
    let info = UIPrintInfo.printInfo()
    info.outputType = .grayscale
    info.jobName = url.deletingPathExtension().lastPathComponent
    controller.printInfo = info
    controller.printingItem = url
    controller.present(animated: true) { _, done, error in app.printDone(PrintOutcome(completed: done, error: error)) }
  }
}

extension CopyCard {
  /// The copy as a PDF, the same card as on screen, for Print and Share (16.A4: before approval it says "Not approved.").
  @MainActor
  func pdf() -> URL? {
    let renderer = ImageRenderer(content: frame(width: Tokens.Size.pdfWidth).padding(Tokens.Space.pdfMargin).background(Tokens.sheet))
    let url = FileManager.default.temporaryDirectory.appendingPathComponent("Customer copy \(number).pdf")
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
    return ok ? url : nil
  }
}

/// The system share sheet for one file.
struct ShareSheet: UIViewControllerRepresentable {
  var url: URL
  func makeUIViewController(context: Context) -> UIActivityViewController { UIActivityViewController(activityItems: [url], applicationActivities: nil) }
  func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}

/// The copy itself, the same on screen and on paper.
struct CopyCard: View {
  var number: String
  var due: String
  var approved: Bool
  var rows: [CopyRow]
  var dict: CopyDict
  var lang: CopyLang
  var english: [String]
  var state: CustomerCopyScreen.CopyState?
  var customerName: String? = nil

  private var langName: String { CopyService.language[lang] ?? "" }

  var body: some View {
    CardBox {
      Text(dict.fixed["title"] ?? "").font(Tokens.Fonts.section).foregroundStyle(Tokens.ink)
      Text("\(dict.fixed["number"] ?? "") \(number) · \(dict.fixed["ready"] ?? "") \(due)").foregroundStyle(Tokens.ink)
      if let customerName { Text(customerName).foregroundStyle(Tokens.ink).accessibilityIdentifier("copy-customer-name") }
      if !approved { Text(dict.fixed["notApproved"] ?? "").foregroundStyle(Tokens.pinRed) }
      // Spec C line 3383: no person has reviewed this translation yet, so the paper says so in its own language.
      if let check = dict.checkNote { Text(check).font(Tokens.small.weight(.semibold)).foregroundStyle(Tokens.pinRed).accessibilityIdentifier("copy-check") }
      Grid(alignment: .leading, horizontalSpacing: Tokens.Space.m, verticalSpacing: Tokens.Space.s) {
        GridRow {
          ForEach(["part", "action", "side", "amount"], id: \.self) { k in
            Text(dict.fields[k] ?? "").font(Tokens.small.weight(.semibold))
          }
        }
        Divider()
        ForEach(Array(rows.enumerated()), id: \.offset) { _, r in
          GridRow {
            Text(r.part)
            Text(r.op)
            Text(r.side)
            Text(r.amount).monospacedDigit()
          }
          if let w = r.warning {
            Text(w).foregroundStyle(Tokens.pinRed).gridCellColumns(4)
          }
        }
      }
      .font(Tokens.small)
      .foregroundStyle(Tokens.ink)
      .accessibilityIdentifier("copy-table")
      explanation
    }
  }

  @ViewBuilder private var explanation: some View {
    if case let .done(.ok(sentences, device)) = state {
      VStack(alignment: .leading, spacing: Tokens.Space.s) {
        ForEach(Array(sentences.enumerated()), id: \.offset) { _, s in Text(s).foregroundStyle(Tokens.ink) }
      }
      .accessibilityIdentifier("copy-explained")
      if device { Text(T("s18.deviceNote")).font(Tokens.small).foregroundStyle(Tokens.pinRed) }
    } else if lang != .en {
      VStack(alignment: .leading, spacing: Tokens.Space.s) {
        ForEach(Array(english.enumerated()), id: \.offset) { _, s in Text(s).font(Tokens.small).foregroundStyle(Tokens.inkSoft) }
      }
      switch state {
      case .writing:
        HStack(spacing: Tokens.Space.s) {
          ProgressView()
          Text(T("s18.writing", ["language": langName]))
        }
        .font(Tokens.small).foregroundStyle(Tokens.ink)
        .accessibilityIdentifier("copy-writing")
      case .done(.failed):
        // Spec 16.A6 (line 3418): only the explanation can fail. The fixed translated table above stays at full size.
        // The language stays passed, so the line reads right before and after the shared words drop {language}.
        Text(T("s18.failed", ["language": langName])).font(Tokens.small).foregroundStyle(Tokens.pinRed).accessibilityIdentifier("copy-failed")
      case .done(.needsSignal):
        Text(T("s18.needsSignal")).font(Tokens.small).foregroundStyle(Tokens.inkSoft)
      default:
        EmptyView()
      }
    }
  }
}
