import ChalkLogic
import SwiftUI

/// S4. Everything about one garment: what is to be done now, where it came from, and what is approved.
struct TicketScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(\.dismiss) private var dismiss
  var ticketId: String
  var showGate: () -> Void
  @State private var editing = false
  @State private var askCancel = false
  @State private var linked: String?

  var body: some View {
    if let ticket = app.ticket(ticketId) {
      content(ticket)
    } else {
      VStack(spacing: Tokens.gap) {
        Notice(text: T("s4.error"), error: true)
        Button(T("s4.backToQueue")) { dismiss() }.buttonStyle(StitchButtonStyle())
      }
      .padding(Tokens.edge)
      .background(Tokens.paper)
    }
  }

  private func content(_ ticket: Ticket) -> some View {
    let fittings = app.fittings(ticket.id)
    let versions = app.versions(ticket.id)
    let draft = fittings.last { $0.status == "draft" }
    let closed = ticket.state == .pickedUp || ticket.state == .cancelled
    let state = app.currentState(ticket.id)
    return ScrollView {
      VStack(alignment: .leading, spacing: Tokens.Space.xl) {
        header(ticket)
        if ticket.stale {
          CardBox { Notice(text: T("pin.R13"), error: true) }
        }
        GarmentMap(garment: ticket.garment, marked: Set(state.lines.map(\.part)))
        SectionTitle(text: T("s4.now"))
        nowSection(ticket, fittings: fittings, draft: draft, closed: closed)
        SectionTitle(text: T("s4.fittings"))
        if fittings.isEmpty {
          Text(T("s4.empty")).foregroundStyle(Tokens.inkSoft)
        }
        ForEach(fittings, id: \.id) { f in
          NavigationLink(value: f.status == "draft" ? Route.note(ticketId: ticket.id, fittingId: f.id)
            : Route.review(ticketId: ticket.id, fittingId: f.id)) {
            RowBox {
              Text(T("s4.fittingRow", ["n": "\(f.seq)"])).font(.headline)
              Spacer()
              Text(f.status == "draft" ? T("state.draft") : T("s4.lineCount", ["n": "\(f.lines.filter { $0.status != "rejected" }.count)"]))
                .font(.subheadline)
            }
          }
          .buttonStyle(.plain)
        }
        if fittings.filter({ $0.status == "confirmed" }).count >= 2 {
          NavigationLink(T("s4.compare"), value: Route.compare(ticketId: ticket.id)).buttonStyle(StitchButtonStyle(filled: false))
        }
        SectionTitle(text: T("s4.ticket"))
        if versions.isEmpty { Text(T("fixed.notApproved")).foregroundStyle(Tokens.inkSoft) }
        ForEach(versions.reversed()) { v in
          NavigationLink(value: Route.paper(ticketId: ticket.id, versionId: v.id)) {
            RowBox {
              Text(T("s10.version", ["n": "\(v.n)", "code": v.code])).font(Tokens.Fonts.numberSmall)
              Spacer()
              Text(v.id == ticket.currentVersionId && !ticket.stale ? T("s4.versionCurrent", ["n": "\(v.n)"])
                : T("s4.versionOld", ["n": "\(v.n)"]))
                .font(.subheadline)
                .foregroundStyle(v.id == ticket.currentVersionId && !ticket.stale ? Tokens.leaf : Tokens.pinRed)
            }
          }
          .buttonStyle(.plain)
        }
        SectionTitle(text: T("s4.price"))
        priceSection(ticket, versions: versions)
      }
      .padding(Tokens.edge)
    }
    .background(Tokens.paper)
    .navigationTitle("\(T("s10.title")) \(ticket.number)")
    .navigationBarTitleDisplayMode(.inline)
    .toolbar {
      ToolbarItem(placement: .primaryAction) {
        Menu {
          Button(T("s4.menu.editGarment")) { editing = true }
          if !closed { Button(T("s4.menu.cancel"), role: .destructive) { askCancel = true } }
        } label: {
          Image(systemName: Tokens.Icon.more).frame(minWidth: Tokens.touch, minHeight: Tokens.touch)
        }
        .accessibilityLabel("More")
      }
    }
    .sheet(isPresented: $editing) {
      NewTicketScreen(editing: ticket) { _, _ in editing = false }
    }
    .navigationDestination(item: $linked) { TicketScreen(ticketId: $0, showGate: showGate) }
    .confirmationDialog(T("s4.cancelAsk", ["number": ticket.number]), isPresented: $askCancel, titleVisibility: .visible) {
      Button(T("common.yes"), role: .destructive) { app.cancelTicket(ticket); dismiss() }
      Button(T("common.no"), role: .cancel) {}
    }
  }

  @ViewBuilder
  private func nowSection(_ ticket: Ticket, fittings: [Fitting], draft: Fitting?, closed: Bool) -> some View {
    if closed {
      if ticket.state == .cancelled && fittings.isEmpty {
        Button(T("s4.openAgain")) { app.setState(ticket, .draft) }.buttonStyle(StitchButtonStyle())
      } else {
        Text(ticket.state.word).foregroundStyle(Tokens.ink)
        if ticket.state == .pickedUp {
          Button(T("s4.startAnother")) { startAnother(ticket) }.buttonStyle(StitchButtonStyle())
        }
      }
    } else {
      if let draft {
        NavigationLink(T("s4.resume"), value: Route.note(ticketId: ticket.id, fittingId: draft.id))
          .buttonStyle(StitchButtonStyle())
      } else if fittings.count < app.rules.limits.fittingsPerTicket {
        NavigationLink(T("s4.newFitting"), value: Route.note(ticketId: ticket.id, fittingId: nil))
          .buttonStyle(StitchButtonStyle(filled: fittings.isEmpty || ticket.state != .fitted))
      }
      if draft == nil && fittings.contains(where: { $0.status == "confirmed" })
        && (ticket.state == .fitted || ticket.stale) {
        NavigationLink(T("s4.approve"), value: Route.approve(ticketId: ticket.id)).buttonStyle(StitchButtonStyle())
      }
      if let id = ticket.currentVersionId, !ticket.stale {
        NavigationLink(T("s10.title"), value: Route.paper(ticketId: ticket.id, versionId: id))
          .buttonStyle(StitchButtonStyle(filled: false))
      }
    }
  }

  /// "Start another fitting" on a picked up ticket: a linked ticket for the garment as it is now.
  private func startAnother(_ ticket: Ticket) {
    var t = app.makeTicket(number: app.newNumber(), garment: ticket.garment, label: ticket.label, due: Dates.defaultDue(),
                           rush: false, customerRef: ticket.customerRef)
    t.previousTicketId = ticket.id
    if app.saveTicket(t) { linked = t.id }
  }

  @ViewBuilder
  private func priceSection(_ ticket: Ticket, versions: [Version]) -> some View {
    if let v = versions.first(where: { $0.id == ticket.currentVersionId }) {
      VStack(alignment: .leading, spacing: Tokens.Space.xs) {
        moneyRow(T("s4.subtotal"), v.subtotalMinor, v.currency)
        if v.rushMinor > 0 { moneyRow(T("s4.rush"), v.rushMinor, v.currency) }
        moneyRow(T("s4.tax"), v.taxMinor, v.currency)
        moneyRow(T("s4.total"), v.totalMinor, v.currency).font(.headline)
      }
    } else {
      Text(T("s4.noPrice")).foregroundStyle(Tokens.inkSoft)
    }
  }

  private func moneyRow(_ label: String, _ minor: Int, _ currency: String) -> some View {
    HStack {
      Text(label)
      Spacer()
      Text(Price.formatMoney(minor, currency: currency)).monospacedDigit()
    }
    .foregroundStyle(Tokens.ink)
  }

  private func header(_ ticket: Ticket) -> some View {
    CardBox {
      HStack(alignment: .firstTextBaseline) {
        Text(ticket.number).font(Tokens.Fonts.ticketNumber).monospaced().foregroundStyle(Tokens.ink)
        Spacer()
        Text(ticket.state.word).font(.headline).foregroundStyle(Tokens.ink)
      }
      HStack(spacing: Tokens.Space.m) {
        GarmentIcon(garment: ticket.garment, size: Tokens.Size.headerIcon).accessibilityHidden(true)
        Text(ticket.garment.title)
      }
      .foregroundStyle(Tokens.ink)
      if !ticket.label.isEmpty { Text(ticket.label).foregroundStyle(Tokens.ink) }
      HStack {
        Text("Due \(DueText.short(ticket.dueDate))")
          .foregroundStyle(Dates.isOverdue(due: ticket.dueDate, state: ticket.state.rawValue) ? Tokens.pinRed : Tokens.ink)
        if ticket.rush { Text("Rush").font(.subheadline.weight(.bold)).foregroundStyle(Tokens.pinRed) }
      }
      if let name = app.customer(ticket.customerRef)?.name, !name.isEmpty {
        Text(name).font(.subheadline).foregroundStyle(Tokens.inkSoft)
      }
    }
  }
}

/// A tappable row in a card with a chevron.
struct RowBox<Content: View>: View {
  @ViewBuilder var content: Content
  var body: some View {
    HStack {
      content
      Image(systemName: Tokens.Icon.chevron).font(.footnote.weight(.semibold))
    }
    .foregroundStyle(Tokens.ink)
    .padding(.horizontal, Tokens.Space.l)
    .frame(minHeight: Tokens.touch)
    .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
    .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
    .contentShape(Rectangle())
  }
}

/// The garment map: a line drawing with a marker for each part that has a line. 200 pt tall on phones.
struct GarmentMap: View {
  var garment: Garment
  var marked: Set<String> = []

  var body: some View {
    ZStack {
      RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card)
      RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin)
      GarmentIcon(garment: garment, size: Tokens.Size.garmentMapIcon).accessibilityHidden(true)
      HStack {
        Text("R").font(.caption.weight(.bold))
        Spacer()
        Text("L").font(.caption.weight(.bold))
      }
      .foregroundStyle(Tokens.ink)
      .padding(Tokens.gap)
      .accessibilityHidden(true)
      if !marked.isEmpty {
        VStack {
          Spacer()
          HStack(spacing: Tokens.Space.s) {
            ForEach(marked.sorted(), id: \.self) { part in
              Text(Words.shared?.parts[part]?.shown ?? part)
                .font(.caption.weight(.semibold))
                .padding(.horizontal, Tokens.Space.m).padding(.vertical, Tokens.Space.tight)
                .background(Capsule().fill(Tokens.tape))
                .overlay(Capsule().stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
            }
          }
          .foregroundStyle(Tokens.ink)
          .padding(Tokens.Space.m)
        }
      }
    }
    .frame(height: Tokens.Size.garmentMap)
    .accessibilityElement()
    .accessibilityLabel(garment.title + " map. " + (marked.isEmpty ? "No lines yet." : "Lines at " + marked.sorted().joined(separator: ", ") + "."))
  }
}
