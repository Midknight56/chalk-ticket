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

  var body: some View {
    if let ticket = app.ticket(ticketId) {
      content(ticket)
    } else {
      VStack(spacing: Tokens.gap) {
        Notice(text: "This ticket could not be opened.", error: true)
        Button("Back to queue") { dismiss() }.buttonStyle(StitchButtonStyle())
      }
      .padding(Tokens.edge)
      .background(Tokens.paper)
    }
  }

  private func content(_ ticket: Ticket) -> some View {
    ScrollView {
      VStack(alignment: .leading, spacing: 16) {
        header(ticket)
        if ticket.stale {
          CardBox {
            Notice(text: "A later fitting changed this ticket. Approve again.", error: true)
          }
        }
        GarmentMap(garment: ticket.garment)
        SectionTitle(text: "Now")
        if ticket.fittingCount == 0 {
          Text("Write the first fitting note.").foregroundStyle(Tokens.ink)
        }
        Button("New fitting") {}.buttonStyle(StitchButtonStyle())
          .disabled(true)
          .accessibilityHint("The note screen comes in the next build")
        SectionTitle(text: "Fittings")
        Text(ticket.fittingCount == 0 ? "No fittings yet." : counted(ticket.fittingCount, "fitting")).foregroundStyle(Tokens.inkSoft)
        SectionTitle(text: "Ticket")
        Text(ticket.currentVersion == 0 ? "Not approved yet." : "v\(ticket.currentVersion) current").foregroundStyle(Tokens.inkSoft)
        SectionTitle(text: "Price")
        Text("No lines priced yet.").foregroundStyle(Tokens.inkSoft)
      }
      .padding(Tokens.edge)
    }
    .background(Tokens.paper)
    .navigationTitle("Ticket \(ticket.number)")
    .navigationBarTitleDisplayMode(.inline)
    .toolbar {
      ToolbarItem(placement: .primaryAction) {
        Menu {
          Button("Edit garment and due date") { editing = true }
          Button("Cancel ticket", role: .destructive) { askCancel = true }
        } label: {
          Image(systemName: "ellipsis.circle").frame(minWidth: Tokens.touch, minHeight: Tokens.touch)
        }
        .accessibilityLabel("More")
      }
    }
    .sheet(isPresented: $editing) {
      NewTicketScreen(editing: ticket) { _, _ in editing = false }
    }
    .confirmationDialog("Cancel ticket \(ticket.number)?", isPresented: $askCancel, titleVisibility: .visible) {
      Button("Yes", role: .destructive) { app.cancelTicket(ticket); dismiss() }
      Button("No", role: .cancel) {}
    }
  }

  private func header(_ ticket: Ticket) -> some View {
    CardBox {
      HStack(alignment: .firstTextBaseline) {
        Text(ticket.number).font(Tokens.number(40)).monospaced().foregroundStyle(Tokens.ink)
        Spacer()
        Text(ticket.state.word).font(.headline).foregroundStyle(Tokens.ink)
      }
      HStack(spacing: 8) { GarmentIcon(garment: ticket.garment, size: 22).accessibilityHidden(true); Text(ticket.garment.title) }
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

/// The garment map: a line drawing with a marker at each part that has a line. Stand in drawing until
/// shared/garments lands; 200 pt tall on phones.
struct GarmentMap: View {
  var garment: Garment
  var body: some View {
    ZStack {
      RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card)
      RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: 1)
      GarmentIcon(garment: garment, size: 150).accessibilityHidden(true)
      HStack {
        Text("R").font(.caption.weight(.bold))
        Spacer()
        Text("L").font(.caption.weight(.bold))
      }
      .foregroundStyle(Tokens.ink)
      .padding(Tokens.gap)
      .accessibilityHidden(true)
    }
    .frame(height: 200)
    .accessibilityElement()
    .accessibilityLabel("\(garment.title) map. No lines yet.")
  }
}
