import ChalkLogic
import SwiftUI

/// S4. Everything about one garment: what is to be done now, where it came from, and what is approved.
struct TicketScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(\.dismiss) private var dismiss
  var ticketId: String
  var showGate: () -> Void
  var path: Binding<NavigationPath>?
  @State private var editing = false
  @State private var askWork = false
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

  /// Approved and current lines in ink, and draft lines that still hold a red pin in red.
  private func mapLines(_ ticket: Ticket, state: ComputedState, fittings: [Fitting], draft: Fitting?) -> [MapLine] {
    var out = state.lines.map { MapLine(id: $0.sourceLineIds.first ?? $0.keys.first ?? "", part: $0.part, side: $0.side, red: false) }
    if let draft {
      let pins = app.pins(ticket, draft)
      out += draft.lines.filter { $0.status != "rejected" && (pins.lines[$0.id] ?? []).contains { $0.colour == "red" } }
        .map { MapLine(id: $0.id, part: $0.part, side: $0.side, red: true) }
    }
    return out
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
        // 16.A15 S4: the summary counts a fitting this device does not hold yet; approval stays off.
        if app.notCached(ticket) {
          CardBox { Notice(text: T("s4.notCached"), error: false) }
        }
        if ticket.stale {
          CardBox { Notice(text: T(app.detailsChanged(ticket) ? "s4.detailsChanged" : "pin.R13"), error: true) }
        }
        GarmentMap(garment: ticket.garment, lines: mapLines(ticket, state: state, fittings: fittings, draft: draft)) { lineId in
          fittings.first { $0.lines.contains { $0.id == lineId } }.map {
            $0.status == "draft" ? Route.note(ticketId: ticket.id, fittingId: $0.id) : Route.review(ticketId: ticket.id, fittingId: $0.id)
          }
        }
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
              Text(T("s4.fittingRow", ["n": "\(f.seq)"])).font(Tokens.text(.headline))
              Spacer()
              Text(f.status == "draft" ? T("state.draft") : T("s4.lineCount", ["n": "\(f.lines.filter { $0.status != "rejected" }.count)"]))
                .font(Tokens.text(.subheadline))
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
                .font(Tokens.text(.subheadline))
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
          // R17: only the later of two open tickets with one number.
          if app.needsRenumber(ticket) { Button(T("s4.menu.renumber")) { _ = app.renumber(ticket) } }
        } label: {
          Image(systemName: Tokens.Icon.more).frame(minWidth: Tokens.touch, minHeight: Tokens.touch)
        }
        .accessibilityLabel("More")
      }
    }
    .sheet(isPresented: $editing) {
      NewTicketScreen(editing: ticket) { _, _ in editing = false }
    }
    .navigationDestination(item: $linked) { TicketScreen(ticketId: $0, showGate: showGate, path: path) }
    // 16.A2: a tap outside takes neither answer.
    .confirmationDialog(T("s4.workChanged.ask"), isPresented: $askWork, titleVisibility: .visible) {
      Button(T("s4.workChanged.no")) {
        if app.reviseAfterWork(ticket) != nil { path?.wrappedValue.append(Route.note(ticketId: ticket.id, fittingId: nil)) }
      }
      Button(T("s4.workChanged.yes")) { linked = app.linkedTicket(ticket)?.id }
    }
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
      } else if app.fittingsFull(ticket) {
        // 16.A2, 16.A15 S4: at 20 confirmed fittings the work goes on a linked ticket.
        Button(T("s4.linkedFull")) { linked = app.linkedTicket(ticket)?.id }.buttonStyle(StitchButtonStyle())
      } else if app.asksIfWorkChanged(ticket) {
        Button(T("s4.newFitting")) { askWork = true }.buttonStyle(StitchButtonStyle())
      } else {
        NavigationLink(T("s4.newFitting"), value: Route.note(ticketId: ticket.id, fittingId: nil))
          .buttonStyle(StitchButtonStyle(filled: fittings.isEmpty || ticket.state != .fitted))
      }
      if draft == nil && fittings.contains(where: { $0.status == "confirmed" }) && !app.notCached(ticket)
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
    linked = app.linkedTicket(ticket)?.id
  }

  @ViewBuilder
  private func priceSection(_ ticket: Ticket, versions: [Version]) -> some View {
    if let v = versions.first(where: { $0.id == ticket.currentVersionId }) {
      VStack(alignment: .leading, spacing: Tokens.Space.xs) {
        moneyRow(T("s4.subtotal"), v.subtotalMinor, v.currency)
        if v.rushMinor > 0 { moneyRow(T("s4.rush"), v.rushMinor, v.currency) }
        moneyRow(T("s4.tax"), v.taxMinor, v.currency)
        moneyRow(T("s4.total"), v.totalMinor, v.currency).font(Tokens.text(.headline))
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
        Text(ticket.state.word).font(Tokens.text(.headline)).foregroundStyle(Tokens.ink)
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
        if ticket.rush { Text("Rush").font(Tokens.text(.subheadline, .bold)).foregroundStyle(Tokens.pinRed) }
      }
      if let name = app.customer(ticket.customerRef)?.name, !name.isEmpty {
        Text(name).font(Tokens.text(.subheadline)).foregroundStyle(Tokens.inkSoft)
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
      Image(systemName: Tokens.Icon.chevron).font(Tokens.text(.footnote, .semibold))
    }
    .foregroundStyle(Tokens.ink)
    .padding(.horizontal, Tokens.Space.l)
    .frame(minHeight: Tokens.touch)
    .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
    .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
    .contentShape(Rectangle())
  }
}

/// The garment map: the drawing with a marker at each part that has a line. Tap a marker to open its fitting.
/// A part the drawing has no place for shows as a chip under it.
struct GarmentMap: View {
  @Environment(AppModel.self) private var app
  var garment: Garment
  var lines: [MapLine] = []
  var route: (String) -> Route? = { _ in nil }

  var body: some View {
    let m = app.maps.markers(garment: garment.rawValue, lines: lines)
    VStack(spacing: Tokens.Space.m) {
      GeometryReader { geo in
        let rect = CGRect(origin: .zero, size: geo.size)
        let f = GarmentDrawing.fit(rect)
        ZStack {
          GarmentDrawing(steps: app.maps.drawings[m.drawing] ?? [])
            .stroke(Tokens.ink, style: StrokeStyle(lineWidth: Tokens.Stroke.bold, lineCap: .round, lineJoin: .round))
          ForEach(["L", "R"], id: \.self) { side in
            if let at = app.maps.labels[side] {
              Text(side).font(Tokens.text(.caption, .bold)).foregroundStyle(Tokens.ink)
                .position(x: f.x + at.x * f.scale, y: f.y + at.y * f.scale)
            }
          }
          ForEach(Array(m.points.enumerated()), id: \.offset) { _, p in
            marker(p).position(x: f.x + p.x * f.scale, y: f.y + p.y * f.scale)
          }
        }
      }
      .frame(height: Tokens.Size.garmentMap)
      if !m.rows.isEmpty {
        HStack(spacing: Tokens.Space.s) {
          ForEach(Array(m.rows.enumerated()), id: \.offset) { _, r in
            Text((Words.shared?.parts[r.part]?.shown ?? r.part).capitalizedFirst)
              .font(Tokens.text(.caption, .semibold))
              .foregroundStyle(r.kind == .red ? Tokens.card : Tokens.ink)
              .padding(.horizontal, Tokens.Space.m).padding(.vertical, Tokens.Space.tight)
              .background(Capsule().fill(r.kind == .red ? Tokens.pinRed : r.kind == .yellow ? Tokens.tape : Tokens.card))
              .overlay(Capsule().stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
          }
        }
      }
    }
    .padding(Tokens.gap)
    .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
    .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
    .accessibilityElement(children: .contain)
    .accessibilityLabel(garment.title + " map")
    .accessibilityIdentifier("garment-map")
  }

  @ViewBuilder
  private func marker(_ p: MapPoint) -> some View {
    let dot = Group {
      if p.kind == .red {
        PinShape().fill(Tokens.pinRed).frame(width: Tokens.Size.pinWidth, height: Tokens.Size.pinHeight)
      } else {
        Circle().fill(p.kind == .yellow ? Tokens.tape : Tokens.ink)
          .overlay(Circle().stroke(Tokens.card, lineWidth: Tokens.Stroke.mid))
          .frame(width: Tokens.Size.mapMarker, height: Tokens.Size.mapMarker)
      }
    }
    .frame(width: Tokens.touch, height: Tokens.touch)
    .contentShape(Rectangle())
    let name = (Words.shared?.parts[p.part]?.shown ?? p.part).capitalizedFirst
    if let r = route(p.lineId) {
      NavigationLink(value: r) { dot }.buttonStyle(.plain).accessibilityLabel(name)
    } else {
      dot.accessibilityElement().accessibilityLabel(name)
    }
  }
}
