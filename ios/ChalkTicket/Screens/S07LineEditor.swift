import ChalkLogic
import SwiftUI

/// S7. Add or change one line by hand. Complete without any model.
struct LineEditor: View {
  @Environment(AppModel.self) private var app
  @Environment(\.dismiss) private var dismiss
  var ticket: Ticket
  var fitting: Fitting
  var draft: LineDraft
  /// The saved line, and true when its sentence goes into the note too.
  var save: (Line, Bool) -> Void

  @State private var part = ""
  @State private var op = "shorten"
  @State private var side = Side.none
  @State private var amountText = ""
  @State private var unit = ""
  @State private var basis = "total"
  @State private var cloth = ""
  @State private var remark = ""
  @State private var extent = ""
  @State private var extentOther = ""
  @State private var scope = ""
  @State private var errors: [String: String] = [:]

  private var parts: [String] {
    let own = app.rules.garments[ticket.garment.rawValue]?.parts ?? app.rules.enums.PARTS
    return own.contains("other") ? own : own + ["other"]
  }
  private var sided: String { app.rules.parts[part]?.sided ?? "may" }
  private var ops: [String] { app.rules.enums.OPS.filter { $0 != "cancel" } }

  var body: some View {
    NavigationStack {
      Form {
        if let quote = draft.line?.quote ?? draft.clause?.text, !quote.isEmpty {
          Section(T("s7.quote")) { Text("\u{201C}\(quote)\u{201D}").foregroundStyle(Tokens.ink) }
        }
        Section {
          Picker(T("s7.part"), selection: $part) {
            ForEach(parts, id: \.self) { Text((app.rules.parts[$0]?.shown ?? $0).capitalizedFirst).tag($0) }
          }
          Picker(T("s7.do"), selection: $op) {
            ForEach(ops, id: \.self) { Text(app.rules.ops[$0]?.shown ?? $0).tag($0) }
          }
          if sided != "never" {
            Picker(T("s7.side"), selection: $side) {
              ForEach(Side.allCases, id: \.self) { Text(T("side.\($0.rawValue)")).tag($0) }
            }
            .pickerStyle(.segmented)
            fieldError("side")
          }
        }
        Section {
          TextField(T("s7.amount"), text: $amountText, prompt: Text("1.5").foregroundStyle(Tokens.inkSoft))
            .keyboardType(.numbersAndPunctuation)
            .font(Tokens.Fonts.numberField)
          fieldError("amount")
          Picker(T("s7.unit"), selection: $unit) {
            Text(T("s7.pick")).tag("")
            ForEach(unitOrder, id: \.self) { Text($0).tag($0) }
          }
          .pickerStyle(.segmented)
          fieldError("unit")
          Picker(T("s7.basis"), selection: $basis) {
            ForEach(["total", "additional", "finished", "same_as_before"], id: \.self) { Text(T("s7.basis.\($0)")).tag($0) }
          }
        }
        if op == "let_out" || op == "lengthen" {
          Section(T("s7.cloth")) {
            TextField(T("s7.cloth"), text: $cloth, prompt: Text("2").foregroundStyle(Tokens.inkSoft))
              .keyboardType(.numbersAndPunctuation)
          }
        }
        if op == "taper" {
          Section {
            Picker(T("s7.extent"), selection: $extent) {
              Text(T("s7.pick")).tag("")
              ForEach(["whole", "knee", "other"], id: \.self) { Text(T("extent.\($0)")).tag($0) }
            }
            if extent == "other" {
              TextField(T("s7.extent"), text: $extentOther, prompt: Text(T("extent.other")).foregroundStyle(Tokens.inkSoft))
                .onChange(of: extentOther) { _, v in if v.count > 120 { extentOther = String(v.prefix(120)) } }
                .accessibilityIdentifier("extent-other")
            }
            Picker(T("s7.scope"), selection: $scope) {
              Text(T("s7.pick")).tag("")
              ForEach(["total_reduction", "each_seam", "each_side"], id: \.self) {
                Text(T("scope.\($0 == "total_reduction" ? "total" : $0)")).tag($0)
              }
            }
          }
        }
        Section(T("s7.remark")) {
          TextField(T("s7.remark"), text: $remark, prompt: Text(T("s7.remark")).foregroundStyle(Tokens.inkSoft))
            .onChange(of: remark) { _, v in if v.count > 120 { remark = String(v.prefix(120)) } }
        }
        if noSource {
          Section {
            Button(T("s7.addToNote")) { trySave(addToNote: true) }.accessibilityIdentifier("add-to-note")
          }
        }
      }
      .scrollContentBackground(.hidden)
      .background(Tokens.paper)
      .tint(Tokens.leaf)
      .navigationTitle(T("s7.title"))
      .navigationBarTitleDisplayMode(.inline)
      .toolbar {
        ToolbarItem(placement: .cancellationAction) { Button(T("common.cancel")) { dismiss() } }
        ToolbarItem(placement: .confirmationAction) { Button(T("common.save")) { trySave() } }
      }
      .onAppear(perform: load)
    }
  }

  /// The shop's unit is shown first; no default is applied (S7).
  private var unitOrder: [String] { app.shop?.unit == "in" ? ["in", "cm"] : ["cm", "in"] }

  @ViewBuilder
  private func fieldError(_ key: String) -> some View {
    if let e = errors[key] { Text(e).font(Tokens.text(.footnote)).foregroundStyle(Tokens.pinRed) }
  }

  private func load() {
    if let l = draft.line {
      part = l.part
      op = l.op == "cancel" ? "other" : l.op
      side = l.side
      amountText = l.inputText ?? l.amount.map(Pins.jsNumber) ?? ""
      unit = l.unit == "none" ? "" : l.unit
      basis = l.basisResolved ?? (l.basis == "unstated" ? "total" : l.basis)
      remark = l.remark ?? ""
      let taper = Self.taperChoice(l.extent)
      extent = taper.choice
      extentOther = taper.other
      scope = l.measurementScope ?? ""
      if let a = ticket.allowances.first(where: { $0.part == l.part }) { cloth = Pins.jsNumber(a.amount) }
    } else {
      part = parts.first ?? "other"
    }
  }

  /// A line with no note source can put its instruction in the note, linked (16.A15 S7).
  private var noSource: Bool { draft.clause == nil && (draft.line?.quoteStart ?? -1) < 0 }

  private func trySave(addToNote: Bool = false) {
    errors = [:]
    var line = draft.line ?? Line(id: ULID.make(), part: part, op: op, side: .none, unit: "none", basis: "total",
                                  status: "edited", origin: "manual")
    line.part = part
    line.op = op
    line.side = sided == "never" ? .none : side
    line.basis = basis
    line.basisResolved = nil
    line.remark = remark.isEmpty ? nil : remark
    // 16.A2: a taper keeps its extent and scope through an edit; another op has neither.
    let taper = Self.taperValues(op: op, choice: extent, other: extentOther, scope: scope)
    line.extent = taper.extent
    line.measurementScope = taper.scope
    line.status = "edited"
    if let c = draft.clause {
      line.quote = c.text
      line.quoteStart = c.start
      line.quoteEnd = c.end
      line.sourceClauseIds = [c.id]
    }
    // Manual lines answer for themselves: these checks are done here, not as pins.
    line.meaningConfirmed = true
    if sided == "must" && line.side == .none { errors["side"] = T("s7.err.side") }
    let needs = app.rules.ops[op]?.needsAmount ?? false
    if amountText.trimmingCharacters(in: .whitespaces).isEmpty {
      line.amount = nil
      line.inputText = nil
      line.nm = nil
      line.unit = "none"
      if needs && basis != "same_as_before" { errors["amount"] = T("s7.err.amount") }
    } else {
      switch app.units.parseAmountField(amountText) {
      case .ok(let v) where v.value > 0:
        line.amount = v.value
        line.inputText = String(amountText.prefix(24))
        if unit.isEmpty {
          errors["unit"] = T("s7.err.unit")
        } else {
          line.unit = unit
          line.nm = Units.nmOf(v, ChalkLogic.Unit(rawValue: unit)!).nm
        }
      default:
        errors["amount"] = T("s7.err.number")
      }
    }
    guard errors.isEmpty else { return }
    saveCloth()
    save(line, addToNote)
  }

  /// "Cloth there to let out" lives on the ticket (rule R12).
  private func saveCloth() {
    guard op == "let_out" || op == "lengthen", !cloth.isEmpty, case .ok(let v) = app.units.parseAmountField(cloth),
          let u = unit.isEmpty ? app.shop?.unit : unit else { return }
    var t = ticket
    t.allowances.removeAll { $0.part == part }
    t.allowances.append(Allowance(part: part, side: "none", amount: v.value, unit: u))
    app.saveTicket(t)
  }
}

/// What S7 saves for a taper line (16.A2): `extent` and `measurementScope`, or nothing.
struct TaperValues: Equatable {
  var extent: String?
  var scope: String?
}

/// "Taper from" as S7 shows it: whole, knee or other, and the other text.
struct TaperChoice: Equatable {
  var choice: String
  var other: String
}

extension LineEditor {
  /// Only a taper line has them; "other" saves its text (at most 120 characters), whole and knee save their code.
  static func taperValues(op: String, choice: String, other: String, scope: String) -> TaperValues {
    guard op == "taper" else { return TaperValues(extent: nil, scope: nil) }
    let text = choice == "other" ? String(other.trimmingCharacters(in: .whitespaces).prefix(120)) : choice
    return TaperValues(extent: text.isEmpty ? nil : text, scope: scope.isEmpty ? nil : scope)
  }

  /// A saved extent back into the S7 fields, so an edit keeps it.
  static func taperChoice(_ extent: String?) -> TaperChoice {
    guard let extent, !extent.isEmpty else { return TaperChoice(choice: "", other: "") }
    return extent == "whole" || extent == "knee" ? TaperChoice(choice: extent, other: "") : TaperChoice(choice: "other", other: extent)
  }
}
