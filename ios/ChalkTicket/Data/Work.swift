import ChalkLogic
import Foundation

/// One line of an approved version (version.schema.json).
struct VersionLine: Codable, Equatable, Identifiable {
  var key: String
  var part: String
  var side: String
  var op: String
  var kind: String
  var amount: Double?
  var unit: String?
  var inputText: String?
  var approx: Bool?
  var nm: Int?
  /// cut, turn_up or na.
  var cut: String
  var priceMinor: Int
  var priceRowId: String?
  var remark: String?
  var sentence: String
  var sourceLineId: String?
  var sourceFittingId: String?
  var extent: String?
  var measurementScope: String?

  var id: String { key }
}

struct TicketSnapshot: Codable, Equatable {
  var number: String
  var garment: String
  var label: String
  var dueDate: String
  var rush: Bool
  var shopName: String
}

/// An approved version. Written once, never changed.
struct Version: Codable, Equatable, Identifiable {
  var schemaVersion = 1
  var id: String
  var n: Int
  var fittingId: String
  var basedOnVersion: String?
  var fittingSeq: Int
  var lines: [VersionLine]
  var remarks: [String]
  var currency: String
  var taxPct: Double
  var rushPct: Double
  var subtotalMinor: Int
  var rushMinor: Int
  var taxMinor: Int
  var totalMinor: Int
  var customerAgreedAt: String?
  var secondReader: String
  var code: String
  var ticketSnapshot: TicketSnapshot
  var approvalDigest: String
  var approvedAt: String
  var approvedOn = "ios"
}

/// The words of `shared/rules/strings.en.json`, with `{name}` filled.
@MainActor
func T(_ key: String, _ vars: [String: String] = [:]) -> String {
  Sentences.fill(Words.shared?.strings[key] ?? key, vars)
}

@MainActor
enum Words {
  static var shared: Rules?
}

extension AppModel {
  // MARK: Reading

  var shopUnit: ChalkLogic.Unit { ChalkLogic.Unit(rawValue: shop?.unit ?? "cm") ?? .cm }

  func fittings(_ ticketId: String) -> [Fitting] {
    _ = revision
    return workspace.all("fitting/\(ticketId)", as: Fitting.self).sorted { $0.seq < $1.seq }
  }

  func versions(_ ticketId: String) -> [Version] {
    _ = revision
    return workspace.all("version/\(ticketId)", as: Version.self).sorted { $0.n < $1.n }
  }

  /// A check that was still running at approval can finish on the fitting after the version is sealed.
  func secondReaderStatus(_ ticketId: String, _ version: Version) -> String {
    guard version.secondReader == "waiting" else { return version.secondReader }
    return fittings(ticketId).first { $0.id == version.fittingId }?.secondReader?.status ?? "waiting"
  }

  static func secondReaderTicketWords(_ status: String) -> String {
    let state: String
    switch status {
    case "agreed": state = T("s10.sr.agrees")
    case "differs": state = T("s10.sr.differs")
    case "waiting": state = "waiting"
    case "failed": return T("s9.sr.failed")
    case "off": state = "off"
    default: state = T("s10.sr.notRun")
    }
    return T("s10.sr", ["state": state])
  }

  var priceRows: [PriceRow] {
    _ = revision
    return workspace.all("price-row", as: PriceRow.self).sorted { ($0.label ?? "", $0.id) < ($1.label ?? "", $1.id) }
  }

  var history: [Ticket] {
    tickets.filter { $0.state == .pickedUp || $0.state == .cancelled }.sorted { $0.updatedAt > $1.updatedAt }
  }

  /// The current state of a ticket from its confirmed fittings.
  func currentState(_ ticketId: String, uptoSeq: Int? = nil) -> ComputedState {
    StateEngine(rules).compute(fittings(ticketId), shopUnit: shopUnit, uptoSeq: uptoSeq)
  }

  func pins(_ ticket: Ticket, _ fitting: Fitting) -> PinResult {
    let clauses = (fitting.review?.clauses ?? []).map { PinClause(id: $0.id, start: $0.start, end: $0.end, decision: $0.decision) }
    let allowances = ticket.allowances.compactMap { a in
      ChalkLogic.Unit(rawValue: a.unit).map { PinAllowance(part: a.part, side: a.side, amount: a.amount, unit: $0) }
    }
    return Pins(rules).pinsFor(fitting: fitting, earlier: fittings(ticket.id), clauses: clauses, garment: ticket.garment.rawValue,
                               allowances: allowances, shopUnit: shopUnit)
  }

  // MARK: Fittings

  /// A new draft fitting with the masked note and its clauses.
  func newFitting(_ ticket: Ticket, note raw: String) -> Fitting {
    let now = Dates.stamp()
    var f = Fitting(id: ULID.make(), seq: fittings(ticket.id).count + 1, status: "draft", lines: [])
    f.schemaVersion = 1
    f.readBy = "none"
    f.remarks = []
    f.dropped = []
    f.removedKeys = []
    f.asymOk = []
    // Waiting only once Confirm starts the second reader (SecondReadService.start).
    f.secondReader = .init(status: "off")
    f.createdOn = "ios"
    f.createdAt = now
    f.updatedAt = now
    setNote(&f, raw, ticket: ticket)
    return f
  }

  /// S5's draft save after a pause in typing: the masked note, saved on the device (R-20).
  @discardableResult
  func saveNoteDraft(_ ticket: Ticket, _ fitting: Fitting?, _ text: String) -> Fitting? {
    var f = fitting ?? newFitting(ticket, note: text)
    if fitting != nil { setNote(&f, text, ticket: ticket) }
    return saveFitting(ticket, f) ? f : nil
  }

  /// Masks and normalizes the note, then cuts it into clauses again.
  func setNote(_ f: inout Fitting, _ raw: String, ticket: Ticket) {
    let note = maskedNote(raw, ticket: ticket)
    f.noteText = note
    let clauses = Chunker(rules).splitClauses(note).map {
      ClauseReview(id: ULID.make(), start: $0.start, end: $0.end, decision: "pending", lineIds: [])
    }
    f.review = .init(noteDigest: Digest.sha256Hex(note), clauses: clauses)
  }

  func maskedNote(_ raw: String, ticket: Ticket) -> String {
    let name = customer(ticket.customerRef)?.name
    return Chunker.normalizeNote(Mask.mask(String(raw.prefix(rules.limits.noteMaxChars)), customerName: name))
  }

  @discardableResult
  func saveFitting(_ ticket: Ticket, _ fitting: Fitting) -> Bool {
    var f = fitting
    f.updatedAt = Dates.stamp()
    // firestore.rules takes a fitting past draft only with confirmedAt; Confirm lines sets it, and any other path that
    // saves a confirmed fitting gets the save time, so no confirmed fitting can go up without it.
    if f.status != "draft", f.confirmedAt == nil { f.confirmedAt = f.updatedAt }
    do {
      try workspace.put([("fitting", "\(ticket.id)/\(f.id)", f)])
      revision += 1
      return true
    } catch {
      lastError = "Not saved. \(error)"
      return false
    }
  }

  /// Confirm lines (S6): every proposed line becomes confirmed, the fitting locks, the ticket moves to "To approve".
  func confirmFitting(_ ticket: Ticket, _ fitting: Fitting) -> Bool {
    var f = fitting
    let now = Dates.stamp()
    for i in f.lines.indices where f.lines[i].status == "proposed" { f.lines[i].status = "confirmed" }
    if var review = f.review {
      for i in review.clauses.indices where review.clauses[i].decision == "pending" {
        let c = review.clauses[i]
        review.clauses[i].lineIds = f.lines.filter { ($0.quoteStart ?? -1) >= 0 && $0.quoteStart! < c.end && c.start < ($0.quoteEnd ?? 0) }
          .map(\.id)
        review.clauses[i].decision = "work_shown"
      }
      f.review = review
    }
    f.status = "confirmed"
    f.confirmedAt = now
    if f.readBy == "none" { f.readBy = "manual" }
    guard saveFitting(ticket, f) else { return false }
    var t = ticket
    t.fittingCount = fittings(ticket.id).count
    t.openPins = 0
    if t.currentVersion > 0 { t.stale = true }
    if t.state == .draft || t.state == .approved { t.state = .fitted }
    return saveTicket(t)
  }

  // MARK: Approval

  /// "Cut" or "Turn up" for a shorten line: one choice per side key, each tied to the key, op and amount (R14).
  func cutChoice(_ ticket: Ticket, _ l: StateLine) -> String? {
    guard let nm = l.nm else { return nil }
    let found = l.keys.map { k in
      ticket.cutChoices.first { $0.key == k && $0.nm == nm && $0.instructionDigest == Approval.cutDigest(k, l.op, nm) }?.choice
    }
    guard let first = found.first ?? nil, found.allSatisfy({ $0 == first }) else { return nil }
    return first
  }

  /// Stores the choice for every side key of the line, replacing an older choice for each key.
  @discardableResult
  func setCut(_ ticket: Ticket, _ l: StateLine, _ choice: String) -> Bool {
    guard let nm = l.nm else { return false }
    var records = ticket.cutChoices.map { CutChoiceRecord(key: $0.key, choice: $0.choice, nm: $0.nm, instructionDigest: $0.instructionDigest) }
    for k in l.keys { records = Approval.chooseCut(records, key: k, op: l.op, nm: nm, choice: choice) }
    var t = ticket
    t.cutChoices = records.map { CutChoice(key: $0.key, choice: $0.choice, nm: $0.nm, instructionDigest: $0.instructionDigest) }
    return saveTicket(t)
  }

  /// The matched price row for a line, priced twice for both sides when charged each side. Nil rows ask the tailor.
  func matchedPrice(_ ticket: Ticket, _ l: StateLine) -> (minor: Int, rowId: String?, choose: [PriceRow]) {
    switch Price.matchRow(priceRows, garment: ticket.garment.rawValue, part: l.part, op: l.op) {
    case .row(let r): (Price.linePrice(side: l.side, priceMinor: r.priceMinor, chargeScope: r.chargeScope), r.id, [])
    case .choose(let rows): (0, nil, rows)
    case .none: (0, nil, [])
    }
  }

  /// The lines of a version from the current state, each with its price and cut choice (S9).
  func versionLines(_ ticket: Ticket, _ lines: [StateLine], price: (StateLine) -> (minor: Int, rowId: String?)) -> [VersionLine] {
    let s = Sentences(rules)
    return lines.map { l in
      let p = price(l)
      let unit = l.unit == "cm" || l.unit == "in" ? l.unit : nil
      let isCut = l.op == "shorten" && l.kind == .change
      return VersionLine(key: String(l.keys.joined(separator: ",").prefix(60)), part: l.part, side: l.side.rawValue, op: l.op,
                         kind: l.kind.rawValue, amount: nil, unit: unit, inputText: nil, approx: l.approx,
                         nm: (l.nm ?? 0) >= 1 ? l.nm : nil, cut: isCut ? (cutChoice(ticket, l) ?? "na") : "na",
                         priceMinor: p.minor, priceRowId: p.rowId, remark: l.remark, sentence: String(s.sentence(l).prefix(240)),
                         sourceLineId: l.sourceLineIds.first.flatMap { $0.count == 26 ? $0 : nil }, sourceFittingId: nil,
                         extent: l.extent, measurementScope: l.measurementScope)
    }
  }

  /// Totals at the shop's rates.
  func totals(_ ticket: Ticket, subtotal: Int) -> Totals {
    Price.totals(subtotal, rush: ticket.rush, rushPct: shop?.rushPct ?? 0, taxPct: shop?.taxPct ?? 0, limits: rules.limits)
  }

  /// Writes the version and the ticket head in one store write. Returns the version.
  func approve(_ ticket: Ticket, lines: [VersionLine], totals: Totals, agreedAt: String?) -> Version? {
    guard let shop, let last = fittings(ticket.id).last(where: { $0.status == "confirmed" }) else { return nil }
    let n = versions(ticket.id).count + 1
    let snapshot = TicketSnapshot(number: ticket.number, garment: ticket.garment.rawValue, label: ticket.label,
                                  dueDate: ticket.dueDate, rush: ticket.rush, shopName: shop.shopName)
    let code = VersionCode.code(number: ticket.number, n: n,
                                lines: lines.map { VersionCode.Line(key: $0.key, nm: $0.nm, cut: $0.cut, priceMinor: $0.priceMinor) },
                                totalMinor: totals.totalMinor)
    let draft: [String: Any] = [
      "lines": lines.map { (try? JSONSerialization.jsonObject(with: JSONEncoder().encode($0))) ?? [:] },
      "remarks": ticket.remarks,
      "taxMilli": Int((shop.taxPct * 1000).rounded()), "rushMilli": Int((shop.rushPct * 1000).rounded()),
      "subtotalMinor": totals.subtotalMinor, "rushMinor": totals.rushMinor, "taxMinor": totals.taxMinor,
      "totalMinor": totals.totalMinor,
      "ticketSnapshot": ["number": snapshot.number, "garment": snapshot.garment, "label": snapshot.label,
                         "dueDate": snapshot.dueDate, "rush": snapshot.rush, "shopName": snapshot.shopName],
      "customerAgreed": agreedAt != nil,
    ]
    guard let digest = try? Digest.approvalDigest(draft) else { return nil }
    let now = Dates.stamp()
    let version = Version(id: ULID.make(), n: n, fittingId: last.id, basedOnVersion: ticket.currentVersionId,
                          fittingSeq: last.seq, lines: lines, remarks: ticket.remarks, currency: shop.currency,
                          taxPct: shop.taxPct, rushPct: shop.rushPct, subtotalMinor: totals.subtotalMinor,
                          rushMinor: totals.rushMinor, taxMinor: totals.taxMinor, totalMinor: totals.totalMinor,
                          customerAgreedAt: agreedAt, secondReader: last.secondReader?.status ?? "off", code: code,
                          ticketSnapshot: snapshot, approvalDigest: digest, approvedAt: now)
    var t = ticket
    t.state = .approved
    t.currentVersion = n
    t.currentVersionId = version.id
    t.approvedFittingSeq = last.seq
    t.stale = false
    t.updatedAt = now
    do {
      try workspace.put([("version", "\(ticket.id)/\(version.id)", version), ("ticket", t.id, t)])
      revision += 1
      // 16.A9 step 7: an approval with no signal is not checked against other devices until it reaches the account.
      if !signal.isOnline { defaults.set(now, forKey: Self.offlineApprovalKey + version.id) }
      reload()
      return version
    } catch {
      lastError = T("s9.error")
      return nil
    }
  }

  static let offlineApprovalKey = "chalk-ticket.offlineApproval."

  /// The S10 line s10.offlineApproval: approved with no signal, and the version is not in the account yet (Android
  /// `approvedOffline`).
  func approvedOffline(_ ticketId: String, _ versionId: String) -> Bool {
    defaults.string(forKey: Self.offlineApprovalKey + versionId) != nil && unsynced.contains("version/\(ticketId)/\(versionId)")
  }

  func setState(_ ticket: Ticket, _ state: TicketState, paidMinor: Int? = nil, remark: String? = nil) {
    var t = ticket
    t.state = state
    if state == .pickedUp {
      t.pickedUpAt = Dates.stamp()
      t.paidMinor = paidMinor
    }
    if let remark, !remark.isEmpty { t.remarks.append(String(remark.prefix(280))) }
    saveTicket(t)
  }

  // MARK: Prices

  @discardableResult
  func savePriceRow(_ row: PriceRow) -> Bool {
    var r = row
    let now = Dates.stamp()
    r.updatedAt = now
    if r.createdAt == nil { r.createdAt = now }
    if r.currency == nil { r.currency = shop?.currency }
    do {
      try workspace.put([("price-row", r.id, r)])
      revision += 1
      return true
    } catch {
      lastError = "Not saved. \(error)"
      return false
    }
  }

  func removePriceRow(_ row: PriceRow) {
    try? workspace.remove("price-row", row.id)
    revision += 1
  }
}

extension AppModel {
  /// "Add the instruction to the note" (16.A15 S7, web work.ts addToNote): a line with no note source puts its code
  /// built sentence at the end of the note, one space before it, as a new pending clause linked to the line. Earlier
  /// clauses stay. Nil when the line has a source or the note would pass its limit. Offsets count UTF-16, as the web.
  func addToNote(_ f: Fitting, lineId: String) -> Fitting? {
    guard let i = f.lines.firstIndex(where: { $0.id == lineId }), (f.lines[i].quoteStart ?? -1) < 0 else { return nil }
    let l = f.lines[i]
    let sentence = Sentences(rules).sentence(part: l.part, side: l.side, op: l.op, kind: .change, nm: l.nm, unit: l.unit)
    let old = f.noteText ?? ""
    let sep = old.isEmpty || old.last?.isWhitespace == true ? "" : " "
    let start = (old as NSString).length + (sep as NSString).length
    let end = start + (sentence as NSString).length
    guard end <= rules.limits.noteMaxChars else { return nil }
    var out = f
    let note = old + sep + sentence
    out.noteText = note
    let clause = ClauseReview(id: ULID.make(), start: start, end: end, decision: "pending", lineIds: [l.id])
    out.lines[i].quote = sentence
    out.lines[i].quoteStart = start
    out.lines[i].quoteEnd = end
    out.lines[i].sourceClauseIds = [clause.id]
    out.review = .init(noteDigest: Digest.sha256Hex(note), clauses: (f.review?.clauses ?? []) + [clause])
    return out
  }
}
