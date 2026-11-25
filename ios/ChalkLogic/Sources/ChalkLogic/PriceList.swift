import Foundation

// Port of shared/logic/priceList.ts. Price list import (spec 5f, C6): the model proposes rows; this code keeps only rows
// whose quote is in the text and whose price is a number written in that quote.

/// One row as the model writes it (`schemas/ai/prices.wire.json`).
public struct WirePrice: Codable, Equatable, Sendable {
  public var label: String
  public var garment: String
  public var part: String
  public var op: String
  public var price: Double
  public var quote: String

  public init(label: String, garment: String, part: String, op: String, price: Double, quote: String) {
    self.label = label
    self.garment = garment
    self.part = part
    self.op = op
    self.price = price
    self.quote = quote
  }
}

/// The pins on a found row: the same job at two prices, or a quote whose price needs the tailor's pick (16.A6).
public enum PricePin: String, Sendable { case twoPrices, check }

/// A row that passed the check, waiting for the person to keep it.
public struct PriceCandidate: Equatable, Sendable {
  public var id: String
  public var label: String
  public var garment: String
  public var part: String
  public var op: String
  public var priceMinor: Int
  public var quote: String
  public var pins: [PricePin]
}

/// 16.A6: one nonempty line of the pasted list in the review.
public enum ImportLine: Equatable, Sendable {
  case row(String, rowIds: [String])
  case heading(String)
  case notImported(String)
}

public enum PriceList {
  public static let blockMax = 4000

  // 16.A6: a price sign is a currency symbol or a currency code.
  static let sign = try! NSRegularExpression(pattern: "[$€£¥₹]")
  static let code = try! NSRegularExpression(pattern: "\\b(?:USD|EUR|GBP|CAD|AUD|NZD|JMD|MXN|JPY|INR|CHF)\\b", options: .caseInsensitive)
  static let range = try! NSRegularExpression(pattern: "\\d\\s*(?:-|–|to)\\s*\\d", options: .caseInsensitive)
  static let from = try! NSRegularExpression(pattern: "\\bfrom\\b", options: .caseInsensitive)

  static func found(_ re: NSRegularExpression, _ s: String) -> [String] {
    re.matches(in: s, range: NSRange(s.startIndex..., in: s)).map { (s as NSString).substring(with: $0.range) }
  }

  /// 16.A6: a quote whose price is not plain needs the tailor's pick, so its Keep starts off: several numbers, a range,
  /// "from", two currencies, or no price sign. A quote holding the number 1 is no proof that 1 is a service price.
  public static func needsPricePick(_ quote: String) -> Bool {
    let signs = Set(found(sign, quote))
    let codes = Set(found(code, quote).map { $0.uppercased() })
    if signs.count > 1 || codes.count > 1 { return true }
    if signs.count + codes.count == 0 { return true }
    return numbers(in: quote).count > 1 || !found(range, quote).isEmpty || !found(from, quote).isEmpty
  }

  /// 16.A6: every nonempty input line, in order: a kept row (a found row's quote is on it), a dismissed heading (a line
  /// with no number), or "Not imported.".
  public static func importLines(_ text: String, rows: [(id: String, quote: String)]) -> [ImportLine] {
    let qs = rows.map { (id: $0.id, q: Checker.normQuote($0.quote)) }.filter { !$0.q.isEmpty }
    var out: [ImportLine] = []
    for raw in text.components(separatedBy: "\n") {
      let line = raw.trimmingCharacters(in: .whitespacesAndNewlines)
      if line.isEmpty { continue }
      let n = Checker.normQuote(line)
      let digit = line.contains { $0.isASCII && $0.isNumber }
      let ids = qs.filter { n.contains($0.q) || (digit && $0.q.contains(n)) }.map(\.id)
      if !ids.isEmpty { out.append(.row(line, rowIds: ids)) } else { out.append(digit ? .notImported(line) : .heading(line)) }
    }
    return out
  }

  /// The pasted text cut at line ends into blocks of at most 4000 characters. A longer single line is cut hard.
  public static func blocks(_ text: String) -> [String] {
    var out: [String] = []
    var cur = ""
    for raw in text.components(separatedBy: "\n") {
      var line = Substring(raw)
      repeat {
        let piece = String(line.prefix(blockMax))
        let next = cur.isEmpty ? piece : "\(cur)\n\(piece)"
        if next.count <= blockMax { cur = next } else { out.append(cur); cur = piece }
        line = line.dropFirst(blockMax)
      } while !line.isEmpty
    }
    if !cur.isEmpty || out.isEmpty { out.append(cur) }
    return out
  }

  static let number = try! NSRegularExpression(pattern: "\\d[\\d,]*(?:\\.\\d+)?")
  static let thousands = try! NSRegularExpression(pattern: ",(?=\\d{3}(\\D|$))")

  /// Every number in a line, with money signs and thousands marks removed.
  public static func numbers(in s: String) -> [Double] {
    number.matches(in: s, range: NSRange(s.startIndex..., in: s)).compactMap { m in
      let raw = (s as NSString).substring(with: m.range)
      let plain = thousands.stringByReplacingMatches(in: raw, range: NSRange(raw.startIndex..., in: raw), withTemplate: "")
      return Double(plain.replacingOccurrences(of: ",", with: "."))
    }
  }

  /// The model label, or the source excerpt used when the model supplies no label.
  public static func shortLabel(_ label: String, _ quote: String) -> String {
    func squeeze(_ s: String) -> String { s.split(whereSeparator: \.isWhitespace).joined(separator: " ") }
    let l = squeeze(label).isEmpty ? squeeze(quote) : squeeze(label)
    if l.count <= 60 { return l }
    let cut = String(l.prefix(61))
    if let end = cut.lastIndex(of: " "), end > cut.startIndex {
      return String(cut[..<end]).trimmingCharacters(in: .whitespaces)
    }
    return String(l.prefix(60)).trimmingCharacters(in: .whitespaces)
  }

  public static func check(_ answer: [WirePrice], block: String, digits: Int, newId: () -> String) -> (rows: [PriceCandidate], dropped: Int) {
    let hay = Checker.normQuote(block)
    var rows: [PriceCandidate] = []
    var dropped = 0
    let scale = pow(10, Double(digits))
    for w in answer {
      let q = Checker.normQuote(w.quote)
      guard !q.isEmpty, hay.contains(q) else { dropped += 1; continue }
      let nums = numbers(in: w.quote)
      guard nums.contains(where: { abs($0 - w.price) < 1e-9 }) else { dropped += 1; continue }
      let minor = Int((w.price * scale).rounded())
      guard minor > 0 else { dropped += 1; continue }
      rows.append(PriceCandidate(id: newId(), label: shortLabel(w.label, w.quote), garment: w.garment, part: w.part, op: w.op, priceMinor: minor,
                                 quote: String(w.quote.trimmingCharacters(in: .whitespacesAndNewlines).prefix(280)), pins: needsPricePick(w.quote) ? [.check] : []))
    }
    return (pinTwoPrices(rows), dropped)
  }

  /// Two prices for the same job (garment, part, op), across one block or all of them.
  public static func pinTwoPrices(_ rows: [PriceCandidate]) -> [PriceCandidate] {
    rows.map { r in
      var r = r
      let two = rows.contains { $0.id != r.id && $0.garment == r.garment && $0.part == r.part && $0.op == r.op && $0.priceMinor != r.priceMinor }
      if two && !r.pins.contains(.twoPrices) { r.pins.append(.twoPrices) }
      return r
    }
  }
}
