import ChalkLogic
import SwiftUI

/// S2. Every open ticket by due date, and "New ticket".
struct QueueScreen: View {
  @Environment(AppModel.self) private var app
  var showGate: () -> Void
  @State private var filter = Filter.all
  @State private var search = ""
  @State private var newTicket = false
  @State private var path = NavigationPath()
  @State private var cancelling: Ticket?
  @State private var loaded = QueuePage.size
  @State private var all = false

  enum Filter: String, CaseIterable {
    case toRead, toApprove, toSew, ready, all

    var title: String { T("s2.filter.\(rawValue)") }

    func holds(_ s: TicketState) -> Bool {
      switch self {
      case .toRead: s == .draft
      case .toApprove: s == .fitted
      case .toSew: s == .approved || s == .inWork
      case .ready: s == .ready
      case .all: TicketState.open.contains(s)
      }
    }
  }

  private var page: QueuePage { QueuePage(tickets: app.tickets, holds: filter.holds, search: search, shown: loaded, all: all) }
  private var shown: [Ticket] { page.list }
  private var typed: Bool { !search.trimmingCharacters(in: .whitespaces).isEmpty }

  var body: some View {
    NavigationStack(path: $path) {
      VStack(spacing: Tokens.Space.none) {
        ScrollView {
          FlowPage {
          VStack(alignment: .leading, spacing: Tokens.gap) {
            // The board: the search field and New ticket share a row; at narrow widths New ticket goes under it.
            ViewThatFits(in: .horizontal) {
              HStack(spacing: Tokens.Space.l) { searchField; newButton.fixedSize() }
              VStack(spacing: Tokens.Space.l) { searchField; newButton }
            }
            ScrollView(.horizontal, showsIndicators: false) {
              HStack(spacing: Tokens.gap) {
                ForEach(Filter.allCases, id: \.self) { f in Chip(title: f.title, chosen: filter == f) { filter = f } }
              }
              .padding(.trailing, Tokens.Space.section)
            }
            .overlay(alignment: .trailing) {
              // A fade at the right edge shows the row scrolls.
              LinearGradient(colors: [Tokens.paper.opacity(0), Tokens.paper], startPoint: .leading, endPoint: .trailing)
                .frame(width: Tokens.Size.edgeFade).allowsHitTesting(false)
            }
            if app.tickets.isEmpty {
              emptyState
            } else if typed, all, !app.signal.isOnline {
              // Search all with no signal reads only the tickets saved on this device.
              Notice(text: T("s2.searchOffline"))
            }
            if !shown.isEmpty {
              // One card holds the rows, with soft rules between them.
              VStack(spacing: Tokens.Space.none) {
                ForEach(Array(shown.enumerated()), id: \.element.id) { i, ticket in
                  if i > 0 { Tokens.lineSoft.frame(height: Tokens.Stroke.thin) }
                  NavigationLink(value: ticket.id) { TicketCard(ticket: ticket) }
                    .buttonStyle(.plain)
                    .contextMenu {
                      if ticket.state == .inWork { Button(T("s2.markReady")) { var t = ticket; t.state = .ready; app.saveTicket(t) } }
                      Button(T("s2.cancelTicket"), role: .destructive) { cancelling = ticket }
                    }
                }
              }
              .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
              .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.lineSoft, lineWidth: Tokens.Stroke.thin))
              .clipShape(RoundedRectangle(cornerRadius: Tokens.corner))
            }
            if page.more {
              Button(T("s2.loadMore")) { loaded += QueuePage.size }
                .buttonStyle(StitchButtonStyle(filled: false)).accessibilityIdentifier("s2:loadMore")
            }
            if typed, !all {
              Button(T("s2.searchAll")) {
                all = true
                Task { await app.searchAccount(search) }
              }
              .buttonStyle(StitchButtonStyle(filled: false)).accessibilityIdentifier("s2:searchAll")
            }
          }
          }
        }
        .refreshable { app.reload() }
      }
      .tabHeader(T("s2.title"), showGate: showGate)
      .background(Tokens.paper)
      .toolbar(.hidden, for: .navigationBar)
      .workRoutes($path, showGate: showGate)
      .sheet(isPresented: $newTicket) {
        NewTicketScreen { saved, writeNote in
          newTicket = false
          if let saved {
            path.append(saved.id)
            if writeNote { path.append(Route.note(ticketId: saved.id, fittingId: nil)) }
          }
        }
      }
      .confirmationDialog(cancelling.map { T("s4.cancelAsk", ["number": $0.number]) } ?? "", isPresented: Binding(
        get: { cancelling != nil }, set: { if !$0 { cancelling = nil } }), titleVisibility: .visible) {
        Button(T("common.yes"), role: .destructive) { if let t = cancelling { app.cancelTicket(t) }; cancelling = nil }
        Button(T("common.no"), role: .cancel) { cancelling = nil }
      }
    }
    .onAppear {
      if path.isEmpty, let first = app.tickets.first, let screen = Launch.screen {
        Launch.open(screen, ticket: first, app: app, path: &path)
      }
      if Launch.screen == "S3" { newTicket = true }
    }
  }

  private var searchField: some View {
    HStack(spacing: Tokens.Space.m) {
      SymbolIcon(Tokens.Icon.search).foregroundStyle(Tokens.inkSoft)
      // The words wrap at the largest text sizes, so the placeholder is never cut off. Return ends the entry, not a line.
      TextField(T("s2.search"), text: $search, prompt: Text(T("s2.search")).foregroundStyle(Tokens.inkSoft), axis: .vertical)
        .lineLimit(1...3)
        .textInputAutocapitalization(.characters)
        .submitLabel(.search)
        .accessibilityLabel(T("s2.search"))
        .onChange(of: search) { _, new in
          all = false
          if new.contains("\n") { search = new.replacingOccurrences(of: "\n", with: ""); UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil) }
        }
    }
    .padding(.horizontal, Tokens.Space.l).frame(minHeight: Tokens.Size.stitchButton)
    .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
    .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.bold))
  }

  private var newButton: some View {
    Button { newTicket = true } label: { IconLabel(T("s2.new"), icon: Tokens.Icon.add) }
      .buttonStyle(StitchButtonStyle())
  }

  private var emptyState: some View {
    VStack(spacing: Tokens.gap) {
      SymbolIcon(Tokens.Icon.ticket, scale: Tokens.IconSize.tour).foregroundStyle(Tokens.ink).accessibilityHidden(true)
      Text(T("s2.empty"))
        .font(Tokens.Fonts.section).foregroundStyle(Tokens.ink).multilineTextAlignment(.center)
    }
    .frame(maxWidth: .infinity)
    .padding(.vertical, Tokens.Space.section)
  }
}

/// One queue row, as the board: the garment tile, the number, the label and the due date, and the state chip at the
/// right.
struct TicketCard: View {
  @Environment(AppModel.self) private var app
  var ticket: Ticket

  var body: some View {
    let late = Dates.isOverdue(due: ticket.dueDate, state: ticket.state.rawValue)
    // Wide: the chip sits at the right. Narrow or large text: it drops under the words, so the words keep the width.
    ViewThatFits(in: .horizontal) {
      rowBody(late, chipBeside: true)
      rowBody(late, chipBeside: false)
    }
    .padding(Tokens.Space.l)
    .frame(maxWidth: .infinity, alignment: .leading)
    .contentShape(Rectangle())
    .accessibilityElement(children: .combine)
  }

  /// Narrow: the chip goes under the whole row. Beside the tile and the words it set the row's least width, and at the
  /// largest text on a 320 point phone that was wider than the screen, so the page lost its side margins.
  @ViewBuilder private func rowBody(_ late: Bool, chipBeside: Bool) -> some View {
    if chipBeside {
      rowContent(late, chipBeside: true)
    } else {
      VStack(alignment: .leading, spacing: Tokens.Space.m) {
        rowContent(late, chipBeside: false)
        StateChip(state: ticket.state)
      }
    }
  }

  private func rowContent(_ late: Bool, chipBeside: Bool) -> some View {
    HStack(alignment: .center, spacing: Tokens.Space.l) {
      GarmentIcon(garment: ticket.garment, size: Tokens.Size.headerIcon)
        .frame(width: Tokens.Size.rowTile, height: Tokens.Size.rowTile)
        .background(RoundedRectangle(cornerRadius: Tokens.Radius.box).fill(Tokens.paper))
        .overlay(RoundedRectangle(cornerRadius: Tokens.Radius.box).stroke(Tokens.lineSoft, lineWidth: Tokens.Stroke.thin))
      VStack(alignment: .leading, spacing: Tokens.Space.xs) {
        HStack(spacing: Tokens.Space.m) {
          Text(ticket.number).font(Tokens.Fonts.numberCard).foregroundStyle(Tokens.ink)
          if ticket.openPins > 0 {
            HStack(spacing: Tokens.Space.xs) { PinIcon(); Text("\(ticket.openPins)").foregroundStyle(Tokens.pinRed) }
          }
        }
        if ticket.stale {
          Text(T("s2.outOfDate")).font(Tokens.text(.caption, .bold)).foregroundStyle(Tokens.pinRed)
            .padding(.horizontal, Tokens.Space.xs)
            .overlay(RoundedRectangle(cornerRadius: Tokens.Radius.small).stroke(Tokens.pinRed, lineWidth: Tokens.Stroke.mid))
        }
        if !ticket.label.isEmpty { Text(ticket.label).foregroundStyle(Tokens.ink) }
        HStack(spacing: Tokens.Space.xs) {
          if late { SymbolIcon(Tokens.Icon.late, scale: Tokens.IconSize.chip) }
          Text(DueText.short(ticket.dueDate))
        }
        .font(Tokens.text(.footnote, late ? .semibold : nil))
        .foregroundStyle(late ? Tokens.pinRed : Tokens.inkSoft)
      }
      if chipBeside {
        Spacer(minLength: 0)
        StateChip(state: ticket.state)
      }
    }
  }
}

/// The state chip on a queue row: Ready is green, To approve is tape, Approved is outlined, To read is dashed.
struct StateChip: View {
  var state: TicketState

  var body: some View {
    let (fg, bg, icon): (Color, Color, String?) = switch state {
    case .ready: (Tokens.leaf, Tokens.leafWash, Tokens.Icon.check)
    case .fitted: (Tokens.onTape, Tokens.tape, Tokens.Icon.arrow)
    case .approved: (Tokens.ink, .clear, Tokens.Icon.approved)
    case .draft: (Tokens.inkSoft, .clear, Tokens.Icon.edit)
    default: (Tokens.ink, .clear, nil)
    }
    HStack(spacing: Tokens.Space.xs) {
      if let icon { SymbolIcon(icon, scale: Tokens.IconSize.chip) }
      Text(state.word)
    }
    .font(Tokens.text(.footnote, .semibold))
    .foregroundStyle(fg)
    .fixedSize()
    .padding(.horizontal, Tokens.Space.row)
    .padding(.vertical, Tokens.Space.xs)
    .background(Capsule().fill(bg))
    .overlay {
      switch state {
      case .draft: Capsule().strokeBorder(Tokens.inkSoft, style: StrokeStyle(lineWidth: Tokens.Stroke.mid, dash: [4, 3]))
      case .ready, .fitted: EmptyView()
      default: Capsule().strokeBorder(Tokens.ink, lineWidth: Tokens.Stroke.mid)
      }
    }
  }
}

enum DueText {
  /// "Fri 20 Nov".
  static func short(_ day: String) -> String {
    guard let date = Dates.date(day) else { return day }
    let f = DateFormatter()
    f.locale = Locale(identifier: "en_US_POSIX")
    f.dateFormat = "EEE d MMM"
    return f.string(from: date)
  }

  /// The customer copy's ready date in the copy's own language: "jue, 19 nov" and "jeu. 19 nov.". English stays
  /// "Thu 19 Nov".
  /// The customer copy's due date from the copy file's own shape and lists (weekdays Monday first), the same as web
  /// `copyDue` and Android. A file with no lists falls back to the language's own short date.
  static func short(_ day: String, lang: CopyLang, dict: CopyDict) -> String {
    let p = day.split(separator: "-").compactMap { Int($0) }
    guard lang != .en, let shape = dict.date, let wd = dict.weekdays, let mo = dict.months, wd.count == 7, mo.count == 12,
          p.count == 3, (1...12).contains(p[1]) else { return short(day, lang: lang) }
    var cal = Calendar(identifier: .gregorian)
    cal.timeZone = TimeZone(identifier: "UTC")!
    guard let date = cal.date(from: DateComponents(year: p[0], month: p[1], day: p[2])) else { return short(day, lang: lang) }
    let weekday = (cal.component(.weekday, from: date) + 5) % 7
    return shape.replacingOccurrences(of: "{weekday}", with: wd[weekday]).replacingOccurrences(of: "{d}", with: "\(p[2])")
      .replacingOccurrences(of: "{month}", with: mo[p[1] - 1])
  }

  static func short(_ day: String, lang: CopyLang) -> String {
    guard lang != .en, let date = Dates.date(day) else { return short(day) }
    let f = DateFormatter()
    f.locale = Locale(identifier: lang.rawValue)
    f.setLocalizedDateFormatFromTemplate("EEEdMMM")
    return f.string(from: date)
  }
}
