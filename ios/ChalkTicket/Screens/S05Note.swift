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
  @State private var showCloudPreview = false
  @State private var loaded = false
  @State private var point = false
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
              point = false
            }
        }
        .padding(Tokens.Space.m)
        .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
        .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
        .outlined(point)
        HStack {
          Text(saved ? (fitting == nil ? "" : T("s5.saved")) : T("s5.saving")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.leaf)
          Spacer()
          Text(T("s5.count", ["n": "\(text.utf16.count)"])).font(Tokens.small.monospaced()).foregroundStyle(Tokens.inkSoft)
        }
        if text.utf16.count >= limit { Notice(text: T("s5.tooLong"), error: true) }
        Text(T("s5.privacy")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.ink)
        Text(whoLine).font(Tokens.text(.subheadline)).foregroundStyle(Tokens.ink)
        if ticket != nil, app.read.who == "cloud" {
          Button(T("s5.who.cloudLink")) { showCloudPreview = true }
            .frame(minHeight: Tokens.touch)
            .disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
        }
      }
      .padding(Tokens.edge)
    }
    .background(Tokens.paper)
    .pinnedBar { actions(ticket) }
    .taskHeader(T("s5.title", ["n": "\(fitting?.seq ?? (app.fittings(ticketId).count + 1))"]), back: { back() }, swipeBack: false)
    .toolbar {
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
    .sheet(isPresented: $showCloudPreview) {
      if let ticket {
        WhatGoesUpSheet(text: app.read.cloudPreview(ticket, note: text), repair: app.read.repairText)
      }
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
      .font(Tokens.text(.subheadline))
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

  /// The bar's two buttons, as the board: Add lines by hand, then the read button; the why line under them.
  @ViewBuilder private func actions(_ ticket: Ticket?) -> some View {
    let who = app.read.who
    let empty = text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    // An empty note greys the read: a tap on it or on the line under it opens the note box.
    let toNote: (() -> Void)? = ticket != nil && empty ? { focused = true; point = true } : nil
    ButtonPair {
      Button(T("s5.byHand")) { open(ticket, read: false) }
        .buttonStyle(StitchButtonStyle(filled: false))
        .disabled(ticket == nil)
    } second: {
      if who != "none" {
        Button(T("s5.read")) { open(ticket, read: true) }
          .buttonStyle(StitchButtonStyle())
          .disabled(ticket == nil || empty)
          .tapWhenGreyed(toNote)
          .accessibilityIdentifier("read-note")
      } else if app.read.canQueue {
        Button(T("s5.readLater")) { readLater(ticket) }
          .buttonStyle(StitchButtonStyle())
          .disabled(ticket == nil || empty)
          .tapWhenGreyed(toNote)
          .accessibilityIdentifier("read-later")
      } else {
        Button(T("s5.read")) {}.buttonStyle(StitchButtonStyle()).disabled(true)
      }
    }
    if who != "none" || app.read.canQueue, toNote != nil {
      WhyLine(text: "Type the note first.", go: toNote) // words-ok: no key
    }
  }

  private var whoLine: String { T("s5.who.\(app.read.who)") }

  private func save(_ ticket: Ticket?) {
    guard let ticket, !text.isEmpty, let f = app.saveNoteDraft(ticket, fitting, text) else { return }
    fitting = f
    saved = true
  }

  private func discard(_ ticket: Ticket?) {
    guard let ticket, let f = fitting else { return }
    try? app.workspace.remove("fitting", "\(ticket.id)/\(f.id)")
    app.revision += 1
  }

  private func back() {
    if !text.isEmpty && fitting == nil { askKeep = true } else { save(app.ticket(ticketId)); dismiss() }
  }

  /// "Read note" saves the masked note, starts the read and opens S6 with its progress. "Add lines by hand" opens S6
  /// with no lines.
  private func open(_ ticket: Ticket?, read: Bool) {
    guard let ticket, let f = saveNow(ticket, manual: !read) else { return }
    if read { app.read.start(ticket.id, f.id) }
    path.removeLast()
    path.append(Route.review(ticketId: ticket.id, fittingId: f.id))
  }

  /// "Save. Read when signal returns": the read waits in the queue, and the ticket opens.
  private func readLater(_ ticket: Ticket?) {
    guard let ticket, let f = saveNow(ticket, manual: false) else { return }
    app.read.queue(ticket.id, f.id)
    dismiss()
  }

  private func saveNow(_ ticket: Ticket, manual: Bool) -> Fitting? {
    var f = fitting ?? app.newFitting(ticket, note: text)
    app.setNote(&f, text, ticket: ticket)
    if manual && f.readBy == "none" { f.readBy = "manual" }
    guard app.saveFitting(ticket, f) else { return nil }
    fitting = f
    text = f.noteText ?? ""
    saved = true
    return f
  }
}
