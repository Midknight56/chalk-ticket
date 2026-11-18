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

/// The pins on a found row: the same job at two prices, or more than one number in the quote.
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

public enum PriceList {
  public static let blockMax = 4000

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

  static func shortLabel(_ label: String, _ quote: String) -> String {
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
                                 quote: String(w.quote.trimmingCharacters(in: .whitespacesAndNewlines).prefix(280)), pins: nums.count > 1 ? [.check] : []))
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
