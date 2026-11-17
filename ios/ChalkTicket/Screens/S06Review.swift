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
  @State private var showDropped = false
  @State private var noteOpen = true

  var body: some View {
    if let ticket = app.ticket(ticketId), let fitting = app.fittings(ticketId).first(where: { $0.id == fittingId }) {
      content(ticket, fitting)
    } else {
      Notice(text: T("s4.error"), error: true).padding(Tokens.edge)
    }
  }

  private func content(_ ticket: Ticket, _ fitting: Fitting) -> some View {
    let locked = fitting.status == "confirmed"
    let pins = app.pins(ticket, fitting)
    let live = fitting.lines.filter { $0.status != "rejected" }
    let pinsLeft = pins.lines.values.flatMap { $0 }.filter { $0.colour == "red" }.count
    return ScrollView {
      VStack(alignment: .leading, spacing: Tokens.gap) {
        noteCard(ticket, fitting, pins: pins, locked: locked)
        if live.isEmpty && !locked {
          Text(T("s6.empty")).foregroundStyle(Tokens.ink)
        }
        ForEach(fitting.lines, id: \.id) { line in
          LineCard(line: line, pins: pins.lines[line.id] ?? [], locked: locked,
                   answer: { pin, code in answer(ticket, fitting, line, pin, code) },
                   edit: { editing = LineDraft(line: line, clause: nil) },
                   remove: { update(ticket, fitting) { $0.lines[$0.lines.firstIndex { $0.id == line.id }!].status = "rejected" } })
        }
        if !locked {
          Button(T("s6.addLine")) { editing = LineDraft(line: nil, clause: nil) }
            .buttonStyle(StitchButtonStyle(filled: false))
            .disabled(fitting.lines.count >= app.rules.limits.linesPerFitting)
          if fitting.lines.count >= app.rules.limits.linesPerFitting { Notice(text: T("s6.cap")) }
        }
        Button(T("s6.droppedTitle")) { showDropped = true }
          .font(.footnote)
          .opacity((fitting.dropped ?? []).isEmpty ? 0 : 1)
          .disabled((fitting.dropped ?? []).isEmpty)
        Text(T("s6.footer", ["lines": "\(live.count)", "pins": "\(pinsLeft)", "dropped": "\((fitting.dropped ?? []).count)"]))
          .font(.footnote.monospacedDigit()).foregroundStyle(Tokens.ink)
        if locked {
          Label(T("s6.locked"), systemImage: "lock").foregroundStyle(Tokens.leaf)
        } else {
          Button(T("s6.confirm")) {
            if app.confirmFitting(ticket, fitting) { dismiss() }
          }
          .buttonStyle(StitchButtonStyle())
          .disabled(!pins.canConfirm || live.isEmpty)
          if !pins.canConfirm { Text(T("s9.blocked.pins")).font(.footnote).foregroundStyle(Tokens.pinRed) }
        }
      }
      .padding(Tokens.edge)
    }
    .background(Tokens.paper)
    .navigationTitle(T("s6.title"))
    .navigationBarTitleDisplayMode(.inline)
    .onAppear { if Launch.screen == "S7" && editing == nil { editing = LineDraft(line: fitting.lines.first, clause: nil) } }
    .sheet(item: $editing) { draft in
      LineEditor(ticket: ticket, fitting: fitting, draft: draft) { line in
        update(ticket, fitting) { f in
          if let i = f.lines.firstIndex(where: { $0.id == line.id }) { f.lines[i] = line } else { f.lines.append(line) }
        }
        editing = nil
      }
    }
    .sheet(isPresented: $showDropped) {
      NavigationStack {
        List(fitting.dropped ?? [], id: \.quote) { d in
          VStack(alignment: .leading) {
            Text(d.quote).font(.body)
            Text(T("s6.dropped.\(d.reason)")).font(.footnote).foregroundStyle(Tokens.inkSoft)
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
        Text(T("s5.title", ["n": "\(fitting.seq)"])).font(.headline)
        Spacer()
        Button(noteOpen ? "Less" : "More") { noteOpen.toggle() }.font(.subheadline)
      }
      if clauses.isEmpty {
        Text(note as String).lineLimit(noteOpen ? nil : 3)
      }
      ForEach(Array(clauses.enumerated()).filter { noteOpen || $0.offset < 3 }, id: \.element.id) { _, c in
        let words = note.substring(with: NSRange(location: c.start, length: c.end - c.start))
        let boxed = pins.clauses[c.id] != nil
        VStack(alignment: .leading, spacing: 6) {
          Text(words)
            .strikethrough(c.decision == "remark", color: Tokens.inkSoft)
            .foregroundStyle(Tokens.ink)
          if boxed && !locked {
            Text(T("pin.R6")).font(.footnote.weight(.semibold)).foregroundStyle(Tokens.pinRed)
            HStack {
              Button(T("ans.add_line")) {
                editing = LineDraft(line: nil, clause: (words, c.start, c.end, c.id))
              }
              Button(T("ans.remark")) { remark(ticket, fitting, c, words) }
            }
            .buttonStyle(StitchButtonStyle(filled: false))
          }
        }
        .padding(8)
        .frame(maxWidth: .infinity, alignment: .leading)
        .overlay(RoundedRectangle(cornerRadius: 6).stroke(boxed ? Tokens.pinRed : .clear, lineWidth: 2))
        .accessibilityElement(children: .combine)
        .accessibilityHint(boxed ? T("pin.R6") : "")
      }
    }
  }

  private func update(_ ticket: Ticket, _ fitting: Fitting, _ change: (inout Fitting) -> Void) {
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

  /// One pin answer: code changes the line; the tailor only picks.
  private func answer(_ ticket: Ticket, _ fitting: Fitting, _ line: Line, _ pin: Pin, _ code: String) {
    UIImpactFeedbackGenerator(style: .light).impactOccurred()
    let units = app.units
    func set(_ change: (inout Line) -> Void) {
      update(ticket, fitting) { f in
        guard let i = f.lines.firstIndex(where: { $0.id == line.id }) else { return }
        change(&f.lines[i])
        f.lines[i].nm = PinAnswers.nm(f.lines[i], units)
      }
    }
    switch code {
    case "type_amount", "edit", "edit_cloth", "add_cloth": editing = LineDraft(line: line, clause: nil)
    case "remove", "none_of_these", "keep_a":
      set { $0.status = "rejected" }
    case "keep_b":
      update(ticket, fitting) { f in
        let engine = StateEngine(app.rules)
        let mine = engine.keysOf(part: line.part, side: line.side, op: line.op, basis: line.basis)
        if let i = f.lines.firstIndex(where: { o in
          o.id != line.id && o.status != "rejected"
            && engine.keysOf(part: o.part, side: o.side, op: o.op, basis: o.basis).contains(where: mine.contains)
        }) { f.lines[i].status = "rejected" }
      }
    case "unit_cm": set { $0.unit = "cm" }
    case "unit_in": set { $0.unit = "in" }
    case "side_left": set { $0.side = .left }
    case "side_right": set { $0.side = .right }
    case "side_both": set { $0.side = .both }
    case "keep_unit": set { $0.unitConfirmed = true }
    case "swap_unit": set { $0.unit = pin.vars["oldUnit"] ?? $0.unit; $0.unitConfirmed = true }
    case "basis_total": set { $0.basisResolved = "total" }
    case "basis_additional": set { $0.basisResolved = "additional" }
    case "asym_yes": update(ticket, fitting) { $0.asymOk = ($0.asymOk ?? []) + [pin.vars["digest"] ?? ""] }
    case "keep_range": set { $0.rangeConfirmed = true }
    case "make_cm": set { $0.unit = "cm" }
    case "part_ok": set { $0.partConfirmed = true }
    case "ok": set { $0.allowanceNoticeOk = true }
    case "use_finished", "use_change":
      let keepFinished = code == "use_finished"
      update(ticket, fitting) { f in
        for i in f.lines.indices where f.lines[i].part == line.part && f.lines[i].status != "rejected" {
          let isFinished = StateEngine.effectiveBasis(f.lines[i].basis, f.lines[i].basisResolved) == "finished"
          if isFinished != keepFinished { f.lines[i].status = "rejected" }
        }
      }
    case "drop_planned": set { $0.op = "cancel"; $0.meaningConfirmed = true }
    case "two_lines":
      update(ticket, fitting) { f in
        guard let i = f.lines.firstIndex(where: { $0.id == line.id }) else { return }
        let nums = units.parseNumbers(line.quote ?? "")
        var left = line
        var right = line
        left.id = ULID.make()
        right.id = ULID.make()
        left.side = .left
        right.side = .right
        if nums.count >= 2 {
          left.amount = nums[0].value
          left.inputText = nums[0].text
          right.amount = nums[1].value
          right.inputText = nums[1].text
        }
        left.nm = PinAnswers.nm(left, units)
        right.nm = PinAnswers.nm(right, units)
        f.lines[i].status = "rejected"
        f.lines.insert(contentsOf: [left, right], at: i + 1)
      }
    default:
      let parts = code.split(separator: ":", maxSplits: 1).map(String.init)
      guard parts.count == 2 else { return }
      switch parts[0] {
      case "op": set { $0.op = parts[1]; $0.meaningConfirmed = true }
      case "num":
        let nums = units.parseNumbers(line.quote ?? "")
        if let k = Int(parts[1]), k < nums.count { set { $0.amount = nums[k].value; $0.inputText = nums[k].text } }
      case "target": set { $0.cancelTargets = [parts[1]] }
      case "extent": set { $0.extent = parts[1] == "whole" ? T("extent.whole") : parts[1] == "knee" ? T("extent.knee") : T("extent.other") }
      case "scope": set { $0.measurementScope = parts[1] == "total" ? "total_reduction" : parts[1] }
      case "place": set { $0.sourceClauseIds = [] ; $0.meaningConfirmed = true }
      default: break
      }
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

  var body: some View {
    let rejected = line.status == "rejected"
    CardBox {
      HStack(alignment: .firstTextBaseline) {
        VStack(alignment: .leading, spacing: 2) {
          Text(Sentences(app.rules).whereOf(part: line.part, side: line.side).capitalizedFirst).font(.headline)
          Text(app.rules.ops[line.op]?.shown ?? line.op).font(.subheadline)
        }
        Spacer()
        if let amount = line.amount {
          Text("\(line.inputText ?? Pins.jsNumber(amount)) \(line.unit == "none" ? "?" : line.unit)")
            .font(Tokens.number(24)).monospaced()
        }
      }
      if line.basis != "unstated" && line.basis != "total" {
        Text(T("s6.basis.\(line.basis)")).font(.subheadline.weight(.semibold))
      }
      if let quote = line.quote, !quote.isEmpty {
        Text("\u{201C}\(quote)\u{201D}").font(.footnote).foregroundStyle(Tokens.inkSoft)
      }
      if let remark = line.remark { Text(remark).font(.footnote) }
      HStack {
        SourceChip(side: line.origin == "cloud" ? .cloud : line.origin == "device" ? .device : .hand)
        Spacer()
        if !locked && !rejected {
          Button(T("common.edit"), action: edit).frame(minHeight: Tokens.touch)
          Button(T("common.remove"), role: .destructive, action: remove).frame(minHeight: Tokens.touch)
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
    VStack(alignment: .leading, spacing: 6) {
      HStack(alignment: .top, spacing: 6) {
        PinIcon(red: red)
        Text(text).font(.subheadline.weight(.semibold)).foregroundStyle(red ? Tokens.pinRed : Tokens.thread)
      }
      FlowChips(items: pin.answers.map { ($0, PinAnswers.label($0, pin, line: line, rules: app.rules, units: app.units)) },
                answer: answer)
    }
    .padding(8)
    .background(RoundedRectangle(cornerRadius: 8).fill(red ? Tokens.card : Tokens.threadWash))
    .overlay(RoundedRectangle(cornerRadius: 8).stroke(red ? Tokens.pinRed : Tokens.thread, lineWidth: 1))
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
    WrapLayout(spacing: 8) {
      ForEach(items, id: \.code) { item in
        Button(item.label) { answer(item.code) }
          .font(.subheadline)
          .padding(.horizontal, 12).frame(minHeight: Tokens.touch)
          .background(Capsule().fill(Tokens.card))
          .overlay(Capsule().stroke(Tokens.ink, lineWidth: 1))
          .foregroundStyle(Tokens.ink)
      }
    }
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
