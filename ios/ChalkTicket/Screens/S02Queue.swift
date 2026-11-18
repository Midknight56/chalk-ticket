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

  private var shown: [Ticket] {
    let q = search.trimmingCharacters(in: .whitespaces).lowercased()
    return app.tickets.filter { filter.holds($0.state) }
      .filter { q.isEmpty || $0.number.lowercased().contains(q) || $0.label.lowercased().contains(q) }
  }

  var body: some View {
    NavigationStack(path: $path) {
      VStack(spacing: Tokens.Space.none) {
        TopBar(title: T("s2.title"), showGate: showGate)
        ScrollView {
          VStack(alignment: .leading, spacing: Tokens.gap) {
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
            TextField(T("s2.search"), text: $search, prompt: Text(T("s2.search")).foregroundStyle(Tokens.inkSoft))
              .textInputAutocapitalization(.characters)
              .padding(.horizontal, Tokens.Space.l).frame(minHeight: Tokens.touch)
              .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
              .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
              .accessibilityLabel(T("s2.search"))
            Button(T("s2.new")) { newTicket = true }.buttonStyle(StitchButtonStyle())
            if app.tickets.isEmpty {
              emptyState
            } else if shown.isEmpty, !search.isEmpty {
              // Search reads only the tickets saved on this device, as Android says with no signal.
              Notice(text: T("s2.searchOffline"))
            }
            ForEach(shown) { ticket in
              NavigationLink(value: ticket.id) { TicketCard(ticket: ticket) }
                .buttonStyle(.plain)
                .contextMenu {
                  if ticket.state == .inWork { Button(T("s2.markReady")) { var t = ticket; t.state = .ready; app.saveTicket(t) } }
                  Button(T("s2.cancelTicket"), role: .destructive) { cancelling = ticket }
                }
            }
          }
          .padding(Tokens.edge)
        }
        .refreshable { app.reload() }
      }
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

  private var emptyState: some View {
    VStack(spacing: Tokens.gap) {
      Image(systemName: Tokens.Icon.ticket).font(Tokens.Fonts.emptyIcon).foregroundStyle(Tokens.ink).accessibilityHidden(true)
      Text(T("s2.empty"))
        .font(Tokens.Fonts.section).foregroundStyle(Tokens.ink).multilineTextAlignment(.center)
    }
    .frame(maxWidth: .infinity)
    .padding(.vertical, Tokens.Space.section)
  }
}

/// One ticket card on the queue.
struct TicketCard: View {
  @Environment(AppModel.self) private var app
  var ticket: Ticket

  var body: some View {
    CardBox {
      HStack(alignment: .firstTextBaseline, spacing: Tokens.gap) {
        Text(ticket.number).font(Tokens.Fonts.numberCard).monospaced().foregroundStyle(Tokens.ink)
        GarmentIcon(garment: ticket.garment, size: Tokens.Size.headerIcon)
        Spacer(minLength: 0)
        if ticket.openPins > 0 {
          HStack(spacing: Tokens.Space.xs) { PinIcon(); Text("\(ticket.openPins)").foregroundStyle(Tokens.pinRed) }
        }
      }
      if !ticket.label.isEmpty { Text(ticket.label).foregroundStyle(Tokens.ink) }
      HStack(spacing: Tokens.gap) {
        Text(DueText.short(ticket.dueDate))
          .foregroundStyle(Dates.isOverdue(due: ticket.dueDate, state: ticket.state.rawValue) ? Tokens.pinRed : Tokens.ink)
        Text(ticket.state.word).font(.subheadline.weight(.semibold)).foregroundStyle(Tokens.ink)
        if ticket.stale {
          Text(T("s2.outOfDate")).font(.caption.weight(.bold)).foregroundStyle(Tokens.pinRed)
            .padding(Tokens.Space.xs).overlay(RoundedRectangle(cornerRadius: Tokens.Radius.small).stroke(Tokens.pinRed, lineWidth: Tokens.Stroke.mid))
        }
      }
    }
    .accessibilityElement(children: .combine)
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
}
