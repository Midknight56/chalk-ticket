import ChalkLogic
import Foundation
import HybridKit

/// C12: fills shared/ticket-template/ticket.html, the same way as web (shared/logic/template.ts) and Android
/// (logic/TicketHtml.kt). {{name}} is escaped text. {{#name}}...{{/name}}: a list repeats the part once per item, any
/// other value that is not empty shows it once. {{^name}}...{{/name}} shows the part only when the value is empty.
/// {{.}} is the list item. A name not found on the item is looked up outside it. Nothing else: no script, no raw HTML.
enum TicketHtml {
  private static let tag = try! NSRegularExpression(pattern: #"\{\{([#^]?)\s*([\w.]+)\s*\}\}"#)
  private static let anyTag = try! NSRegularExpression(pattern: #"\{\{([#^/])\s*([\w.]+)\s*\}\}"#)

  static func fill(_ template: String, _ data: JSONValue) -> String {
    render(template as NSString, [data]) as String
  }

  static func esc(_ s: String) -> String {
    var out = ""
    for c in s {
      switch c {
      case "&": out += "&amp;"
      case "<": out += "&lt;"
      case ">": out += "&gt;"
      case "\"": out += "&quot;"
      case "'": out += "&#39;"
      default: out.append(c)
      }
    }
    return out
  }

  private static func lookup(_ stack: [JSONValue], _ name: String) -> JSONValue? {
    if name == "." { return stack.last }
    for c in stack.reversed() {
      if case let .object(o) = c, let v = o[name] { return v }
    }
    return nil
  }

  private static func empty(_ v: JSONValue?) -> Bool {
    switch v {
    case nil, .null?, .bool(false)?: true
    case let .string(s)?: s.isEmpty
    case let .array(a)?: a.isEmpty
    default: false
    }
  }

  private static func text(_ v: JSONValue?) -> String {
    switch v {
    case let .string(s)?: s
    case let .number(n)?: n == n.rounded() && abs(n) < 1e15 ? String(Int(n)) : String(n)
    case .bool(true)?: "true"
    default: ""
    }
  }

  /// The range of the {{/name}} that closes a part opened before `from`.
  private static func close(_ t: NSString, _ name: String, from: Int) -> NSRange {
    var depth = 1
    for m in anyTag.matches(in: t as String, range: NSRange(location: from, length: t.length - from)) {
      guard t.substring(with: m.range(at: 2)) == name else { continue }
      if t.substring(with: m.range(at: 1)) == "/" {
        depth -= 1
        if depth == 0 { return m.range }
      } else {
        depth += 1
      }
    }
    preconditionFailure("ticket template: {{\(name)}} is not closed")
  }

  private static func render(_ t: NSString, _ stack: [JSONValue]) -> NSString {
    let out = NSMutableString()
    var i = 0
    while let m = tag.firstMatch(in: t as String, range: NSRange(location: i, length: t.length - i)) {
      out.append(t.substring(with: NSRange(location: i, length: m.range.location - i)))
      let kind = t.substring(with: m.range(at: 1))
      let name = t.substring(with: m.range(at: 2))
      let v = lookup(stack, name)
      let after = m.range.location + m.range.length
      if kind.isEmpty {
        if !empty(v) { out.append(esc(text(v))) }
        i = after
        continue
      }
      let c = close(t, name, from: after)
      let body = t.substring(with: NSRange(location: after, length: c.location - after)) as NSString
      if kind == "^" {
        if empty(v) { out.append(render(body, stack) as String) }
      } else if case let .array(items)? = v {
        for item in items { out.append(render(body, stack + [item]) as String) }
      } else if let v, !empty(v) {
        out.append(render(body, stack + [v]) as String)
      }
      i = c.location + c.length
    }
    out.append(t.substring(from: i))
    return out
  }
}

/// The one data object the page is filled from, as web's ticketData and Android TicketPaper.ticketData. Number,
/// garment, label and due date come from the version's snapshot, never the live ticket (R-10).
extension AppModel {
  static var ticketTemplate: String? {
    Bundle.main.url(forResource: "shared", withExtension: nil)
      .flatMap { try? String(contentsOf: $0.appending(path: "ticket-template/ticket.html"), encoding: .utf8) }
  }

  /// The work and amount of one line, as on web's lineCell: "Shorten 2.5 cm".
  static func ticketCell(_ l: VersionLine) -> String {
    let op = Words.shared?.ops[l.op]?.shown ?? l.op
    guard let nm = l.nm, let u = l.unit.flatMap(ChalkLogic.Unit.init(rawValue:)) else { return op }
    return "\(op) \(Units.amountText(nm, u))"
  }

  func ticketData(_ t: Ticket, _ v: Version, includeName: Bool, checked: Date, online: Bool) -> JSONValue {
    let s = v.ticketSnapshot
    var d: [String: JSONValue] = [
      "lang": .string("en"),
      "title": .string("\(T("app.name")) \(s.number)"),
      "number": .string(s.number),
      "garment": .string(T("garment.\(s.garment)")),
      "dueLabel": .string(T("s3.due")),
      "due": .string(DueText.short(s.dueDate)),
      "colPart": .string(T("s13.col.part")),
      "colRight": .string(T("s10.right")),
      "colLeft": .string(T("s10.left")),
    ]
    if !s.label.isEmpty { d["label"] = .string(s.label) }
    if s.rush { d["rush"] = .string(T("s3.rush")) }
    // 16.A4: the name only after "Include customer name" in this print or share step.
    if includeName, let name = customer(t.customerRef)?.name { d["customer"] = .string(name) }
    var order: [String] = []
    var byPart: [String: [VersionLine]] = [:]
    for l in v.lines {
      if byPart[l.part] == nil { order.append(l.part) }
      byPart[l.part, default: []].append(l)
    }
    d["rows"] = .array(order.flatMap { part in
      byPart[part]!.enumerated().map { i, l -> JSONValue in
        var r: [String: JSONValue] = ["part": .string(i == 0 ? Words.shared?.parts[part]?.shown ?? part : "")]
        switch l.side {
        case "left": r["right"] = .string(""); r["left"] = .string(Self.ticketCell(l))
        case "right": r["right"] = .string(Self.ticketCell(l)); r["left"] = .string("")
        default: r["both"] = .string(Self.ticketCell(l))
        }
        switch l.cut {
        case "cut": r["cut"] = .string(T("s10.cutMark"))
        case "turn_up": r["turn"] = .string(T("s10.noCut"))
        default: break
        }
        return .object(r)
      }
    })
    if !v.remarks.isEmpty {
      d["notesTitle"] = .string(T("s10.notes"))
      d["notes"] = .array(v.remarks.map(JSONValue.string))
    }
    d["total"] = .string("\(T("s4.total")): \(Price.formatMoney(v.totalMinor, currency: v.currency))")
    d["version"] = .string(T("s10.version", ["n": "\(v.n)", "code": v.code]))
    d["versionId"] = .string(v.id)
    d["approved"] = .string(T("s10.approvedAt", ["time": PaperSheet.time(v.approvedAt)]))
    if v.customerAgreedAt == nil { d["agreement"] = .string(T("s10.noAgreement")) }
    let sr = v.secondReader == "agreed" ? "s10.sr.agrees" : v.secondReader == "differs" ? "s10.sr.differs" : "s10.sr.notRun"
    d["secondReader"] = .string(T("s10.sr", ["state": T(sr)]))
    d["lastChecked"] = .string(T("s10.lastChecked", ["time": checked.formatted(date: .abbreviated, time: .shortened)]))
    if !online { d["offline"] = .string(T("s10.offline")) }
    if approvedOffline(t.id, v.id) { d["offlineApproval"] = .string(T("s10.offlineApproval")) }
    return .object(d)
  }

  /// The filled page. Every value is escaped by the fill rule, so HTML in a label or a remark prints as text (R-41).
  func ticketHtml(_ t: Ticket, _ v: Version, includeName: Bool, checked: Date = Date(), online: Bool? = nil) -> String? {
    guard let template = Self.ticketTemplate else { return nil }
    return TicketHtml.fill(template, ticketData(t, v, includeName: includeName, checked: checked, online: online ?? signal.isOnline))
  }
}
