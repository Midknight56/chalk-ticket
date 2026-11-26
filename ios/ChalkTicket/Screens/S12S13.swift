import ChalkLogic
import HybridKit
import SwiftUI

/// S12. Find a closed ticket. Picked up and cancelled tickets, newest first, 50 at a time.
struct HistoryScreen: View {
  @Environment(AppModel.self) private var app
  @Environment(\.dynamicTypeSize) private var textSize
  @State private var search = ""
  @State private var shown = 50

  var body: some View {
    let all = app.history.filter { t in
      let q = search.trimmingCharacters(in: .whitespaces).lowercased()
      return q.isEmpty || t.number.lowercased().contains(q) || t.label.lowercased().contains(q)
        || t.garment.title.lowercased().contains(q)
    }
    ScrollView {
      LazyVStack(alignment: .leading, spacing: Tokens.gap) {
        // The hint and the words typed wrap at large text sizes instead of being cut. Return ends the search, so a
        // line break never goes into it.
        TextField(T("s12.search"), text: $search, axis: .vertical)
          .onChange(of: search) { if search.contains("\n") { search = search.replacingOccurrences(of: "\n", with: "") } }
          .padding(.horizontal, Tokens.Space.l).padding(.vertical, Tokens.Space.s).frame(minHeight: Tokens.touch)
          .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
          .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
        if all.isEmpty { Text(T("s12.empty")).foregroundStyle(Tokens.inkSoft) }
        ForEach(all.prefix(shown)) { t in
          NavigationLink(value: t.id) {
            RowBox {
              GarmentIcon(garment: t.garment, size: Tokens.Size.rowIcon).accessibilityHidden(true)
              // At the accessibility text sizes the state goes under the label, so each word keeps a whole line.
              VStack(alignment: .leading, spacing: Tokens.Space.hair) {
                Text(t.number).font(Tokens.Fonts.numberField).monospaced()
                Text(t.label.isEmpty ? t.garment.title : t.label).font(Tokens.text(.subheadline)).lineLimit(textSize.isAccessibilitySize ? nil : 1)
                if textSize.isAccessibilitySize { Text(t.state.word).font(Tokens.text(.subheadline)) }
              }
              Spacer()
              if !textSize.isAccessibilitySize { Text(t.state.word).font(Tokens.text(.subheadline)) }
            }
          }
          .buttonStyle(.plain)
        }
        if all.count > shown {
          Button(T("s2.loadMore")) { shown += 50 }.buttonStyle(StitchButtonStyle(filled: false))
        }
      }
      .padding(Tokens.edge)
    }
    .background(Tokens.paper)
    .navigationTitle(T("s12.title"))
    .navigationBarTitleDisplayMode(.inline)
  }
}

/// S13. The shop's own price list: typed by hand, or pasted and read in the cloud (spec 5f), each found row kept or not.
struct PricesScreen: View {
  @Environment(AppModel.self) private var app
  var showGate: () -> Void
  @State private var editing: PriceRow?
  @State private var removing: PriceRow?
  @State private var paste: String?
  @State private var found: [FoundRow]?
  @State private var lines: [ImportLine] = []
  @State private var loading = false
  @State private var credentialWait = CredentialWait()
  @State private var note: String?

  var body: some View {
    let rows = app.priceRows
    VStack(spacing: Tokens.Space.none) {
      TopBar(title: T("s13.title"), showGate: showGate)
      ScrollView {
        LazyVStack(alignment: .leading, spacing: Tokens.gap) {
          HStack(spacing: Tokens.gap) {
            Button(T("s13.paste")) { paste = "" }.buttonStyle(StitchButtonStyle(filled: false)).disabled(!cloudOpen)
            Button(T("s13.add")) { editing = blank() }.buttonStyle(StitchButtonStyle())
          }
          if app.shop?.deviceOnly == true { Notice(text: T("s13.deviceOnly")) }
          if let note { Notice(text: note) }
          if let status = loading ? (credentialWait.text ?? T("s13.loading")) : app.prices.queuedCredentialWait {
            Text(status).font(Tokens.text(.headline)).accessibilityIdentifier("s13-loading")
          }
          if let f = found { foundList(f) } else if paste != nil { pasteBox }
          if rows.isEmpty && found == nil && paste == nil { Notice(text: T("s13.empty")) }
          ForEach(rows, id: \.id) { r in card(r) }
        }
        .padding(Tokens.edge)
      }
    }
    .background(Tokens.paper)
    .sheet(item: Binding(get: { editing.map(EditBox.init) }, set: { editing = $0?.row })) { box in
      PriceRowSheet(row: box.row) { saved in
        // The editor stays open until its save works (spec line 4034).
        if app.savePriceRow(saved) { editing = nil }
      }
    }
    .confirmationDialog(T("s13.removeAsk"), isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }),
                        titleVisibility: .visible) {
      Button(T("common.remove"), role: .destructive) { if let r = removing { app.removePriceRow(r) }; removing = nil }
      Button(T("common.cancel"), role: .cancel) { removing = nil }
    }
    .onAppear {
      if Launch.screen == "S13e", editing == nil { editing = rows.first ?? blank() }
    }
    .onChange(of: app.prices.found, initial: true) { _, rows in
      // A list that waited for signal has been read: its rows wait here for review.
      guard let rows else { return }
      found = (found ?? []) + rows
      lines += app.prices.foundLines
      app.prices.found = nil
      app.prices.foundLines = []
      note = app.prices.note
    }
  }

  private var cloudOpen: Bool { app.shop?.deviceOnly != true && app.config.isCloudOn }

  private var pasteBox: some View {
    VStack(alignment: .leading, spacing: Tokens.gap) {
      TextEditor(text: Binding(get: { paste ?? "" }, set: { paste = String($0.prefix(PriceService.maxText)) }))
        .frame(minHeight: Tokens.Size.pasteBox)
        .padding(Tokens.Space.editorInset)
        .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
        .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
        .accessibilityLabel(T("s13.paste"))
        .accessibilityIdentifier("paste")
      Button(app.signal.isOnline ? T("s13.read") : T("s5.readLater")) { readList() }
        .buttonStyle(StitchButtonStyle())
        .disabled((paste ?? "").trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || loading)
    }
  }

  private func readList() {
    let text = paste ?? ""
    loading = true
    note = nil
    Task {
      switch await app.prices.importList(text, credentialWait: credentialWait) {
      case let .rows(rows, dropped, read):
        found = rows
        lines = read
        note = app.prices.note ?? (dropped > 0 ? T("s13.dropped", ["n": "\(dropped)"]) : nil)
        paste = nil
      case .queued:
        note = T("s13.queued")
        paste = nil
      case .failed:
        note = app.prices.note ?? T("s13.partFailed")
      case .notSent:
        break
      }
      loading = false
    }
  }

  /// One step of the review: a heading, a line not imported, or the found rows (by index) on one line.
  enum ReviewItem: Hashable {
    case heading(String)
    case notImported(String)
    case rows([Int])
  }

  /// 16.A6 (web importReview): the review in the order of the list; each found row once, at its first line; rows on no
  /// line at the end.
  static func review(_ rows: [FoundRow], _ lines: [ImportLine]) -> [ReviewItem] {
    let at = Dictionary(rows.enumerated().map { ($0.element.row.id, $0.offset) }, uniquingKeysWith: { a, _ in a })
    var shown = Set<Int>()
    var out: [ReviewItem] = []
    for l in lines {
      switch l {
      case let .heading(t): out.append(.heading(t))
      case let .notImported(t): out.append(.notImported(t))
      case let .row(_, ids):
        let idx = ids.compactMap { at[$0] }.filter { !shown.contains($0) }
        shown.formUnion(idx)
        if !idx.isEmpty { out.append(.rows(idx)) }
      }
    }
    let rest = rows.indices.filter { !shown.contains($0) }
    if !rest.isEmpty { out.append(.rows(rest)) }
    return out
  }

  private func foundList(_ rows: [FoundRow]) -> some View {
    VStack(alignment: .leading, spacing: Tokens.gap) {
      ForEach(Array(Self.review(rows, lines).enumerated()), id: \.offset) { n, item in
        switch item {
        case let .heading(t):
          Text(t).font(Tokens.small).foregroundStyle(Tokens.inkSoft).accessibilityIdentifier("import-heading:\(n)")
        case let .notImported(t):
          HStack(alignment: .firstTextBaseline, spacing: Tokens.gap) {
            Text("\u{201C}\(t)\u{201D}").font(Tokens.small).foregroundStyle(Tokens.inkSoft)
            Spacer(minLength: Tokens.Space.s)
            Text(T("s13.notImported")).font(Tokens.small).foregroundStyle(Tokens.pinRed)
          }
          .accessibilityElement(children: .combine)
          .accessibilityIdentifier("import-skipped:\(n)")
        case let .rows(idx):
          ForEach(idx, id: \.self) { i in foundCard(rows[i], i) }
        }
      }
      Button(T("s13.saveRows")) {
        let n = app.prices.save(rows)
        note = T("s13.done", ["added": "\(n)", "dropped": "\(rows.count - n)"])
        found = nil
        lines = []
      }
      .buttonStyle(StitchButtonStyle())
    }
  }

  private func foundCard(_ f: FoundRow, _ i: Int) -> some View {
    CardBox {
      Text("\u{201C}\(f.row.quote)\u{201D}").font(Tokens.small)
      let label = displayPriceLabel(f.row.label, quote: f.row.quote)
      Text("\(label) · \(Price.formatMoney(f.row.priceMinor, currency: app.shop?.currency ?? "CAD"))").font(Tokens.text(.headline))
      if f.row.pins.contains(.twoPrices) { pin(T("s13.pin.twoPrices")) }
      if f.row.pins.contains(.check) { pin(T("s13.pin.check")) }
      Toggle(T("s13.keep"), isOn: Binding(get: { found?[i].keep ?? f.keep }, set: { found?[i].keep = $0 }))
        .frame(minHeight: Tokens.touch)
    }
    .accessibilityIdentifier("found:\(i)")
  }

  private func pin(_ text: String) -> some View {
    HStack(spacing: Tokens.Space.s) {
      PinIcon(red: false)
      Text(text).font(Tokens.small).foregroundStyle(Tokens.thread)
    }
  }

  private struct EditBox: Identifiable {
    var row: PriceRow
    var id: String { row.id }
  }

  private func blank() -> PriceRow {
    PriceRow(id: ULID.make(), label: nil, garment: "any", part: "any", op: "shorten", priceMinor: 0,
             currency: app.shop?.currency, chargeScope: "each_side", now: nil)
  }

  private func any(_ value: String, _ shown: String?) -> String { value == "any" ? T("s13.any") : (shown ?? value).capitalizedFirst }

  private func card(_ r: PriceRow) -> some View {
    let rules = app.rules
    let label = r.displayedLabel.flatMap { $0.isEmpty ? nil : $0 }
    return Button { editing = r } label: {
      VStack(alignment: .leading, spacing: Tokens.Space.s) {
        HStack(alignment: .firstTextBaseline) {
          Text(label ?? (rules.ops[r.op]?.shown ?? r.op).capitalizedFirst).font(Tokens.text(.headline))
          Spacer()
          Text(Price.formatMoney(r.priceMinor, currency: r.currency ?? app.shop?.currency ?? "CAD"))
            .font(Tokens.Fonts.amountRow)
        }
        Text([any(r.garment, Garment(rawValue: r.garment)?.title), any(r.part, rules.parts[r.part]?.shown),
              (rules.ops[r.op]?.shown ?? r.op), T("chargeScope.\(r.chargeScope)")].joined(separator: " · "))
          .font(Tokens.text(.subheadline))
      }
      .foregroundStyle(Tokens.ink)
      .padding(Tokens.gap)
      .frame(maxWidth: .infinity, alignment: .leading)
      .background(RoundedRectangle(cornerRadius: Tokens.corner).fill(Tokens.card))
      .overlay(RoundedRectangle(cornerRadius: Tokens.corner).stroke(Tokens.ink, lineWidth: Tokens.Stroke.thin))
    }
    .buttonStyle(.plain)
    .contextMenu { Button(T("common.remove"), role: .destructive) { removing = r } }
    .accessibilityAction(named: T("common.remove")) { removing = r }
  }
}

/// The price row sheet: label, garment or Any, part or Any, operation, price and how it is charged.
struct PriceRowSheet: View {
  @Environment(AppModel.self) private var app
  @Environment(\.dismiss) private var dismiss
  var row: PriceRow
  var save: (PriceRow) -> Void
  @State private var label = ""
  @State private var garment = "any"
  @State private var part = "any"
  @State private var op = "shorten"
  @State private var price = ""
  @State private var scope = "each_side"
  @State private var error = false

  var body: some View {
    let rules = app.rules
    let currency = row.currency ?? app.shop?.currency ?? "CAD"
    NavigationStack {
      Form {
        Section {
          TextField(T("s13.col.job"), text: $label, prompt: Text(T("s13.col.job")).foregroundStyle(Tokens.inkSoft))
            .onChange(of: label) { _, v in if v.count > 60 { label = String(v.prefix(60)) } }
          Picker(T("s13.col.garment"), selection: $garment) {
            Text(T("s13.any")).tag("any")
            ForEach(rules.enums.GARMENTS, id: \.self) { Text(Garment(rawValue: $0)?.title ?? $0).tag($0) }
          }
          Picker(T("s13.col.part"), selection: $part) {
            Text(T("s13.any")).tag("any")
            ForEach(rules.enums.PARTS, id: \.self) { Text((rules.parts[$0]?.shown ?? $0).capitalizedFirst).tag($0) }
          }
          Picker(T("s13.col.do"), selection: $op) {
            ForEach(rules.enums.OPS.filter { $0 != "cancel" }, id: \.self) { Text(rules.ops[$0]?.shown ?? $0).tag($0) }
          }
        }
        Section(T("s13.col.price")) {
          TextField(T("s13.col.price"), text: $price, prompt: Text("25.00").foregroundStyle(Tokens.inkSoft))
            .keyboardType(.decimalPad)
            .font(Tokens.Fonts.numberField)
          if error { Text(T("s11.err")).font(Tokens.text(.footnote)).foregroundStyle(Tokens.pinRed) }
          Picker(T("s13.col.scope"), selection: $scope) {
            ForEach(["each_side", "both", "whole_garment"], id: \.self) { Text(T("chargeScope.\($0)")).tag($0) }
          }
        }
      }
      .scrollContentBackground(.hidden)
      .background(Tokens.paper)
      .tint(Tokens.leaf)
      .navigationTitle(T("s13.title"))
      .navigationBarTitleDisplayMode(.inline)
      .toolbar {
        ToolbarItem(placement: .cancellationAction) { Button(T("common.cancel")) { dismiss() } }
        ToolbarItem(placement: .confirmationAction) {
          Button(T("common.save")) {
            guard case .ok(let minor) = Units.parsePriceField(price, digits: Price.currencyDigits(currency)) else {
              error = true
              return
            }
            var r = row
            // Editing another field keeps the original label.
            if label != (row.displayedLabel ?? "") { r.label = label.isEmpty ? nil : label }
            r.garment = garment
            r.part = part
            r.op = op
            r.priceMinor = minor
            r.chargeScope = scope
            save(r)
          }
        }
      }
      .onAppear {
        label = row.displayedLabel ?? ""
        garment = row.garment
        part = row.part
        op = row.op
        scope = row.chargeScope
        price = row.priceMinor == 0 && row.createdAt == nil ? "" : ApproveScreen.plain(row.priceMinor, digits: Price.currencyDigits(currency))
      }
    }
  }
}

extension PriceRow {
  var displayedLabel: String? {
    guard origin == "cloud", let label else { return label }
    return displayPriceLabel(label, quote: quote)
  }
}

private func displayPriceLabel(_ label: String, quote: String?) -> String {
  // The importer can use the source excerpt as the label when the answer leaves it blank.
  if let quote, label == PriceList.shortLabel("", quote) { return label }
  return plainAnswer(label)
}
