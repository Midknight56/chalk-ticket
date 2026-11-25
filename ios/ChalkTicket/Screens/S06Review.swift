import ChalkLogic
import SwiftUI
import UIKit

/// S6. Each line beside the tailor's own words; every pin answered before "Confirm lines".
struct ReviewScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(\.dismiss) private var dismiss
  var ticketId: String
  var fittingId: String
  @State private var editing: LineDraft?
  @State private var showModel = false
  @State private var showDropped = false
  @State private var noteOpen = true
  @State private var pointAt: String?
  /// Each pin counts once while this screen is open (4h pin_shown).
  @State private var seenPins: Set<String> = []

  var body: some View {
    if let ticket = app.ticket(ticketId), let fitting = app.fittings(ticketId).first(where: { $0.id == fittingId }) {
      content(ticket, fitting)
        .onChange(of: pinKeys(ticket, fitting), initial: true) { _, keys in
          for k in keys where !seenPins.contains(k) {
            seenPins.insert(k)
            app.pinShown()
          }
        }
    } else {
      Notice(text: T("s4.error"), error: true).padding(Tokens.edge)
    }
  }

  /// Spec 5c "Other failures": each read failure says its own sentence. At the phone's limit: the cloud for this note
  /// (not in Device model only) or lines by hand. The model gone: Open, to the model screen.
  @ViewBuilder
  private func readError(_ key: String, _ ticket: Ticket, locked: Bool) -> some View {
    VStack(alignment: .leading, spacing: Tokens.gap) {
      Notice(text: T(key), error: true).accessibilityIdentifier("read-error")
      if key == "err.deviceQuota" && !locked {
        if app.read.cloudAllowed && app.shop?.deviceOnly != true {
          Button(T("s6.useCloud")) { app.read.start(ticket.id, fittingId, cloud: true) }
            .buttonStyle(StitchButtonStyle(filled: false))
            .accessibilityIdentifier("use-cloud")
        }
        Button(T("s5.byHand")) { editing = LineDraft(line: nil, clause: nil) }
          .buttonStyle(StitchButtonStyle(filled: false))
          .accessibilityIdentifier("by-hand")
      }
      if key == "err.deviceMissing" {
        Button(T("s15.open")) { showModel = true }
          .buttonStyle(StitchButtonStyle(filled: false))
          .accessibilityIdentifier("open-model")
      }
    }
  }

  private func pinKeys(_ ticket: Ticket, _ fitting: Fitting) -> [String] {
    guard fitting.status != "confirmed" else { return [] }
    let p = app.pins(ticket, fitting)
    return p.lines.flatMap { lid, ps in ps.map { "\(lid)|\($0.rule)" } } + p.fitting.map { "f|\($0.rule)" } + p.clauses.keys.map { "c|\($0)" }
  }

  private func content(_ ticket: Ticket, _ fitting: Fitting) -> some View {
    let locked = fitting.status == "confirmed"
    let pins = app.pins(ticket, fitting)
    let live = fitting.lines.filter { $0.status != "rejected" }
    let pinsLeft = pins.lines.values.flatMap { $0 }.filter { $0.colour == "red" }.count
    let progress = app.read.progress[fittingId]
    let readNothing = !["none", "manual"].contains(fitting.readBy ?? "none") && fitting.lines.isEmpty && progress == nil
    let nothing = live.isEmpty && (fitting.remarks ?? []).isEmpty
    return ScrollViewReader { scroll in ScrollView {
      FlowPage {
      VStack(alignment: .leading, spacing: Tokens.gap) {
        noteCard(ticket, fitting, pins: pins, locked: locked)
        if let p = progress {
          HStack {
            IconLabel(T("s6.reading", ["i": "\(p.part)", "n": "\(p.of)"]), icon: Tokens.Icon.reading)
              .foregroundStyle(Tokens.ink)
              .frame(maxWidth: .infinity, alignment: .leading)
            Button(T("s6.stop")) { app.read.stop(fittingId) }
              .buttonStyle(StitchButtonStyle(filled: false))
              .fixedSize()
          }
          .accessibilityElement(children: .contain)
          .accessibilityIdentifier("read-progress")
        }
        if readNothing { Notice(text: T("s6.empty")) }
        if let key = app.read.errors[fittingId] { readError(key, ticket, locked: locked) }
        ForEach(fitting.lines, id: \.id) { line in
          LineCard(line: line, pins: pins.lines[line.id] ?? [], locked: locked,
                   answer: { pin, code in answer(ticket, fitting, line, pin, code) },
                   edit: { editing = LineDraft(line: line, clause: nil) },
                   remove: { update(ticket, fitting) { $0.lines[$0.lines.firstIndex { $0.id == line.id }!].status = "rejected" } })
            .outlined(pointAt == line.id)
            .accessibilityElement(children: .contain)
            .accessibilityIdentifier("line-card")
            .accessibilityValue(pointAt == line.id ? "pointed" : "")
            .id(line.id)
        }
        if !locked {
          Button(T("s6.addLine")) { editing = LineDraft(line: nil, clause: nil) }
            .buttonStyle(StitchButtonStyle(filled: false))
            .disabled(fitting.lines.count >= app.rules.limits.linesPerFitting)
          if fitting.lines.count >= app.rules.limits.linesPerFitting { Notice(text: T("s6.cap")) }
        }
        Button(T("s6.droppedTitle")) { showDropped = true }
          .font(Tokens.text(.footnote))
          .opacity((fitting.dropped ?? []).isEmpty ? 0 : 1)
          .disabled((fitting.dropped ?? []).isEmpty)
        Text(T("s6.footer", ["lines": "\(live.count)", "pins": "\(pinsLeft)", "dropped": "\((fitting.dropped ?? []).count)"]))
          .font(Tokens.small.monospaced()).foregroundStyle(Tokens.ink)
        if locked {
          IconLabel(T("s6.locked"), icon: Tokens.Icon.locked).foregroundStyle(Tokens.leaf)
        } else {
          let why = confirmWhy(fitting, pins: pins, progress: progress, nothing: nothing, scroll: scroll)
          Button(T("s6.confirm")) {
            if app.confirmLines(ticket, fitting) {
              dismiss()
            }
          }
          .buttonStyle(StitchButtonStyle())
          .disabled(!pins.canConfirm || progress != nil || nothing)
          .tapWhenGreyed(why?.go)
          .accessibilityIdentifier("confirm-lines")
          if let why { WhyLine(text: why.text, go: why.go) }
          if app.read.hasRest(fittingId) && progress == nil && fitting.status == "draft" {
            Button(T("s6.readRest")) { app.read.readRest(ticketId, fittingId) }
              .buttonStyle(StitchButtonStyle())
              .accessibilityIdentifier("s6:readRest")
          }
          if app.read.proposals[fittingId] != nil && progress == nil {
            Button(T("s6.useNew")) { app.read.useNew(ticketId, fittingId) }
              .buttonStyle(StitchButtonStyle())
              .accessibilityIdentifier("use-new")
          }
          if !(fitting.noteText ?? "").isEmpty && progress == nil {
            Button(T("s6.readAgain")) { app.read.start(ticketId, fittingId) }
              .buttonStyle(StitchButtonStyle(filled: false))
              .accessibilityIdentifier("read-again")
          }
        }
      }
      }
    } }
    .background(Tokens.paper)
    .taskHeader(T("s6.title"))
    .onAppear { if Launch.screen == "S7" && editing == nil { editing = LineDraft(line: fitting.lines.first, clause: nil) } }
    .sheet(isPresented: $showModel) { ModelGateScreen() }
    .sheet(item: $editing) { draft in
      LineEditor(ticket: ticket, fitting: fitting, draft: draft) { line, addToNote in
        update(ticket, fitting) { f in
          if let i = f.lines.firstIndex(where: { $0.id == line.id }) { f.lines[i] = line } else { f.lines.append(line) }
          if addToNote, let next = app.addToNote(f, lineId: line.id) { f = next }
        }
        editing = nil
      }
    }
    .sheet(isPresented: $showDropped) {
      NavigationStack {
        List(fitting.dropped ?? [], id: \.quote) { d in
          VStack(alignment: .leading) {
            Text(d.quote).font(Tokens.text(.body))
            Text(T("s6.dropped.\(d.reason)")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.inkSoft)
          }
        }
        .navigationTitle(T("s6.droppedTitle"))
        .toolbar { Button(T("common.close")) { showDropped = false } }
      }
    }
  }

  /// The note, one block per clause; a clause no line reads is boxed in red with "Add line" and "It is a remark".
  private func noteCard(_ ticket: Ticket, _ fitting: Fitting, pins: PinResult, locked: Bool) -> some View {
    let note = (fitting.noteText ?? "") as NSString
    let clauses = fitting.review?.clauses ?? []
    return CardBox {
      HStack {
        Text(T("s5.title", ["n": "\(fitting.seq)"])).font(Tokens.text(.headline))
        Spacer()
        Button(noteOpen ? "Less" : "More") { noteOpen.toggle() }.font(Tokens.text(.subheadline))
      }
      if clauses.isEmpty {
        Text(note as String).lineLimit(noteOpen ? nil : 3)
      }
      ForEach(Array(clauses.enumerated()).filter { noteOpen || $0.offset < 3 }, id: \.element.id) { _, c in
        let words = note.substring(with: NSRange(location: c.start, length: c.end - c.start))
        let boxed = pins.clauses[c.id] != nil
        VStack(alignment: .leading, spacing: Tokens.Space.s) {
          Text(words)
            .strikethrough(c.decision == "remark", color: Tokens.inkSoft)
            .foregroundStyle(Tokens.ink)
          if boxed && !locked {
            Text(T("pin.R6")).font(Tokens.text(.footnote, .semibold)).foregroundStyle(Tokens.pinRed)
            ButtonPair {
              Button(T("ans.add_line")) {
                editing = LineDraft(line: nil, clause: (words, c.start, c.end, c.id))
              }
            } second: {
              Button(T("ans.remark")) { remark(ticket, fitting, c, words) }
            }
            .buttonStyle(StitchButtonStyle(filled: false))
          }
        }
        .padding(Tokens.Space.m)
        .frame(maxWidth: .infinity, alignment: .leading)
        .overlay(RoundedRectangle(cornerRadius: Tokens.Radius.chip).stroke(boxed ? Tokens.pinRed : .clear, lineWidth: Tokens.Stroke.bold))
        .background(RoundedRectangle(cornerRadius: Tokens.Radius.chip).fill(pointAt == c.id ? Tokens.pinRed.opacity(Tokens.Opacity.point) : .clear))
        .id(c.id)
        .accessibilityElement(children: .combine)
        .accessibilityValue(pointAt == c.id ? "pointed" : "")
        .accessibilityHint(boxed ? T("pin.R6") : "")
      }
    }
  }

  /// Why "Confirm lines" is greyed, and where a tap goes: the reading in progress (no tap), the first red pin, or a
  /// new line when there is nothing to confirm.
  private func confirmWhy(_ fitting: Fitting, pins: PinResult, progress: ReadService.Progress?, nothing: Bool,
                          scroll: ScrollViewProxy) -> (text: String, go: (() -> Void)?)? {
    if let p = progress { return (T("s6.reading", ["i": "\(p.part)", "n": "\(p.of)"]), nil) }
    if !pins.canConfirm {
      let red = fitting.lines.first { (pins.lines[$0.id] ?? []).contains { $0.colour == "red" } }?.id
        ?? (fitting.review?.clauses ?? []).first { pins.clauses[$0.id] != nil }?.id
      return (T("s9.blocked.pins"), red.map { id in { point(id, scroll) } })
    }
    if nothing { return ("Add a line first.", { editing = LineDraft(line: nil, clause: nil) }) } // words-ok: no key
    return nil
  }

  /// Scrolls to the place a greyed button needs and marks it until the tailor answers a pin or changes a line.
  private func point(_ id: String, _ scroll: ScrollViewProxy) {
    noteOpen = true
    withAnimation { scroll.scrollTo(id, anchor: .center) }
    pointAt = id
  }

  private func update(_ ticket: Ticket, _ fitting: Fitting, _ change: (inout Fitting) -> Void) {
    pointAt = nil
    var f = fitting
    change(&f)
    app.saveFitting(ticket, f)
  }

  private func remark(_ ticket: Ticket, _ fitting: Fitting, _ c: ClauseReview, _ words: String) {
    update(ticket, fitting) { f in
      if let i = f.review?.clauses.firstIndex(where: { $0.id == c.id }) { f.review?.clauses[i].decision = "remark" }
      f.remarks = (f.remarks ?? []) + [String(words.prefix(280))]
    }
    var t = ticket
    t.remarks.append(String(words.prefix(280)))
    app.saveTicket(t)
  }

  /// One pin answer: the shared answer logic changes the fitting; the tailor only picks.
  private func answer(_ ticket: Ticket, _ fitting: Fitting, _ line: Line, _ pin: Pin, _ code: String) {
    UIImpactFeedbackGenerator(style: .light).impactOccurred()
    app.pinAnswered()
    pointAt = nil
    let clauses = (fitting.review?.clauses ?? []).map { (id: $0.id, start: $0.start, end: $0.end) }
    guard let r = try? Answers(app.rules).apply(fitting: fitting, pin: AnswerPin(rule: pin.rule, vars: pin.vars, lineId: line.id),
                                                 answer: code, clauses: clauses, newId: { ULID.make() }) else { return }
    switch r.ui {
    case "edit_line", "edit_cloth": editing = LineDraft(line: line, clause: nil)
    case nil: if r.fitting != fitting { app.saveFitting(ticket, r.fitting) }
    default: break
    }
  }
}

/// What the line editor opens with: a line to change, or a new line (from a boxed clause when `clause` is set).
struct LineDraft: Identifiable {
  var line: Line?
  var clause: (text: String, start: Int, end: Int, id: String)?
  var id: String { line?.id ?? clause?.id ?? "new" }
}

enum PinAnswers {
  /// The line's nm worked out again from what was typed; nil when no unit or amount.
  static func nm(_ l: Line, _ units: Units) -> Int? {
    guard let unit = ChalkLogic.Unit(rawValue: l.unit), let amount = l.amount else { return nil }
    guard case .ok(let v) = units.parseAmountField(l.inputText ?? Pins.jsNumber(amount)) else { return nil }
    let nm = Units.nmOf(v, unit).nm
    return nm >= 1 ? nm : nil
  }

  /// The words on one answer chip.
  @MainActor
  static func label(_ code: String, _ pin: Pin, line: Line, rules: Rules, units: Units) -> String {
    var vars = pin.vars
    switch code {
    case "swap_unit": vars["amount"] = vars["converted"] ?? ""
    case "make_cm": vars["amount"] = line.inputText ?? line.amount.map(Pins.jsNumber) ?? ""
    case "use_finished": vars["amount"] = vars["finished"] ?? ""
    case "use_change": vars["amount"] = vars["change"] ?? ""
    default: break
    }
    if let key = Words.shared?.strings["ans.\(code)"] { return Sentences.fill(key, vars) }
    let parts = code.split(separator: ":", maxSplits: 1).map(String.init)
    guard parts.count == 2 else { return code }
    switch parts[0] {
    case "op": return rules.ops[parts[1]]?.shown ?? parts[1]
    case "num":
      let nums = units.parseNumbers(line.quote ?? "")
      return Int(parts[1]).flatMap { $0 < nums.count ? nums[$0].text : nil } ?? parts[1]
    case "target":
      let k = StateEngine.parseKey(parts[1])
      return Sentences(rules).whereOf(part: k.part, side: k.side)
    case "extent": return T("extent.\(parts[1])")
    case "scope": return T("scope.\(parts[1])")
    case "place": return "Place \((Int(parts[1]) ?? 0) + 1)"
    default: return code
    }
  }
}

/// One line card: part, op, side and amount, the basis word, the quote, the source chip, and its pins.
struct LineCard: View {
  @Environment(AppModel.self) private var app
  var line: Line
  var pins: [Pin]
  var locked: Bool
  var answer: (Pin, String) -> Void
  var edit: () -> Void
  var remove: () -> Void

  private var editButton: some View {
    Button(action: edit) { IconLabel(T("common.edit"), icon: Tokens.Icon.edit) }.buttonStyle(StitchButtonStyle(filled: false))
  }

  private var removeButton: some View {
    Button(role: .destructive, action: remove) { IconLabel(T("common.remove"), icon: Tokens.Icon.remove) }
      .buttonStyle(StitchButtonStyle(filled: false))
  }

  var body: some View {
    let rejected = line.status == "rejected"
    CardBox {
      HStack(alignment: .firstTextBaseline) {
        VStack(alignment: .leading, spacing: Tokens.Space.hair) {
          Text(Sentences(app.rules).whereOf(part: line.part, side: line.side).capitalizedFirst).font(Tokens.text(.headline))
          Text(app.rules.ops[line.op]?.shown ?? line.op).font(Tokens.text(.subheadline))
        }
        Spacer()
        if let amount = line.amount {
          Text("\(line.inputText ?? Pins.jsNumber(amount)) \(line.unit == "none" ? "?" : line.unit)")
            .font(Tokens.Fonts.numberLine).monospaced()
        }
      }
      if line.basis != "unstated" && line.basis != "total" {
        Text(T("s6.basis.\(line.basis)")).font(Tokens.text(.subheadline, .semibold))
      }
      if let quote = line.quote, !quote.isEmpty {
        Text("\u{201C}\(quote)\u{201D}").font(Tokens.text(.footnote)).foregroundStyle(Tokens.inkSoft)
      }
      if let remark = line.remark { Text(remark).font(Tokens.text(.footnote)) }
      SourceChip(side: SourceChip.side(origin: line.origin))
      if !locked && !rejected {
        // The board: outlined Edit and Remove with icons, at the right; one above the other when they do not fit.
        ViewThatFits(in: .horizontal) {
          HStack(spacing: Tokens.Space.m) { Spacer(minLength: 0); editButton.fixedSize(); removeButton.fixedSize() }
          VStack(spacing: Tokens.Space.m) { editButton; removeButton }
        }
      }
      if !locked && !rejected {
        ForEach(Array(pins.enumerated()), id: \.offset) { _, pin in
          PinView(pin: pin, line: line, answer: { answer(pin, $0) })
        }
      }
    }
    .strikethrough(rejected, color: Tokens.ink)
    .opacity(rejected ? 0.5 : 1)
  }
}

struct PinView: View {
  @Environment(AppModel.self) private var app
  var pin: Pin
  var line: Line
  var answer: (String) -> Void

  var body: some View {
    let red = pin.colour == "red"
    VStack(alignment: .leading, spacing: Tokens.Space.s) {
      HStack(alignment: .top, spacing: Tokens.Space.s) {
        PinIcon(red: red)
        Text(text).font(Tokens.text(.subheadline, .semibold)).foregroundStyle(red ? Tokens.pinRed : Tokens.thread)
      }
      FlowChips(items: pin.answers.map { ($0, PinAnswers.label($0, pin, line: line, rules: app.rules, units: app.units)) },
                answer: answer)
    }
    .padding(Tokens.Space.m)
    .background(RoundedRectangle(cornerRadius: Tokens.Radius.box).fill(red ? Tokens.card : Tokens.threadWash))
    .overlay(RoundedRectangle(cornerRadius: Tokens.Radius.box).stroke(red ? Tokens.pinRed : Tokens.thread, lineWidth: Tokens.Stroke.thin))
  }

  private var text: String {
    let base = T("pin.\(pin.rule)", pin.vars)
    return pin.vars["same"] == "1" ? "\(base) \(T("pin.R5.same"))" : base
  }
}

/// Answer chips that wrap onto more rows.
struct FlowChips: View {
  var items: [(code: String, label: String)]
  var answer: (String) -> Void

  var body: some View {
    WrapLayout(spacing: Tokens.Space.m) {
      ForEach(items, id: \.code) { item in
        // The padding and the 44 point minimum are inside the label, so the whole chip is the button (a short word such as
        // "in" was 34 points wide with the frame outside it).
        Button { answer(item.code) } label: {
          Text(item.label)
            .font(Tokens.text(.subheadline))
            .padding(.horizontal, Tokens.Space.l).frame(minWidth: Tokens.touch, minHeight: Tokens.touch)
            .background(Capsule().fill(Tokens.card))
            .overlay(Capsule().stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .foregroundStyle(Tokens.ink)
      }
    }
    // A full width proposal: measured at the width it is drawn at, so a wrapped row never falls below the box.
    .frame(maxWidth: .infinity, alignment: .leading)
  }
}

/// Lays children left to right and wraps to a new row when the width runs out.
struct WrapLayout: Layout {
  var spacing: CGFloat = 8

  func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
    let width = proposal.width ?? .infinity
    var x: CGFloat = 0
    var y: CGFloat = 0
    var row: CGFloat = 0
    var widest: CGFloat = 0
    for v in subviews {
      let s = v.sizeThatFits(.unspecified)
      if x > 0 && x + s.width > width { x = 0; y += row + spacing; row = 0 }
      x += s.width + spacing
      row = max(row, s.height)
      widest = max(widest, x - spacing)
    }
    return CGSize(width: min(widest, width), height: y + row)
  }

  func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
    var x = bounds.minX
    var y = bounds.minY
    var row: CGFloat = 0
    for v in subviews {
      let s = v.sizeThatFits(.unspecified)
      if x > bounds.minX && x + s.width > bounds.maxX { x = bounds.minX; y += row + spacing; row = 0 }
      v.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(s))
      x += s.width + spacing
      row = max(row, s.height)
    }
  }
}

extension String {
  var capitalizedFirst: String { prefix(1).uppercased() + dropFirst() }
}
