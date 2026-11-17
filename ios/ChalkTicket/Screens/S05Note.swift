import ChalkLogic
import SwiftUI

/// S5. Type the note the way a tailor writes it. The masked draft saves on the device after each pause.
struct NoteScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(\.dismiss) private var dismiss
  var ticketId: String
  var fittingId: String?
  @Binding var path: NavigationPath
  @State private var text = ""
  @State private var fitting: Fitting?
  @State private var saved = true
  @State private var askKeep = false
  @State private var loaded = false
  @FocusState private var focused: Bool

  private var limit: Int { app.rules.limits.noteMaxChars }

  var body: some View {
    let ticket = app.ticket(ticketId)
    ScrollView {
      VStack(alignment: .leading, spacing: Tokens.gap) {
        ZStack(alignment: .topLeading) {
          if text.isEmpty {
            Text(T("s5.hint")).foregroundStyle(Tokens.inkSoft).padding(.horizontal, Tokens.Space.editorInset).padding(.vertical, Tokens.Space.m)
              .accessibilityHidden(true)
          }
          TextEditor(text: $text)
            .focused($focused)
            .scrollContentBackground(.hidden)
            .foregroundStyle(Tokens.ink)
            .frame(minHeight: Tokens.Size.noteEditor)
            .accessibilityLabel(T("s5.title", ["n": "\(fitting?.seq ?? 0)"]))
            .onChange(of: text) { _, new in
              clip(new)
              saved = false
            }
        }
        .padding(Tokens.Space.m)
        .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
        .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
        HStack {
          Text(saved ? (fitting == nil ? "" : T("s5.saved")) : T("s5.saving")).font(.footnote).foregroundStyle(Tokens.leaf)
          Spacer()
          Text(T("s5.count", ["n": "\(text.utf16.count)"])).font(.footnote.monospacedDigit()).foregroundStyle(Tokens.inkSoft)
        }
        if text.utf16.count >= limit { Notice(text: T("s5.tooLong"), error: true) }
        Text(T("s5.privacy")).font(.footnote).foregroundStyle(Tokens.ink)
        Text(whoLine).font(.subheadline).foregroundStyle(Tokens.ink)
        Button(T("s5.byHand")) { byHand(ticket) }
          .buttonStyle(StitchButtonStyle())
          .disabled(ticket == nil)
      }
      .padding(Tokens.edge)
    }
    .background(Tokens.paper)
    .navigationTitle(T("s5.title", ["n": "\(fitting?.seq ?? (app.fittings(ticketId).count + 1))"]))
    .navigationBarTitleDisplayMode(.inline)
    .navigationBarBackButtonHidden(true)
    .toolbar {
      ToolbarItem(placement: .cancellationAction) {
        Button { back() } label: { Label(T("common.back"), systemImage: Tokens.Icon.back) }
      }
      ToolbarItemGroup(placement: .keyboard) {
        ScrollView(.horizontal, showsIndicators: false) {
          HStack(spacing: Tokens.Space.m) {
            ForEach(chips, id: \.self) { chipButton($0) }
          }
        }
      }
    }
    .confirmationDialog(T("s5.keepAsk"), isPresented: $askKeep, titleVisibility: .visible) {
      Button(T("s5.keep")) { save(ticket); dismiss() }
      Button(T("s5.discard"), role: .destructive) { discard(ticket); dismiss() }
      Button(T("common.cancel"), role: .cancel) {}
    }
    .task(id: text) {
      // Autosave after a pause in typing.
      guard loaded, !text.isEmpty else { return }
      try? await Task.sleep(for: .milliseconds(800))
      guard !Task.isCancelled else { return }
      save(ticket)
    }
    .onAppear {
      guard !loaded else { return }
      if let fittingId, let f = app.fittings(ticketId).first(where: { $0.id == fittingId }) {
        fitting = f
        text = f.noteText ?? ""
      }
      loaded = true
      focused = Launch.screen == nil
    }
  }

  /// Keeps the note inside the limit, counted in UTF-16 units like the web.
  private func clip(_ new: String) {
    guard new.utf16.count > limit else { return }
    let ns = new as NSString
    text = ns.substring(to: limit)
  }

  private var chips: [String] { T("s5.chips").split(separator: "|").map(String.init) }

  private func chipButton(_ chip: String) -> some View {
    Button(chip) { add(chip) }
      .font(.subheadline)
      .padding(.horizontal, Tokens.Space.row).frame(minHeight: Tokens.Size.chipHeight)
      .background(Capsule().fill(Tokens.card))
      .overlay(Capsule().stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
      .foregroundStyle(Tokens.ink)
      .accessibilityLabel("Type " + chip)
  }

  private func add(_ chip: String) {
    let gap = text.isEmpty || text.hasSuffix(" ") ? "" : " "
    text += gap + chip + " "
  }

  private var whoLine: String {
    if app.shop?.deviceOnly == true { return T("s5.who.deviceOnly") }
    switch app.gateState {
    case .ready: return T("s5.who.device")
    default: return T("s5.who.none")
    }
  }

  private func save(_ ticket: Ticket?) {
    guard let ticket, !text.isEmpty else { return }
    var f = fitting ?? app.newFitting(ticket, note: text)
    if fitting != nil { app.setNote(&f, text, ticket: ticket) }
    if app.saveFitting(ticket, f) {
      fitting = f
      saved = true
    }
  }

  private func discard(_ ticket: Ticket?) {
    guard let ticket, let f = fitting else { return }
    try? app.workspace.remove("fitting", "\(ticket.id)/\(f.id)")
    app.revision += 1
  }

  private func back() {
    if !text.isEmpty && fitting == nil { askKeep = true } else { save(app.ticket(ticketId)); dismiss() }
  }

  /// "Add lines by hand": saves the masked note and opens S6 with no lines.
  private func byHand(_ ticket: Ticket?) {
    guard let ticket else { return }
    var f = fitting ?? app.newFitting(ticket, note: text)
    app.setNote(&f, text, ticket: ticket)
    if f.readBy == "none" { f.readBy = "manual" }
    guard app.saveFitting(ticket, f) else { return }
    fitting = f
    text = f.noteText ?? ""
    saved = true
    path.removeLast()
    path.append(Route.review(ticketId: ticket.id, fittingId: f.id))
  }
}
